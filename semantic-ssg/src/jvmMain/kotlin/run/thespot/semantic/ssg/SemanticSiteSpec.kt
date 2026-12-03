package run.thespot.semantic.ssg

import androidx.compose.runtime.Immutable
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.core.SitemapEntry
import java.nio.file.Path

/**
 * Controls how `sitemap.xml` entries are derived during a static-site build.
 *
 * @property includeRoutes When true, every route in [SemanticSiteSpec.routes] contributes a
 *   [SitemapEntry] before [entries].
 * @property entries Additional explicit entries appended after route-derived entries.
 * @property lastModified Optional explicit ISO-8601 `lastmod` applied to route-derived entries;
 *   never populated from the system clock so builds remain byte-deterministic.
 * @property changeFrequency Optional `<changefreq>` applied to route-derived entries.
 * @property priority Optional `<priority>` in `0.0..1.0` applied to route-derived entries.
 */
@Immutable
data class SitemapOptions(
    val includeRoutes: Boolean = true,
    val entries: List<SitemapEntry> = emptyList(),
    val lastModified: String? = null,
    val changeFrequency: SitemapChangeFrequency? = null,
    val priority: Double? = null,
)

/**
 * Complete specification for one static-site generation run.
 *
 * @property baseUrl Absolute `http`/`https` site origin used to derive canonical URLs, default
 *   `og:url` values, `sitemap.xml` `<loc>` URLs, and the default `robots.txt` `Sitemap:` URL.
 * @property routes Ordered routes to compose and render to HTML files.
 * @property renderOptions Document shell configuration passed to [SemanticHtmlRenderer].
 * @property sitemap Sitemap derivation options; `sitemap.xml` is always emitted.
 * @property robots `robots.txt` configuration, or `null` to disable `robots.txt` generation.
 */
class SemanticSiteSpec(
    val baseUrl: String,
    val routes: List<SemanticRoute>,
    val renderOptions: HtmlRenderOptions = HtmlRenderOptions(),
    val sitemap: SitemapOptions = SitemapOptions(),
    val robots: RobotsTxtConfig? = RobotsTxtConfig(),
)

/**
 * Paths written by [SemanticSiteGenerator.generate] for a [SemanticSiteSpec].
 *
 * @property pages Rendered HTML page paths in the same order as [SemanticSiteSpec.routes].
 * @property sitemap Path to the generated `sitemap.xml`, or `null` if none was written.
 * @property robots Path to the generated `robots.txt`, or `null` when disabled.
 */
data class SiteGenerationResult(
    val pages: List<Path>,
    val sitemap: Path?,
    val robots: Path?,
)

/**
 * Application-implemented entry point discovered and invoked by [run.thespot.semantic.ssg.cli.SemanticSiteCli]
 * and the Gradle plugin.
 *
 * Implementations must expose a public no-argument constructor on the application's JVM classpath.
 */
interface SemanticSiteProvider {
    /** Builds the [SemanticSiteSpec] for the given absolute [baseUrl]. */
    fun createSite(baseUrl: String): SemanticSiteSpec
}
