package run.thespot.semantic.ssg.cli

import run.thespot.semantic.ssg.SemanticSiteGenerator
import run.thespot.semantic.ssg.SemanticSiteProvider
import run.thespot.semantic.ssg.SemanticSiteSpec
import java.io.PrintStream
import java.lang.reflect.InvocationTargetException
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * Command-line entry point invoked by the Gradle plugin (or build scripts) inside the
 * application's own JVM classpath to generate a static semantic site.
 *
 * Flags:
 * - `--provider <fqcn>` (required): class implementing [SemanticSiteProvider]
 * - `--base-url <url>` (required): absolute `http`/`https` site origin
 * - `--output <dir>` (required): output directory for generated HTML, `sitemap.xml`, and `robots.txt`
 * - `--lang <lang>` (optional): overrides [run.thespot.semantic.ssg.HtmlRenderOptions.lang]
 * - `--script-src <src>` (optional): overrides [run.thespot.semantic.ssg.HtmlRenderOptions.scriptSrc]
 * - `--root-element-id <id>` (optional): overrides [run.thespot.semantic.ssg.HtmlRenderOptions.rootElementId]
 */
object SemanticSiteCli {
    private const val USAGE =
        "Usage: SemanticSiteCli --provider <fqcn> --base-url <url> --output <dir> " +
            "[--lang <lang>] [--script-src <src>] [--root-element-id <id>]"

    internal data class ParsedArgs(
        val providerClass: String,
        val baseUrl: String,
        val outputDirectory: Path,
        val lang: String? = null,
        val scriptSrc: String? = null,
        val rootElementId: String? = null,
    )

    /**
     * Runs the CLI and exits with code `1` if argument parsing, provider loading, or site
     * generation fails.
     */
    @JvmStatic
    fun main(args: Array<String>) {
        val code = run(args)
        if (code != 0) {
            exitProcess(code)
        }
    }

    /**
     * Testable entry point executed by [main]. Prints one relative path per written file to [out]
     * on success, or an actionable error message to [err] on failure.
     *
     * @return `0` on success, `1` on failure.
     */
    fun run(
        args: Array<String>,
        out: PrintStream = System.out,
        err: PrintStream = System.err,
    ): Int {
        if (System.getProperty("java.awt.headless") == null) {
            System.setProperty("java.awt.headless", "true")
        }

        return try {
            val parsed = parseArgs(args)
            val provider = loadProvider(parsed.providerClass)
            val providedSite = provider.createSite(parsed.baseUrl)
            val effectiveRenderOptions = providedSite.renderOptions.copy(
                lang = parsed.lang ?: providedSite.renderOptions.lang,
                scriptSrc = parsed.scriptSrc ?: providedSite.renderOptions.scriptSrc,
                rootElementId = parsed.rootElementId ?: providedSite.renderOptions.rootElementId,
            )
            val effectiveSite = SemanticSiteSpec(
                baseUrl = parsed.baseUrl,
                routes = providedSite.routes,
                renderOptions = effectiveRenderOptions,
                sitemap = providedSite.sitemap,
                robots = providedSite.robots,
            )

            val outputRoot = parsed.outputDirectory.toAbsolutePath().normalize()
            val result = SemanticSiteGenerator.generate(effectiveSite, outputRoot)

            val written = buildList {
                addAll(result.pages)
                result.sitemap?.let(::add)
                result.robots?.let(::add)
            }
            for (path in written) {
                val relative = outputRoot.relativize(path.toAbsolutePath().normalize())
                    .toString()
                    .replace('\\', '/')
                out.println(relative)
            }
            0
        } catch (error: IllegalArgumentException) {
            err.println(error.message ?: USAGE)
            1
        } catch (error: IllegalStateException) {
            err.println(error.message ?: "Static site generation failed")
            1
        }
    }

    internal fun parseArgs(args: Array<String>): ParsedArgs {
        var providerClass: String? = null
        var baseUrl: String? = null
        var output: String? = null
        var lang: String? = null
        var scriptSrc: String? = null
        var rootElementId: String? = null

        var i = 0
        while (i < args.size) {
            val flag = args[i]
            val value = args.getOrNull(i + 1)
                ?: throw IllegalArgumentException("Missing value for flag '$flag'.\n$USAGE")
            if (value.startsWith("--")) {
                throw IllegalArgumentException("Missing value for flag '$flag' (found '$value').\n$USAGE")
            }

            when (flag) {
                "--provider" -> providerClass = value
                "--base-url" -> baseUrl = value
                "--output" -> output = value
                "--lang" -> lang = value
                "--script-src" -> scriptSrc = value
                "--root-element-id" -> rootElementId = value
                else -> throw IllegalArgumentException("Unknown flag '$flag'.\n$USAGE")
            }
            i += 2
        }

        val resolvedProvider = providerClass?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Missing required flag '--provider'.\n$USAGE")
        val resolvedBaseUrl = baseUrl?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Missing required flag '--base-url'.\n$USAGE")
        val resolvedOutput = output?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Missing required flag '--output'.\n$USAGE")

        return ParsedArgs(
            providerClass = resolvedProvider,
            baseUrl = resolvedBaseUrl,
            outputDirectory = Path.of(resolvedOutput),
            lang = lang,
            scriptSrc = scriptSrc,
            rootElementId = rootElementId,
        )
    }

    private fun loadProvider(className: String): SemanticSiteProvider {
        val loader = Thread.currentThread().contextClassLoader ?: SemanticSiteCli::class.java.classLoader
        val rawClass = try {
            Class.forName(className, true, loader)
        } catch (e: ClassNotFoundException) {
            throw IllegalArgumentException(
                "SemanticSiteProvider class '$className' was not found on the classpath",
                e,
            )
        }

        if (!SemanticSiteProvider::class.java.isAssignableFrom(rawClass)) {
            throw IllegalArgumentException(
                "Class '$className' does not implement ${SemanticSiteProvider::class.java.name}",
            )
        }

        val constructor = try {
            rawClass.getDeclaredConstructor()
        } catch (e: NoSuchMethodException) {
            throw IllegalArgumentException(
                "SemanticSiteProvider class '$className' must define a public no-argument constructor",
                e,
            )
        }

        return try {
            constructor.newInstance() as SemanticSiteProvider
        } catch (e: InvocationTargetException) {
            throw IllegalStateException(
                "Failed to instantiate SemanticSiteProvider '$className': ${e.targetException?.message}",
                e.targetException ?: e,
            )
        } catch (e: ReflectiveOperationException) {
            throw IllegalArgumentException(
                "Cannot instantiate SemanticSiteProvider '$className': ${e.message}",
                e,
            )
        }
    }
}
