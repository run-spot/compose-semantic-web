package run.thespot.semantic.sample

import run.thespot.semantic.core.RobotsRule
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.dom.DomHtmlRenderOptions
import run.thespot.semantic.dom.ssr.DomSiteProvider
import run.thespot.semantic.dom.ssr.DomSsrSiteSpec
import run.thespot.semantic.dom.ssr.DomSsrSitemapOptions

/**
 * JVM entry point invoked by `:semantic-gradle-plugin` via `DomSiteCli` to generate the sample
 * application's DOM-first static HTML pages, `sitemap.xml`, and `robots.txt` with zero Skiko and
 * zero hand-written CSS strings.
 */
class SampleSiteProvider : DomSiteProvider {
    override fun createSite(baseUrl: String): DomSsrSiteSpec = DomSsrSiteSpec(
        baseUrl = baseUrl,
        routes = SampleSite.routes,
        renderOptions = DomHtmlRenderOptions(
            rootElementId = "dom-root",
            scriptSrc = SampleSite.SCRIPT_SRC,
            pageBackgroundColor = "#F8FAFC",
        ),
        sitemap = DomSsrSitemapOptions(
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
