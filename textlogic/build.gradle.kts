// Pure Kotlin/JVM module: the text logic ported from Blitztext (MIT, see /licenses and
// NOTICE.md). It has no Android dependency on purpose — it cannot touch the network,
// the microphone or any Android API, and its unit tests run on the build machine.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
}
