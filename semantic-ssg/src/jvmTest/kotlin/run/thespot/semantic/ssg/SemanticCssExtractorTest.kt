package run.thespot.semantic.ssg

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticBounds
import run.thespot.semantic.core.SemanticId
import run.thespot.semantic.core.SemanticOverlayMode
import run.thespot.semantic.core.SemanticStyleHint
import run.thespot.semantic.core.htmlSemantic
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemanticCssExtractorTest {
    @Test
    fun emitsZeroCloakingBaseLayoutRulesForDefaultAndCustomIds() {
        val emptyTree = HtmlSemanticNode(spec = null)
        SemanticId.assign(emptyTree)

        val defaultCss = SemanticCssExtractor.extract(emptyTree)
        assertTrue(defaultCss.contains("#semantic-root {\n"))
        assertTrue(defaultCss.contains("  position: relative;\n"))
        assertTrue(defaultCss.contains("#ComposeTarget {\n"))
        assertTrue(defaultCss.contains("  position: fixed;\n"))

        val lower = defaultCss.lowercase(Locale.ROOT)
        assertFalse(lower.contains("display: none"), "Critical CSS must never cloak #semantic-root")
        assertFalse(lower.contains("visibility: hidden"), "Critical CSS must never cloak #semantic-root")
        assertFalse(lower.contains("aria-hidden"), "Critical CSS must never emit aria-hidden")

        val customCss = SemanticCssExtractor.extract(
            tree = emptyTree,
            rootElementId = "app-semantics",
            canvasElementId = "app-canvas",
        )
        assertTrue(customCss.contains("#app-semantics {\n"))
        assertTrue(customCss.contains("#app-canvas {\n"))
    }

    @Test
    fun extractsBoundsAndStyleHintsDeterministicallyFromRealComposeTree() {
        val capture = HeadlessSemanticComposition()
        val renderTree = {
            capture.capture {
                Column(
                    Modifier
                        .padding(12.dp)
                        .htmlSemantic(
                            tag = HtmlTag.Main,
                            style = SemanticStyleHint(
                                backgroundColor = "#ffffff",
                                paddingPx = 12f,
                                borderRadiusPx = 8.5f,
                                overlayMode = SemanticOverlayMode.PointerPassThrough,
                            ),
                        ),
                ) {
                    BasicText(
                        "Critical CSS Heading",
                        Modifier
                            .size(width = 320.dp, height = 44.dp)
                            .htmlSemantic(
                                tag = HtmlTag.H1,
                                key = "hero",
                                style = SemanticStyleHint(
                                    fontSizePx = 28f,
                                    fontWeight = 700,
                                    lineHeightPx = 34.5f,
                                    color = "rgb(15, 23, 42)",
                                    textAlign = "center",
                                    overlayMode = SemanticOverlayMode.TransparentText,
                                ),
                            ),
                    )
                }
            }
        }

        val firstCss = SemanticCssExtractor.extract(renderTree())
        val secondCss = SemanticCssExtractor.extract(renderTree())
        assertEquals(firstCss, secondCss, "Critical CSS extraction must be deterministic")

        assertTrue(firstCss.contains("""[data-cmp-id="c-0"] {"""))
        assertTrue(firstCss.contains("  background-color: #ffffff;\n"))
        assertTrue(firstCss.contains("  padding: 12px;\n"))
        assertTrue(firstCss.contains("  border-radius: 8.5px;\n"))
        assertTrue(firstCss.contains("  pointer-events: none;\n"))

        assertTrue(firstCss.contains("""[data-cmp-id="c-0-k_hero"] {"""))
        assertTrue(firstCss.contains("  --cmp-width: 320px;\n"))
        assertTrue(firstCss.contains("  --cmp-height: 44px;\n"))
        assertTrue(firstCss.contains("  min-height: 44px;\n"))
        assertTrue(firstCss.contains("  font-size: 28px;\n"))
        assertTrue(firstCss.contains("  font-weight: 700;\n"))
        assertTrue(firstCss.contains("  line-height: 34.5px;\n"))
        assertTrue(firstCss.contains("  color: rgb(15, 23, 42);\n"))
        assertTrue(firstCss.contains("  text-align: center;\n"))
        assertTrue(firstCss.contains("  user-select: text;\n"))
    }

    @Test
    fun formatsPixelsDeterministicallyIndependentOfJvmLocale() {
        val originalLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.FRANCE)
            assertEquals("0px", SemanticCssExtractor.formatPx(0f))
            assertEquals("0px", SemanticCssExtractor.formatPx(-0.0f))
            assertEquals("0px", SemanticCssExtractor.formatPx(-0.01f))
            assertEquals("16px", SemanticCssExtractor.formatPx(16.0f))
            assertEquals("16.5px", SemanticCssExtractor.formatPx(16.5f))
            assertEquals("16.3px", SemanticCssExtractor.formatPx(16.26f))
            assertEquals("-4.5px", SemanticCssExtractor.formatPx(-4.5f))

            val node = HtmlSemanticNode(
                spec = HtmlSemanticSpec(
                    tag = HtmlTag.P,
                    style = SemanticStyleHint(fontSizePx = 15.5f, paddingPx = 8.0f),
                ),
                id = "c-0",
                bounds = SemanticBounds(left = 10.26f, top = 20.0f, width = 100.5f, height = 32.0f),
            )
            val root = HtmlSemanticNode(spec = null, id = "c").apply { children += node }
            val css = SemanticCssExtractor.extract(root)

            assertTrue(css.contains("--cmp-left: 10.3px;"))
            assertTrue(css.contains("--cmp-top: 20px;"))
            assertTrue(css.contains("--cmp-width: 100.5px;"))
            assertTrue(css.contains("font-size: 15.5px;"))
            assertTrue(css.contains("padding: 8px;"))
            assertFalse(css.contains("15,5px"), "Decimal separator must never depend on JVM Locale")
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun rejectsDangerousCssValuesAndInjectionPayloads() {
        val maliciousValues = listOf(
            "red; } body { display: none; }",
            "red { color: blue }",
            "red } </style><script>alert(1)</script>",
            "url(https://evil.example/track.png)",
            "URL (https://evil.example/track.png)",
            "expression(alert(1))",
            "@import url('evil.css')",
            "javascript:alert(1)",
            "red\nbackground: blue",
            "red\r\ncolor: green",
            "red\u0000",
            "/* comment */ red",
            "\"quoted\"",
            "'single'",
            "red\\3b color: blue",
            "   ",
            "",
        )

        for (payload in maliciousValues) {
            assertNull(
                SemanticCssExtractor.sanitizeCssValue(payload),
                "Expected malicious CSS value to be rejected: $payload",
            )
        }

        assertEquals("#1f2937", SemanticCssExtractor.sanitizeCssValue("  #1f2937  "))
        assertEquals("rgba(15, 23, 42, 0.85)", SemanticCssExtractor.sanitizeCssValue("rgba(15, 23, 42, 0.85)"))
        assertEquals("var(--brand-primary)", SemanticCssExtractor.sanitizeCssValue("var(--brand-primary)"))

        val root = HtmlSemanticNode(spec = null, id = "c")
        root.children += HtmlSemanticNode(
            spec = HtmlSemanticSpec(
                tag = HtmlTag.P,
                style = SemanticStyleHint(
                    color = "red; } </style><script>alert(1)</script>",
                    backgroundColor = "url(https://evil.example/x.png)",
                    textAlign = "center; @import 'x'",
                    fontSizePx = Float.NaN,
                    fontWeight = 9999,
                ),
            ),
            id = "c-0",
        )
        root.children += HtmlSemanticNode(
            spec = HtmlSemanticSpec(
                tag = HtmlTag.Div,
                style = SemanticStyleHint(color = "#111111"),
            ),
            id = """c-1"] { } </style><script>alert(2)</script>""",
        )

        val css = SemanticCssExtractor.extract(
            tree = root,
            rootElementId = "root</style><script>alert(3)</script>",
            canvasElementId = "canvas{display:none}",
        )

        assertFalse(css.contains("<script>"))
        assertFalse(css.contains("</style>"))
        assertFalse(css.contains("url("))
        assertFalse(css.contains("@import"))
        assertFalse(css.contains("display:none"))
        assertFalse(css.contains("""[data-cmp-id="c-0"]"""), "Node with only rejected declarations must not emit empty rule")
    }

    @Test
    fun neutralizesClosingStyleTagInAnyCasing() {
        val raw = "body { content: '</style></STYLE></StYlE>'; }"
        val neutralized = SemanticCssExtractor.neutralizeStyleBreakout(raw)

        assertFalse(neutralized.lowercase(Locale.ROOT).contains("</style"))
        assertTrue(neutralized.contains("<\\/style>"))
        assertTrue(neutralized.contains("<\\/STYLE>"))
        assertTrue(neutralized.contains("<\\/StYlE>"))
    }

    @Test
    fun htmlRendererInlinesCriticalCssOnlyWhenEnabled() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText(
                    "Styled Title",
                    Modifier
                        .size(width = 240.dp, height = 36.dp)
                        .htmlSemantic(
                            tag = HtmlTag.H1,
                            style = SemanticStyleHint(fontSizePx = 24f, color = "#0f172a"),
                        ),
                )
            }
        }
        val metadata = PageMetadata(title = "Critical CSS Page")

        val defaultHtml = SemanticHtmlRenderer().render(tree, metadata)
        assertFalse(defaultHtml.contains("""<style id="semantic-critical-css">"""))

        val criticalHtml = SemanticHtmlRenderer(
            HtmlRenderOptions(includeCriticalCss = true),
        ).render(tree, metadata)

        val styleStart = criticalHtml.indexOf("""<style id="semantic-critical-css">""")
        val styleEnd = criticalHtml.indexOf("</style>", startIndex = styleStart)
        val headEnd = criticalHtml.indexOf("</head>")

        assertTrue(styleStart > 0, "Expected critical CSS <style> block in <head>")
        assertTrue(styleEnd in (styleStart + 1) until headEnd, "<style> must close inside <head>")
        assertTrue(criticalHtml.contains("#semantic-root {"))
        assertTrue(criticalHtml.contains("font-size: 24px;"))
        assertTrue(criticalHtml.contains("color: #0f172a;"))
        assertTrue(criticalHtml.contains("--cmp-width: 240px;"))
    }

    @Test
    fun positionByBoundsEmitsFontFacesSingleLineNowrapInputExpansionAndSwitchRules() {
        val root = HtmlSemanticNode(spec = null)
        val section = HtmlSemanticNode(
            spec = HtmlSemanticSpec(
                tag = HtmlTag.Section,
                key = "hero",
                style = SemanticStyleHint(backgroundColor = "#FFFFFF", borderRadiusPx = 16f),
            ),
            bounds = SemanticBounds(left = 100f, top = 20f, width = 800f, height = 300f),
        )
        val heading = HtmlSemanticNode(
            spec = HtmlSemanticSpec(
                tag = HtmlTag.H1,
                text = "Single Line Title",
                key = "title",
                style = SemanticStyleHint(fontSizePx = 32f, lineHeightPx = 40f, fontWeight = 700, color = "#111111"),
            ),
            bounds = SemanticBounds(left = 120f, top = 40f, width = 400f, height = 40f),
        )
        val input = HtmlSemanticNode(
            spec = HtmlSemanticSpec(
                tag = HtmlTag.Input,
                key = "field",
                style = SemanticStyleHint(borderColor = "#D0D5DD", borderRadiusPx = 12f, paddingPx = 12f),
            ),
            bounds = SemanticBounds(left = 132f, top = 112f, width = 736f, height = 24f),
        )
        section.children.add(heading)
        section.children.add(input)
        root.children.add(section)
        SemanticId.assign(root)

        val css = SemanticCssExtractor.extract(
            tree = root,
            positionByBounds = true,
            fontFamily = "\"Pretendard\", sans-serif",
            fontFaces = listOf(
                SemanticFontFace(
                    family = "Pretendard",
                    srcUrl = "/assets/pretendard.otf",
                    weight = 600,
                ),
            ),
        )

        assertTrue(css.contains("@font-face {\n  font-family: \"Pretendard\";\n"))
        assertTrue(css.contains("src: url(\"/assets/pretendard.otf\") format(\"opentype\");"))
        assertTrue(css.contains("font-family: \"Pretendard\", sans-serif;"))
        assertTrue(css.contains("width: 800px;"))
        // Single-line heading gets white-space: nowrap to avoid browser advance wrapping collisions
        assertTrue(css.contains("white-space: nowrap;"), css)
        // Input expands outward by 12px on all sides (left: 132-100-12=20px, top: 112-20-12=80px, w: 760px, h: 48px)
        assertTrue(css.contains("left: 20px;"), css)
        assertTrue(css.contains("top: 80px;"), css)
        assertTrue(css.contains("width: 760px;"), css)
        assertTrue(css.contains("height: 48px;"), css)
        // Pre-hydration switch pill rules
        assertTrue(css.contains("#semantic-root:not([data-semantic-hydrated=\"true\"]) [role=\"switch\"]::before"), css)
    }
}
