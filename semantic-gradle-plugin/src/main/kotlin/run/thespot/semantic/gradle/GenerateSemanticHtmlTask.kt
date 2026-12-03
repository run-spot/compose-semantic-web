package run.thespot.semantic.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Classpath
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import javax.inject.Inject

/**
 * Invokes the SSG CLI in a fresh JVM subprocess on the application's own JVM runtime classpath to
 * produce deterministic HTML pages, `sitemap.xml`, and `robots.txt` into [outputDirectory].
 *
 * The plugin never links `:semantic-ssg` directly: executing across a process boundary keeps the
 * Gradle plugin classloader isolated from Compose UI and Skiko while running the exact code the
 * application builds.
 */
abstract class GenerateSemanticHtmlTask @Inject constructor(
    private val execOperations: ExecOperations,
    private val fileSystemOperations: FileSystemOperations,
) : DefaultTask() {
    /** Fully-qualified name of the `SemanticSiteProvider` implementation. */
    @get:Input
    @get:Optional
    abstract val providerClass: Property<String>

    /** Absolute `http` or `https` base URL of the site. */
    @get:Input
    @get:Optional
    abstract val baseUrl: Property<String>

    /** BCP 47 language tag passed via `--lang`. */
    @get:Input
    abstract val lang: Property<String>

    /** Hydration script URL passed via `--script-src`. */
    @get:Input
    abstract val scriptSrc: Property<String>

    /** Main class executed by `javaexec`. */
    @get:Input
    abstract val generatorMainClass: Property<String>

    /** Classpath containing the application's provider class and `:semantic-ssg` runtime. */
    @get:Classpath
    abstract val generatorClasspath: ConfigurableFileCollection

    /** Output directory recreated on each execution so stale route files cannot survive. */
    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val resolvedProvider = providerClass.orNull?.takeIf { it.isNotBlank() }
            ?: throw GradleException(
                "semanticWeb.providerClass is required. Set it to a class implementing SemanticSiteProvider.",
            )
        val resolvedBaseUrl = baseUrl.orNull?.takeIf { it.isNotBlank() }
            ?: throw GradleException(
                "semanticWeb.baseUrl is required. Set it to an absolute http or https site URL.",
            )
        if (!resolvedBaseUrl.startsWith("http://", ignoreCase = true) &&
            !resolvedBaseUrl.startsWith("https://", ignoreCase = true)
        ) {
            throw GradleException(
                "semanticWeb.baseUrl must be an absolute http or https URL, got: '$resolvedBaseUrl'",
            )
        }
        if (generatorClasspath.isEmpty) {
            throw GradleException(
                "semanticWeb.siteClasspath is empty and no conventional 'jvmRuntimeClasspath' / " +
                    "'compileKotlinJvm' configuration was found. Configure siteClasspath explicitly, for example:\n" +
                    "  semanticWeb {\n" +
                    "    siteClasspath.from(kotlin.jvm().compilations[\"main\"].output.allOutputs, " +
                    "configurations[\"jvmRuntimeClasspath\"])\n" +
                    "  }",
            )
        }

        val outDir = outputDirectory.get().asFile
        fileSystemOperations.delete { spec ->
            spec.delete(outDir)
        }
        outDir.mkdirs()

        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        val result = execOperations.javaexec { spec ->
            spec.classpath = generatorClasspath
            spec.mainClass.set(generatorMainClass.get())
            spec.systemProperty("java.awt.headless", "true")
            spec.args(
                "--provider", resolvedProvider,
                "--base-url", resolvedBaseUrl,
                "--output", outDir.absolutePath,
                "--lang", lang.get(),
                "--script-src", scriptSrc.get(),
            )
            spec.standardOutput = stdout
            spec.errorOutput = stderr
            spec.isIgnoreExitValue = true
        }

        if (result.exitValue != 0) {
            val errText = stderr.toString(StandardCharsets.UTF_8).trim()
            val outText = stdout.toString(StandardCharsets.UTF_8).trim()
            val detail = listOf(errText, outText).filter { it.isNotEmpty() }.joinToString("\n")
            throw GradleException(
                "Semantic site generator '${generatorMainClass.get()}' failed with exit code ${result.exitValue}." +
                    if (detail.isNotEmpty()) "\n$detail" else "",
            )
        }
    }
}
