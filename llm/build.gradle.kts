// The local language model for the writing modes: llama.cpp behind a thin JNI layer.
// Its own module because llama.cpp and whisper.cpp each bring their own copy of ggml; built
// as separate shared libraries with hidden symbols, the two never meet.
plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.darthigi.dictatedroid.llm"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        minSdk = 29

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
        externalNativeBuild {
            cmake {
                // Always an optimized native build — unoptimized inference is unusably slow.
                arguments += "-DCMAKE_BUILD_TYPE=Release"
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
