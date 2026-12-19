import com.android.build.api.artifact.SingleArtifact
import javax.xml.parsers.DocumentBuilderFactory

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.darthigi.dictatedroid"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "io.github.darthigi.dictatedroid"
        minSdk = 29
        targetSdk = 37
        versionCode = 12
        versionName = "0.5.3"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        externalNativeBuild {
            cmake {
                // Force a Release native build for every variant (incl. debug) —
                // whisper.cpp's CPU backend is unusably slow otherwise.
                arguments += "-DCMAKE_BUILD_TYPE=Release"
            }
        }
    }

    androidResources {
        // Languages listed here must also be listed in
        // /app/src/main/res/xml/locales_config.xml — the two lists are synced by hand.
        localeFilters += listOf("de", "en", "et")
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    // Emit one APK per ABI instead of a universal APK, so each carries only its
    // own native libs. See androidComponents below for the per-ABI versionCode.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }

    // Public test key, checked in on purpose (see keystore/README.md): every build is signed
    // alike, so test builds install over each other. Not a key for a real publication.
    signingConfigs {
        create("test") {
            storeFile = rootProject.file("keystore/dictatedroid-test.jks")
            storePassword = "dictatedroid"
            keyAlias = "dictatedroid-test"
            keyPassword = "dictatedroid"
        }
    }

    buildTypes {
        release {
            optimization {
                enable = true
            }
            signingConfig = signingConfigs.getByName("test")
        }
        debug {
            signingConfig = signingConfigs.getByName("test")
        }
    }
    // ggml loads its CPU backend variants (libggml-cpu-android_armv8.2_2.so …) as files from
    // the native library directory; stored uncompressed inside the APK (the default) they would
    // not be files there.
    // The ARMv9 variants (SVE, SVE2, SME) are left out: WhisperBridge never loads them, they
    // made Whisper about twice as slow on the ARM test machine (docs/spracherkennung/messung.md).
    packaging {
        jniLibs {
            useLegacyPackaging = true
            excludes += "**/libggml-cpu-android_armv9*.so"
        }
    }
    lint {
        // A string missing in one language falls back to English at runtime — worth a
        // warning, not a failed build. (Upstream ships partial et/de translations.)
        warning += "MissingTranslation"
    }
    buildFeatures {
        buildConfig = true
    }
    // The text logic is tested twice: on the JVM (:textlogic:test) and, with the very same test
    // sources, on a real Android runtime (connectedDebugAndroidTest). Android's regex engine is
    // not the JVM's; version 0.1.0 crashed on exactly such a difference.
    sourceSets {
        getByName("androidTest") {
            kotlin.srcDir(rootProject.file("textlogic/src/test/kotlin"))
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":textlogic"))
    implementation(project(":llm"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlin.test.junit)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.preference)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.material)
}

// ---------------------------------------------------------------------------------------
// Manifest policy guard — the hard requirement of this project.
//
// The voice never leaves the device, so the app must not be able to open a socket at all.
// This task reads the *merged* manifest of every variant (i.e. including whatever a
// dependency contributes) and fails the build unless
//   - every requested permission is on the allow-list below, and
//   - android:allowBackup is "false" (Android backup would ship app data to a cloud
//     without the app holding INTERNET).
// It is an allow-list on purpose: a new permission of any kind has to be added here by
// hand. It runs as part of `check` and before every `assemble<Variant>`.
// ---------------------------------------------------------------------------------------
abstract class VerifyManifestPolicyTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:Input
    abstract val allowedPermissions: SetProperty<String>

    @get:Input
    abstract val allowedPermissionSuffixes: SetProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun verify() {
        val androidNs = "http://schemas.android.com/apk/res/android"
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val document = factory.newDocumentBuilder().parse(mergedManifest.get().asFile)
        val problems = mutableListOf<String>()
        val found = sortedSetOf<String>()

        for (tag in listOf("uses-permission", "uses-permission-sdk-23", "uses-permission-sdk-m")) {
            val nodes = document.getElementsByTagName(tag)
            for (index in 0 until nodes.length) {
                val element = nodes.item(index) as org.w3c.dom.Element
                found += element.getAttributeNS(androidNs, "name")
            }
        }
        for (permission in found) {
            val allowed = permission in allowedPermissions.get() ||
                allowedPermissionSuffixes.get().any { permission.endsWith(it) }
            if (!allowed) problems += "permission not on the allow-list: $permission"
        }

        val applications = document.getElementsByTagName("application")
        for (index in 0 until applications.length) {
            val application = applications.item(index) as org.w3c.dom.Element
            if (application.getAttributeNS(androidNs, "allowBackup") != "false") {
                problems += "android:allowBackup must be \"false\""
            }
            if (application.getAttributeNS(androidNs, "usesCleartextTraffic") == "true") {
                problems += "android:usesCleartextTraffic must not be enabled"
            }
        }

        report.get().asFile.writeText(
            "manifest: ${mergedManifest.get().asFile}\npermissions: ${found.joinToString()}\n" +
                "problems: ${if (problems.isEmpty()) "none" else problems.joinToString("; ")}\n"
        )
        if (problems.isNotEmpty()) {
            throw GradleException(
                "Manifest policy violated (${mergedManifest.get().asFile}):\n" +
                    problems.joinToString("\n") { "  - $it" } +
                    "\nDictateDroid must never be able to reach a network. See NOTICE.md / README.md."
            )
        }
        logger.lifecycle("Manifest policy OK — permissions: ${found.joinToString()}")
    }
}

androidComponents {
    onVariants { variant ->
        val variantName = variant.name.replaceFirstChar { it.uppercase() }
        val verifyTask = tasks.register<VerifyManifestPolicyTask>("verify${variantName}ManifestPolicy") {
            group = "verification"
            description = "Fails if the merged ${variant.name} manifest requests anything but the allowed permissions."
            mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            allowedPermissions.set(setOf("android.permission.RECORD_AUDIO"))
            // androidx.core adds a signature-level, app-private permission for unexported receivers
            allowedPermissionSuffixes.set(setOf(".DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"))
            report.set(layout.buildDirectory.file("reports/manifest-policy/${variant.name}.txt"))
        }
        tasks.matching { it.name == "check" || it.name == "assemble$variantName" || it.name == "bundle$variantName" }
            .configureEach { dependsOn(verifyTask) }
    }
}
