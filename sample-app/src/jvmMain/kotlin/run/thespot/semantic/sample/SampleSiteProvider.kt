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
 * render [SampleSite.routes], `sitemap.xml`, and `robots.txt` using design-system-agnostic
 * [SemanticExtractionPolicy.FoundationInferred] extraction over Wanted's Montage KMP components.
 */
class SampleSiteProvider : SemanticSiteProvider {
    override fun createSite(baseUrl: String): SemanticSiteSpec = SemanticSiteSpec(
        baseUrl = baseUrl,
        routes = SampleSite.routes,
        renderOptions = HtmlRenderOptions(
            scriptSrc = SampleSite.SCRIPT_SRC,
            includeCriticalCss = true,
            pageBackgroundColor = "#F7F7F8",
            contentMaxWidthPx = 920f,
            contentPaddingHorizontalPx = 24f,
            contentPaddingVerticalPx = 28f,
            contentGapPx = 24f,
            extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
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
