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

    // The web target stays a plain `wasmJs()` declaration: the JavaScript environment (browser or
    // node) belongs to the runtime module that boots the app at M2, and a library that only declares
    // the target must not pick one for its consumers.
    wasmJs()

    sourceSets {
        commonMain.dependencies {
            // `Modifier` and the Compose runtime are part of the public declaration API.
            api(libs.compose.runtime)
            api(libs.compose.ui)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
