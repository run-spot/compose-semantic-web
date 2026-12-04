package run.thespot.semantic.sample

import run.thespot.semantic.core.RobotsRule
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.ssg.HtmlRenderOptions
import run.thespot.semantic.ssg.SemanticSiteProvider
import run.thespot.semantic.ssg.SemanticSiteSpec
import run.thespot.semantic.ssg.SitemapOptions

/**
 * JVM-side [SemanticSiteProvider] invoked by `:semantic-gradle-plugin` via `SemanticSiteCli` to
 * render [SampleSite.routes], `sitemap.xml`, and `robots.txt`.
 */
class SampleSiteProvider : SemanticSiteProvider {
    override fun createSite(baseUrl: String): SemanticSiteSpec = SemanticSiteSpec(
        baseUrl = baseUrl,
        routes = SampleSite.routes,
        renderOptions = HtmlRenderOptions(
            scriptSrc = SampleSite.SCRIPT_SRC,
            includeCriticalCss = true,
            fontStylesheetUrl = "https://fonts.googleapis.com/css2?family=Roboto:wght@400;500&display=swap",
            pageBackgroundColor = "#F8FAFC",
            contentMaxWidthPx = 880f,
            contentPaddingHorizontalPx = 24f,
            contentPaddingVerticalPx = 32f,
            contentGapPx = 24f,
        ),
        sitemap = SitemapOptions(
            lastModified = "2026-12-03",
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
