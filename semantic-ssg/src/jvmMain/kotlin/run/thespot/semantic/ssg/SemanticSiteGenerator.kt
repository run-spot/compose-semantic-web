package run.thespot.semantic.ssg

import run.thespot.semantic.core.RobotsTxtGenerator
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.SitemapEntry
import run.thespot.semantic.core.SitemapGenerator
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Generates static HTML files (and optionally `sitemap.xml` and `robots.txt`) on disk.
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

    /**
     * Generates a complete static site described by [site] into [outputDirectory]:
     *
     * 1. Renders each route with effective `canonical` and `og:url` defaulted to
     *    [SitemapGenerator.absoluteUrl] when omitted on the route's metadata.
     * 2. Writes `sitemap.xml` from route-derived entries plus any extra [SitemapOptions.entries].
     * 3. Writes `robots.txt` when [SemanticSiteSpec.robots] is non-null, defaulting `sitemapUrl`
     *    to `<baseUrl>/sitemap.xml` when unset.
     */
    fun generate(
        site: SemanticSiteSpec,
        outputDirectory: Path,
    ): SiteGenerationResult {
        // Validate baseUrl before writing any files.
        val sitemapAbsoluteUrl = SitemapGenerator.absoluteUrl(site.baseUrl, "/sitemap.xml")
        val normalizedRoot = outputDirectory.normalize()
        Files.createDirectories(normalizedRoot)

        val renderer = SemanticHtmlRenderer(site.renderOptions)
        val pages = site.routes.map { route ->
            val effectiveCanonical = route.metadata.canonical?.takeIf { it.isNotBlank() }
                ?: SitemapGenerator.absoluteUrl(site.baseUrl, route.path)
            val effectiveOgUrl = route.metadata.ogUrl?.takeIf { it.isNotBlank() }
                ?: effectiveCanonical
            val effectiveRoute = SemanticRoute(
                path = route.path,
                metadata = route.metadata.copy(
                    canonical = effectiveCanonical,
                    ogUrl = effectiveOgUrl,
                ),
                content = route.content,
            )

            val targetPath = resolveOutputPath(normalizedRoot, effectiveRoute.path)
            targetPath.parent?.let { Files.createDirectories(it) }
            val html = renderer.renderRoute(effectiveRoute)
            Files.writeString(targetPath, html, StandardCharsets.UTF_8)
            targetPath
        }

        val routeEntries = if (site.sitemap.includeRoutes) {
            site.routes.map { route ->
                SitemapEntry(
                    path = route.path,
                    lastModified = site.sitemap.lastModified,
                    changeFrequency = site.sitemap.changeFrequency,
                    priority = site.sitemap.priority,
                )
            }
        } else {
            emptyList()
        }
        val sitemapXml = SitemapGenerator.generate(site.baseUrl, routeEntries + site.sitemap.entries)
        val sitemapPath = normalizedRoot.resolve("sitemap.xml")
        Files.writeString(sitemapPath, sitemapXml, StandardCharsets.UTF_8)

        val robotsPath = site.robots?.let { robotsConfig ->
            val effectiveRobots = if (robotsConfig.sitemapUrl == null) {
                robotsConfig.copy(sitemapUrl = sitemapAbsoluteUrl)
            } else {
                robotsConfig
            }
            val robotsText = RobotsTxtGenerator.generate(effectiveRobots)
            val path = normalizedRoot.resolve("robots.txt")
            Files.writeString(path, robotsText, StandardCharsets.UTF_8)
            path
        }

        return SiteGenerationResult(
            pages = pages,
            sitemap = sitemapPath,
            robots = robotsPath,
        )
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
