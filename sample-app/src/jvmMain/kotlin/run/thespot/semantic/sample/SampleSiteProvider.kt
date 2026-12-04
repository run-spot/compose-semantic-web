package run.thespot.semantic.sample

import run.thespot.semantic.core.RobotsRule
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.ssg.HtmlRenderOptions
import run.thespot.semantic.ssg.SemanticFontFace
import run.thespot.semantic.ssg.SemanticSiteProvider
import run.thespot.semantic.ssg.SemanticSiteSpec
import run.thespot.semantic.ssg.SitemapOptions

/**
 * JVM-side [SemanticSiteProvider] invoked by `:semantic-gradle-plugin` via `SemanticSiteCli` to
 * render [SampleSite.routes], `sitemap.xml`, and `robots.txt` using design-system-agnostic
 * [SemanticExtractionPolicy.FoundationInferred] extraction with exact-coordinate critical CSS and
 * bundled Pretendard fonts over Wanted's Montage KMP components.
 */
class SampleSiteProvider : SemanticSiteProvider {
    override fun createSite(baseUrl: String): SemanticSiteSpec {
        val fontDir = "${SampleSiteConfig.BASE_PATH}/composeResources/com.wanted.android.wanted.design.resources/font"
        return SemanticSiteSpec(
            baseUrl = baseUrl,
            routes = SampleSite.routes,
            renderOptions = HtmlRenderOptions(
                scriptSrc = SampleSite.SCRIPT_SRC,
                includeCriticalCss = true,
                positionByBounds = true,
                pageBackgroundColor = "#F7F7F8",
                fontFamily = "\"Pretendard\", system-ui, -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif",
                fontFaces = listOf(
                    SemanticFontFace("Pretendard", "$fontDir/pretendard_regular.otf", weight = 400),
                    SemanticFontFace("Pretendard", "$fontDir/pretendard_medium.otf", weight = 500),
                    SemanticFontFace("Pretendard", "$fontDir/pretendard_semi_bold.otf", weight = 600),
                    SemanticFontFace("Pretendard", "$fontDir/pretendard_bold.otf", weight = 700),
                ),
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
}
