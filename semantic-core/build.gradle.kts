@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    android {
        namespace = "run.thespot.semantic.core"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }

        withHostTest {
            // The shared suites run on the JVM without an emulator, which is what CI can do. Returning
            // defaults keeps a runtime reporting path (such as android.util.Log) from masking an
            // assertion failure with a "not mocked" exception.
            isReturnDefaultValues = true
        }
    }

    // Compose Multiplatform publishes device and Apple Silicon simulator Apple targets only.
    iosArm64()
    iosSimulatorArm64()

    jvm()

    // The web target stays a plain `wasmJs()` declaration plus a test environment: the runtime
    // module that boots the app at M2 owns the executable, but downstream Wasm builds (and this
    // module's own tests) can only resolve npm dependencies when a JavaScript environment is
    // selected here.
    // A JavaScript environment must be selected here, otherwise Wasm builds that consume this
    // project (such as `:semantic-runtime-wasm`) cannot resolve their npm dependencies. This module
    // ships no browser tests, so the test task stays disabled.
    wasmJs {
        browser {
            testTask {
                enabled = false
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            // `Modifier` and the Compose runtime are part of the public declaration API.
            api(libs.compose.runtime)
            api(libs.compose.ui)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
