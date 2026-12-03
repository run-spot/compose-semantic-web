plugins {
    // Mirrors `kotlin` in ../gradle/libs.versions.toml; this standalone included build resolves
    // its own dependencies and cannot read the root build's version catalog.
    kotlin("jvm") version "2.4.21"
    `java-gradle-plugin`
}

kotlin {
    jvmToolchain(17)
}

gradlePlugin {
    plugins {
        create("semanticWeb") {
            id = "run.thespot.compose.semantic"
            implementationClass = "run.thespot.semantic.gradle.SemanticWebPlugin"
            displayName = "Compose Semantic Web"
            description =
                "Generates static semantic HTML, sitemap.xml, and robots.txt for Compose Multiplatform Web apps."
        }
    }
}

dependencies {
    testImplementation(gradleTestKit())
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnit()
}
