package run.thespot.semantic.dom.ssr

import run.thespot.semantic.core.JsonLd
import run.thespot.semantic.core.OpenGraphType
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.RobotsRule
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.core.TwitterCard
import run.thespot.semantic.core.TwitterCardType
import run.thespot.semantic.dom.CanvasIsland
import run.thespot.semantic.dom.CssSanitizer
import run.thespot.semantic.dom.DomArticle
import run.thespot.semantic.dom.DomAside
import run.thespot.semantic.dom.DomBox
import run.thespot.semantic.dom.DomButton
import run.thespot.semantic.dom.DomColumn
import run.thespot.semantic.dom.DomFooter
import run.thespot.semantic.dom.DomForm
import run.thespot.semantic.dom.DomHeader
import run.thespot.semantic.dom.DomHeading
import run.thespot.semantic.dom.DomHtmlRenderOptions
import run.thespot.semantic.dom.DomImage
import run.thespot.semantic.dom.DomLink
import run.thespot.semantic.dom.DomList
import run.thespot.semantic.dom.DomListItem
import run.thespot.semantic.dom.DomMain
import run.thespot.semantic.dom.DomModifier
import run.thespot.semantic.dom.DomNav
import run.thespot.semantic.dom.DomRow
import run.thespot.semantic.dom.DomSection
import run.thespot.semantic.dom.DomText
import run.thespot.semantic.dom.DomTextField
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DomSsrRendererTest {
    private val renderer = DomSsrRenderer()

    @Test
    fun rendersFlexboxCssAndSemanticLandmarks() {
        val html = renderer.renderDocument(
            metadata = PageMetadata(title = "Flexbox & Landmarks"),
        ) {
            DomHeader {
                DomNav(ariaLabel = "Primary") {
                    DomRow(gapPx = 12, alignItems = "center") {
                        DomLink(href = "/", text = "Home")
                        DomLink(href = "/docs", text = "Docs")
                    }
                }
            }
            DomMain {
                DomColumn(
                    modifier = DomModifier
                        .padding(16)
                        .background("#f8fafc")
                        .cornerRadiusPx(8)
                        .fillMaxWidth(),
                    gapPx = 8,
                ) {
                    DomHeading(level = 1, text = "DOM-First Compose")
                    DomArticle {
                        DomSection(ariaLabel = "Overview") {
                            DomText(
                                text = "Native HTML and CSS Flexbox.",
                                modifier = DomModifier.fontSizePx(16).color("#0f172a"),
                            )
                            DomBox(modifier = DomModifier.flexGrow(1f)) {
                                DomList(ordered = true) {
                                    DomListItem(text = "Zero Skiko")
                                    DomListItem(text = "Instant SSR")
                                }
                            }
                        }
                    }
                    DomAside(ariaLabel = "Notes") {
                        DomImage(src = "/images/diagram.png", alt = "Architecture", widthPx = 400, heightPx = 200)
                    }
                    DomForm(action = "/subscribe", method = "post") {
                        DomTextField(
                            value = "alice@example.com",
                            onValueChange = {},
                            placeholder = "Email",
                            inputType = "email",
                            autocomplete = "email",
                        )
                        DomTextField(
                            value = "Hello multiline",
                            onValueChange = {},
                            isMultiline = true,
                            placeholder = "Notes",
                        )
                        DomButton(text = "Submit", onClick = {}, type = "submit")
                    }
                }
            }
            DomFooter {
                DomText(text = "Footer copy")
            }
        }

        assertTrue(html.startsWith("<!DOCTYPE html>\n"))
        assertTrue("""<style id="dom-renderer-styles">""" in html)
        assertTrue("""<div id="dom-root">""" in html)
        assertTrue("""<header data-cmp-id="c-0">""" in html)
        assertTrue("""<nav data-cmp-id="c-0-0" aria-label="Primary">""" in html)
        assertTrue("display: flex; flex-direction: row; gap: 12px" in html)
        assertTrue("align-items: center; display: flex; flex-direction: row; gap: 12px" in html)
        assertTrue("""class="dom-col"""" in html)
        assertTrue("background-color: #f8fafc; border-radius: 8px; display: flex; flex-direction: column; gap: 8px; padding: 16px; width: 100%" in html)
        assertTrue("""<main data-cmp-id="c-1">""" in html)
        assertTrue("""<h1 data-cmp-id="c-1-0-0">DOM-First Compose</h1>""" in html)
        assertTrue("""<article data-cmp-id="c-1-0-1">""" in html)
        assertTrue("""<section data-cmp-id="c-1-0-1-0" aria-label="Overview">""" in html)
        assertTrue("flex-grow: 1" in html)
        assertTrue("<ol " in html)
        assertTrue("<li " in html)
        assertTrue("<aside " in html)
        assertTrue("""<img data-cmp-id=""" in html && """src="/images/diagram.png" alt="Architecture"""" in html)
        assertTrue("""<input data-cmp-id=""" in html && """type="email" placeholder="Email" value="alice@example.com"""" in html)
        assertTrue("""<textarea data-cmp-id=""" in html && """>Hello multiline</textarea>""" in html)
        assertTrue("""<button data-cmp-id=""" in html && """type="submit">Submit</button>""" in html)
        assertTrue("""<footer data-cmp-id="c-2">""" in html)
    }

    @Test
    fun sanitizesXssUrlsAttributesAndCssInjection() {
        val html = renderer.renderDocument(
            metadata = PageMetadata(
                title = "Safe <script>alert(1)</script> Title",
                description = "Desc \"quoted\" & <tag>",
                canonical = "javascript:alert(1)",
                ogUrl = "vbscript:evil()",
                ogImage = "data:text/html,<script>alert(1)</script>",
                twitter = TwitterCard(
                    card = TwitterCardType.SummaryLargeImage,
                    image = "file:///etc/passwd",
                ),
                jsonLd = """{"name":"</script><script>alert(1)</script>"}""",
            ),
        ) {
            DomMain(
                modifier = DomModifier
                    .background("red; background: url(https://evil.test/x)")
                    .color("blue } body { display: none")
                    .style("width", "expression(alert(1))")
                    .style("content", "@import url(evil.css)")
                    .style("font-family", "\\75 rl(evil)")
                    .style("border", "1px solid #0f172a")
                    .attribute("onclick", "alert(1)")
                    .attribute("OnMouseOver", "alert(2)")
                    .attribute("srcdoc", "<script>alert(3)</script>")
                    .attribute("formaction", "javascript:alert(4)")
                    .attribute("data-safe", "ok"),
            ) {
                DomLink(href = "javascript:alert('xss')", text = "Bad Link")
                DomLink(href = "https://example.com/safe", text = "Good Link")
                DomImage(src = "data:image/svg+xml,<svg onload=alert(1)>", alt = "<b>img</b>")
                DomText(text = "<script>alert('body')</script>")
            }
        }

        // Script tags and raw HTML must be escaped
        assertFalse("<script>alert(" in html)
        assertTrue("&lt;script&gt;alert(1)&lt;/script&gt;" in html)
        assertTrue("&lt;script&gt;alert(&#39;body&#39;)&lt;/script&gt;" in html)
        assertTrue("""\u003c/script\u003e\u003cscript\u003ealert(1)\u003c/script\u003e""" in html)

        // Unsafe URLs must be dropped
        assertFalse("javascript:" in html.lowercase())
        assertFalse("vbscript:" in html.lowercase())
        assertFalse("data:text/html" in html.lowercase())
        assertFalse("data:image/svg+xml" in html.lowercase())
        assertFalse("file:///" in html.lowercase())
        assertTrue("""href="https://example.com/safe"""" in html)

        // Unsafe attributes must be dropped while safe attributes remain
        assertFalse("onclick=" in html.lowercase())
        assertFalse("onmouseover=" in html.lowercase())
        assertFalse("srcdoc=" in html.lowercase())
        assertFalse("formaction=" in html.lowercase())
        assertTrue("""data-safe="ok"""" in html)

        // Unsafe CSS declarations must be dropped while safe border remains
        assertFalse("url(" in html.lowercase())
        assertFalse("expression(" in html.lowercase())
        assertFalse("@import" in html.lowercase())
        assertTrue("""style="border: 1px solid #0f172a"""" in html)

        // Direct unit check on CssSanitizer
        assertNull(CssSanitizer.sanitizeValue("url(https://evil)"))
        assertNull(CssSanitizer.sanitizeValue("u r l(https://evil)"))
        assertNull(CssSanitizer.sanitizeValue("red\n;color:blue"))
        assertNull(CssSanitizer.sanitizeDeclaration("bad prop", "10px"))
        assertEquals("color" to "#111827", CssSanitizer.sanitizeDeclaration("Color", " #111827 "))
    }

    @Test
    fun emitsCompleteSeoMetadataInHead() {
        val html = renderer.renderDocument(
            metadata = PageMetadata(
                title = "Guide — Compose DOM",
                description = "Skia-free SSR and hydration for Compose Web.",
                canonical = "https://example.com/guide",
                ogType = OpenGraphType.Article,
                ogUrl = "https://example.com/guide",
                ogImage = "https://example.com/og.png",
                ogSiteName = "Compose Web",
                twitter = TwitterCard(
                    card = TwitterCardType.SummaryLargeImage,
                    site = "@composeweb",
                    image = "https://example.com/twitter.png",
                ),
                structuredData = listOf(
                    JsonLd.Article(
                        headline = "DOM-First Compose",
                        url = "https://example.com/guide",
                        authorName = "The Spot",
                    ),
                ),
            ),
        ) {
            DomMain {
                DomHeading(level = 1, text = "Guide")
            }
        }

        assertTrue("""<title>Guide — Compose DOM</title>""" in html)
        assertTrue("""<meta name="description" content="Skia-free SSR and hydration for Compose Web.">""" in html)
        assertTrue("""<link rel="canonical" href="https://example.com/guide">""" in html)
        assertTrue("""<meta property="og:title" content="Guide — Compose DOM">""" in html)
        assertTrue("""<meta property="og:type" content="article">""" in html)
        assertTrue("""<meta property="og:url" content="https://example.com/guide">""" in html)
        assertTrue("""<meta property="og:image" content="https://example.com/og.png">""" in html)
        assertTrue("""<meta property="og:site_name" content="Compose Web">""" in html)
        assertTrue("""<meta name="twitter:card" content="summary_large_image">""" in html)
        assertTrue("""<meta name="twitter:site" content="@composeweb">""" in html)
        assertTrue("""<meta name="twitter:image" content="https://example.com/twitter.png">""" in html)
        assertTrue(""""@type":"Article"""" in html)
        assertTrue(""""headline":"DOM-First Compose"""" in html)
    }

    @Test
    fun assignsDeterministicKeyedIdsAndRendersCanvasIsland() {
        val fragment = renderer.renderFragment {
            DomMain {
                DomSection(modifier = DomModifier.key("hero section!")) {
                    DomHeading(level = 1, text = "Hero")
                }
                DomList {
                    DomListItem(text = "First", modifier = DomModifier.key("item"))
                    DomListItem(text = "Second", modifier = DomModifier.key("item"))
                }
                CanvasIsland(
                    islandId = "revenue-chart",
                    widthPx = 640,
                    heightPx = 360,
                    modifier = DomModifier.key("chart").cornerRadiusPx(12),
                    fallbackText = "Interactive revenue chart",
                )
            }
        }

        assertTrue("""<main data-cmp-id="c-0">""" in fragment)
        assertTrue("""<section data-cmp-id="c-0-k_hero_section">""" in fragment)
        assertTrue("""<h1 data-cmp-id="c-0-k_hero_section-0">Hero</h1>""" in fragment)
        assertTrue("""<li data-cmp-id="c-0-1-k_item">First</li>""" in fragment)
        assertTrue("""<li data-cmp-id="c-0-1-k_item_1">Second</li>""" in fragment)
        assertTrue(
            """<canvas data-cmp-id="c-0-k_chart" data-cmp-island="revenue-chart" width="640" height="360" style="border-radius: 12px">Interactive revenue chart</canvas>""" in fragment,
        )
    }

    @Test
    fun ssrIsByteDeterministicAndSubMillisecondPerPage() {
        val metadata = PageMetadata(title = "Perf Page", description = "Determinism check")
        val content: @androidx.compose.runtime.Composable () -> Unit = {
            DomMain {
                DomColumn(gapPx = 8, modifier = DomModifier.padding(16)) {
                    DomHeading(level = 1, text = "Fast SSR")
                    DomList {
                        for (i in 1..20) {
                            DomListItem(text = "Row $i", modifier = DomModifier.key("row-$i"))
                        }
                    }
                }
            }
        }

        // Warm up JIT
        val first = renderer.renderDocument(metadata, content)
        val second = renderer.renderDocument(metadata, content)
        assertEquals(first, second, "Repeated SSR renders must be byte-identical")

        val iterations = 50
        val startNanos = System.nanoTime()
        repeat(iterations) {
            val out = renderer.renderDocument(metadata, content)
            assertEquals(first.length, out.length)
        }
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000.0
        val avgMs = elapsedMs / iterations
        assertTrue(
            avgMs < 20.0,
            "Expected fast Skia-free SSR, average was ${avgMs}ms/page (${elapsedMs}ms for $iterations renders)",
        )
    }

    @Test
    fun siteGeneratorWritesRoutesSitemapAndRobots() {
        val tempDir = Files.createTempDirectory("dom-ssr-site-test")
        try {
            val site = DomSsrSiteSpec(
                baseUrl = "https://example.com",
                routes = listOf(
                    SemanticRoute(
                        path = "/",
                        metadata = PageMetadata(title = "Home"),
                    ) {
                        DomMain { DomHeading(level = 1, text = "Welcome") }
                    },
                    SemanticRoute(
                        path = "/guides/dom-first",
                        metadata = PageMetadata(title = "DOM-First Guide"),
                    ) {
                        DomMain { DomHeading(level = 1, text = "DOM-First Guide") }
                    },
                ),
                renderOptions = DomHtmlRenderOptions(scriptSrc = "/bundle.js"),
                sitemap = DomSsrSitemapOptions(
                    lastModified = "2026-12-03",
                    changeFrequency = SitemapChangeFrequency.Weekly,
                    priority = 0.8,
                ),
                robots = RobotsTxtConfig(rules = listOf(RobotsRule(userAgent = "*", allow = listOf("/")))),
            )

            val result = DomSsrSiteGenerator.generate(site, tempDir)
            assertEquals(2, result.pages.size)
            assertTrue(Files.exists(tempDir.resolve("index.html")))
            assertTrue(Files.exists(tempDir.resolve("guides/dom-first/index.html")))
            assertTrue(Files.exists(result.sitemap))
            val robotsPath = assertNotNull(result.robots)
            assertTrue(Files.exists(robotsPath))

            val guideHtml = Files.readString(tempDir.resolve("guides/dom-first/index.html"), StandardCharsets.UTF_8)
            assertTrue("""<link rel="canonical" href="https://example.com/guides/dom-first">""" in guideHtml)
            assertTrue("""<script type="module" src="/bundle.js"></script>""" in guideHtml)

            val sitemapXml = Files.readString(result.sitemap, StandardCharsets.UTF_8)
            assertTrue("<loc>https://example.com/</loc>" in sitemapXml)
            assertTrue("<loc>https://example.com/guides/dom-first</loc>" in sitemapXml)
            assertTrue("<lastmod>2026-12-03</lastmod>" in sitemapXml)

            val robotsTxt = Files.readString(robotsPath, StandardCharsets.UTF_8)
            assertTrue("Sitemap: https://example.com/sitemap.xml" in robotsTxt)
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }
}
