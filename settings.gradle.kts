pluginManagement {
    includeBuild("semantic-gradle-plugin")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // Modules declare no repositories of their own, so the settings repositories above stay the
    // source of every dependency. The mode only stops Gradle from rejecting the Node.js
    // distribution repository that Kotlin's Wasm browser tests add at project scope.
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)

    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "compose-semantic-web"

include(
    ":sample-app",
    ":semantic-compiler-plugin",
    ":semantic-core",
    ":semantic-dom-renderer",
    ":semantic-runtime-wasm",
    ":semantic-ssg",
)
