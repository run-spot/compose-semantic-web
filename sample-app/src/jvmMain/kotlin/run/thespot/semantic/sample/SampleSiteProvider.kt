package run.thespot.semantic.sample

import run.thespot.semantic.core.RobotsRule
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.ssg.HtmlRenderOptions
import run.thespot.semantic.ssg.SemanticSiteProvider
import run.thespot.semantic.ssg.SemanticSiteSpec
import run.thespot.semantic.ssg.SitemapOptions

/**
 * JVM-side [SemanticSiteProvider] invoked by `:semantic-gradle-plugin` via `SemanticSiteCli` to
 * render [SampleSite.routes], `sitemap.xml`, and `robots.txt` in zero-canvas DOM-First mode using
 * design-system-agnostic [SemanticExtractionPolicy.FoundationInferred] extraction over Wanted's
 * unmodified Montage KMP components.
 */
class SampleSiteProvider : SemanticSiteProvider {
    override fun createSite(baseUrl: String): SemanticSiteSpec {
        return SemanticSiteSpec(
            baseUrl = baseUrl,
            routes = SampleSite.routes,
            renderOptions = HtmlRenderOptions(
                scriptSrc = SampleSite.SCRIPT_SRC,
                includeCriticalCss = true,
                includeCanvasMount = false,
                positionByBounds = true,
                pageBackgroundColor = "#F7F7F8",
                fontFamily = SampleSite.FONT_FAMILY,
                fontFaces = SampleSite.FONT_FACES,
                extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                iconLinks = SampleSite.ICON_LINKS,
            ),
            sitemap = SitemapOptions(
                lastModified = "2026-12-04",
                changeFrequency = SitemapChangeFrequency.Weekly,
                priority = 0.8,
            ),
            robots = RobotsTxtConfig(
                rules = listOf(
                    RobotsRule(
                        allow = listOf("/"),
                        disallow = listOf("/admin", "/private/"),
                    ),
                ),
            ),
        )
    }
}
