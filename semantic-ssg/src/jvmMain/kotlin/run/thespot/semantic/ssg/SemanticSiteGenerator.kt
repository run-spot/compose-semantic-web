package run.thespot.semantic.ssg

import run.thespot.semantic.core.SemanticRoute
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Generates static HTML files for a list of [SemanticRoute]s on disk.
 *
 * Routes are mapped to directory index files: `/` writes `index.html`, `/about` writes
 * `about/index.html`, and `/posts/1` writes `posts/1/index.html`.
 */
object SemanticSiteGenerator {
    /**
     * Composes, renders, and writes every route in [routes] into [outputDirectory] using UTF-8,
     * creating parent directories as needed.
     *
     * @return Written output file paths in the same order as [routes].
     */
    fun generate(
        routes: List<SemanticRoute>,
        outputDirectory: Path,
        options: HtmlRenderOptions = HtmlRenderOptions(),
    ): List<Path> {
        val renderer = SemanticHtmlRenderer(options)
        val normalizedRoot = outputDirectory.normalize()

        return routes.map { route ->
            val targetPath = resolveOutputPath(normalizedRoot, route.path)
            targetPath.parent?.let { Files.createDirectories(it) }
            val html = renderer.renderRoute(route)
            Files.writeString(targetPath, html, StandardCharsets.UTF_8)
            targetPath
        }
    }

    private fun resolveOutputPath(outputDirectory: Path, routePath: String): Path {
        val segments = routePath
            .split('/')
            .filter { it.isNotEmpty() }

        var current = outputDirectory
        for (segment in segments) {
            require(segment != "." && segment != "..") {
                "Invalid path segment '$segment' in route '$routePath'"
            }
            current = current.resolve(segment)
        }

        val resolved = current.resolve("index.html").normalize()
        require(resolved.startsWith(outputDirectory)) {
            "Resolved output path escapes output directory for route '$routePath'"
        }
        return resolved
    }
}
