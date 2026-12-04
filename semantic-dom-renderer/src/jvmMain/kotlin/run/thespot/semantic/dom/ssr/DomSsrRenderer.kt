package run.thespot.semantic.dom.ssr

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.RobotsTxtGenerator
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.core.SitemapEntry
import run.thespot.semantic.core.SitemapGenerator
import run.thespot.semantic.dom.DomHtmlRenderOptions
import run.thespot.semantic.dom.DomHtmlSerializer
import run.thespot.semantic.dom.DomNodeApplier
import run.thespot.semantic.dom.DomRootNode
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path

/**
 * Skia-free, sub-millisecond JVM server-side renderer for DOM-first Compose trees.
 *
 * Composes any `@Composable () -> Unit` using pure Compose Runtime ([Recomposer], [Composition],
 * [DomNodeApplier]) with zero Skiko, zero AWT, and zero GPU dependency, assigns deterministic
 * `data-cmp-id` values, and serializes complete HTML5 via [DomHtmlSerializer].
 */
class DomSsrRenderer(
    private val options: DomHtmlRenderOptions = DomHtmlRenderOptions(),
) {
    /**
     * Composes [content] synchronously into a detached [DomRootNode] snapshot with deterministic
     * `data-cmp-id` values assigned.
     *
     * Always disposes the [Composition] and cancels the [Recomposer] before returning.
     */
    fun capture(
        content: @Composable () -> Unit,
        maxRecomposePasses: Int = 8,
    ): DomRootNode = runBlocking(ImmediateMonotonicFrameClock()) {
        val root = DomRootNode()
        val applier = DomNodeApplier(root)
        val recomposer = Recomposer(coroutineContext)
        val composition = Composition(applier, recomposer)
        val recomposeJob = launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        try {
            composition.setContent(content)
            Snapshot.sendApplyNotifications()
            var pass = 0
            while (recomposer.hasPendingWork && pass < maxRecomposePasses) {
                yield()
                Snapshot.sendApplyNotifications()
                pass++
            }
            root.assignIds()
            root.deepCopy()
        } finally {
            composition.dispose()
            recomposer.cancel()
            recomposeJob.cancel()
            recomposeJob.join()
        }
    }

    /**
     * Composes [content] and renders only the inner HTML fragment (without `<html>` or `<head>`).
     */
    fun renderFragment(content: @Composable () -> Unit): String {
        val tree = capture(content)
        return DomHtmlSerializer.renderFragment(tree)
    }

    /**
     * Composes [content] and renders a complete deterministic UTF-8 HTML5 document with [metadata].
     */
    fun renderDocument(
        metadata: PageMetadata,
        content: @Composable () -> Unit,
    ): String {
        val tree = capture(content)
        return DomHtmlSerializer.renderDocument(tree, metadata, options)
    }

    /**
     * Composes [route] and renders its complete HTML5 document.
     */
    fun renderRoute(route: SemanticRoute): String = renderDocument(route.metadata, route.content)

    private class ImmediateMonotonicFrameClock : MonotonicFrameClock {
        private var currentFrameNanos: Long = 0L

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            val frameTime = currentFrameNanos
            currentFrameNanos += 16_000_000L
            return onFrame(frameTime)
        }
    }
}

/**
 * Sitemap configuration for [DomSsrSiteGenerator].
 */
data class DomSsrSitemapOptions(
    val includeRoutes: Boolean = true,
    val lastModified: String? = null,
    val changeFrequency: SitemapChangeFrequency? = null,
    val priority: Double? = null,
    val entries: List<SitemapEntry> = emptyList(),
)

/**
 * Complete static-site specification for Skia-free DOM-first SSR generation.
 */
data class DomSsrSiteSpec(
    val baseUrl: String,
    val routes: List<SemanticRoute>,
    val renderOptions: DomHtmlRenderOptions = DomHtmlRenderOptions(),
    val sitemap: DomSsrSitemapOptions = DomSsrSitemapOptions(),
    val robots: RobotsTxtConfig? = RobotsTxtConfig(),
)

/**
 * Paths written to disk by [DomSsrSiteGenerator.generate].
 */
data class DomSsrSiteResult(
    val pages: List<Path>,
    val sitemap: Path,
    val robots: Path?,
)

/**
 * Generates multi-route static HTML files, `sitemap.xml`, and `robots.txt` on disk using
 * [DomSsrRenderer] and `:semantic-core`'s SEO generators with zero Skiko dependency.
 */
object DomSsrSiteGenerator {
    /**
     * Renders every route in [routes] into [outputDirectory] (`/` -> `index.html`, `/about` ->
     * `about/index.html`) using UTF-8.
     */
    fun generate(
        routes: List<SemanticRoute>,
        outputDirectory: Path,
        options: DomHtmlRenderOptions = DomHtmlRenderOptions(),
    ): List<Path> {
        val renderer = DomSsrRenderer(options)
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
     * Renders all routes in [site] along with `sitemap.xml` and optional `robots.txt` into
     * [outputDirectory].
     *
     * Missing route `canonical` and `ogUrl` fields default to
     * [SitemapGenerator.absoluteUrl].
     */
    fun generate(
        site: DomSsrSiteSpec,
        outputDirectory: Path,
    ): DomSsrSiteResult {
        val sitemapAbsoluteUrl = SitemapGenerator.absoluteUrl(site.baseUrl, "/sitemap.xml")
        val normalizedRoot = outputDirectory.normalize()
        Files.createDirectories(normalizedRoot)

        val renderer = DomSsrRenderer(site.renderOptions)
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

        return DomSsrSiteResult(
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
