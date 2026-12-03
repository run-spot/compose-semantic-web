package run.thespot.semantic.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project

/**
 * Gradle plugin (`run.thespot.compose.semantic`) that registers static semantic HTML generation
 * and optional merging into the Compose Wasm production distribution.
 *
 * The plugin deliberately avoids depending on Kotlin Gradle Plugin APIs or `:semantic-ssg`. It
 * wires [GenerateSemanticHtmlTask] (`generateSemanticHtml`) to execute the SSG CLI in a subprocess
 * against the application's configured `siteClasspath`, and registers
 * `mergeSemanticSiteIntoWasmDist` to overlay the generated site onto the Wasm distribution output.
 */
class SemanticWebPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create(
            EXTENSION_NAME,
            SemanticWebExtension::class.java,
        )
        extension.outputDirectory.convention(
            project.layout.buildDirectory.dir("semantic-site"),
        )
        extension.lang.convention("en")
        extension.scriptSrc.convention("/app.js")
        extension.generatorMainClass.convention(DEFAULT_GENERATOR_MAIN_CLASS)
        extension.mergeIntoWasmDist.convention(false)
        extension.wasmDistDirectory.convention(
            project.layout.buildDirectory.dir("dist/wasmJs/productionExecutable"),
        )

        val generateTask = project.tasks.register(
            GENERATE_TASK_NAME,
            GenerateSemanticHtmlTask::class.java,
        ) { task ->
            task.group = TASK_GROUP
            task.description =
                "Generates static semantic HTML, sitemap.xml, and robots.txt for the configured SemanticSiteProvider."
            task.providerClass.set(extension.providerClass)
            task.baseUrl.set(extension.baseUrl)
            task.lang.set(extension.lang)
            task.scriptSrc.set(extension.scriptSrc)
            task.generatorMainClass.set(extension.generatorMainClass)
            task.generatorClasspath.from(extension.siteClasspath)
            task.outputDirectory.set(extension.outputDirectory)
        }

        val mergeTask = project.tasks.register(
            MERGE_TASK_NAME,
            MergeSemanticSiteTask::class.java,
        ) { task ->
            task.group = TASK_GROUP
            task.description =
                "Copies generated semantic site files into the Wasm distribution directory."
            task.dependsOn(generateTask)
            task.sourceDirectory.set(generateTask.flatMap { it.outputDirectory })
            task.destinationDirectory.set(extension.wasmDistDirectory)
        }

        project.afterEvaluate {
            // Fall back to standard KMP JVM conventions only when the user left siteClasspath empty
            // and both the conventional configuration and compile task exist.
            if (extension.siteClasspath.from.isEmpty()) {
                val jvmRuntimeClasspath = project.configurations.findByName("jvmRuntimeClasspath")
                val compileKotlinJvm = project.tasks.findByName("compileKotlinJvm")
                if (jvmRuntimeClasspath != null && compileKotlinJvm != null) {
                    extension.siteClasspath.from(jvmRuntimeClasspath)
                    extension.siteClasspath.from(
                        project.layout.buildDirectory.dir("classes/kotlin/jvm/main"),
                    )
                    generateTask.configure { task ->
                        task.dependsOn(compileKotlinJvm)
                    }
                }
            }

            if (extension.mergeIntoWasmDist.get()) {
                // Webpack writes its own placeholder index.html; finalizing webpack with the merge
                // task ensures generated semantic pages, sitemap.xml, and robots.txt land afterwards.
                project.tasks.matching { it.name == WASM_WEBPACK_TASK_NAME }.configureEach { task ->
                    task.finalizedBy(mergeTask)
                }
            }
        }
    }

    companion object {
        const val EXTENSION_NAME = "semanticWeb"
        const val TASK_GROUP = "semantic"
        const val GENERATE_TASK_NAME = "generateSemanticHtml"
        const val MERGE_TASK_NAME = "mergeSemanticSiteIntoWasmDist"
        const val DEFAULT_GENERATOR_MAIN_CLASS = "run.thespot.semantic.ssg.cli.SemanticSiteCli"
        const val WASM_WEBPACK_TASK_NAME = "wasmJsBrowserProductionWebpack"
    }
}
