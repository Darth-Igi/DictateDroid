plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "org.y20k.voxscribe"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "org.y20k.voxscribe"
        minSdk = 29
        targetSdk = 37
        versionCode = 5
        versionName = "1.0.4"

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

    buildTypes {
        release {
            optimization {
                enable = true
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.preference)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.material)
}