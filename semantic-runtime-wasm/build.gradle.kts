@file:OptIn(org.jetbrains.kotlin.gradle.ExperimentalWasmDsl::class)

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    // The Compose Multiplatform plugin supplies the Skiko Wasm runtime resources that the browser
    // test bundle needs, because the runtime graph reaches Compose UI through `:semantic-core`.
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    // The runtime is a browser library: it patches the live document and observes Compose's
    // wasmJs semantics tree. It declares a browser test environment for its own tests; consuming
    // applications still choose their own JavaScript environment.
    wasmJs {
        browser()
        // Compose UI's Wasm tests need the Skiko runtime bundled by webpack, which the Compose
        // plugin only does for an executable binary; the module still ships as a library.
        binaries.executable()
    }

    sourceSets {
        wasmJsMain.dependencies {
            api(project(":semantic-core"))
            implementation(libs.kotlinx.browser)
            implementation(libs.kotlinx.coroutines.core)
        }
        wasmJsTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.compose.foundation)
        }
    }
}
