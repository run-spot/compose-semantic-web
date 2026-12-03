plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    compileOnly("org.jetbrains.kotlin:kotlin-compiler-embeddable:${libs.versions.kotlin.get()}")

    testImplementation("org.jetbrains.kotlin:kotlin-compiler-embeddable:${libs.versions.kotlin.get()}")
    testImplementation(project(":semantic-core"))
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    dependsOn(tasks.jar)
    val pluginJarFile = tasks.jar.flatMap { it.archiveFile }
    doFirst {
        systemProperty("semantic.compiler.plugin.jar", pluginJarFile.get().asFile.absolutePath)
    }
}
