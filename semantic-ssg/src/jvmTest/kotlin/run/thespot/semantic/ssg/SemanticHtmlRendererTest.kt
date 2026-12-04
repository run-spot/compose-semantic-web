package run.thespot.semantic.ssg

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.JsonLd
import run.thespot.semantic.core.OpenGraphType
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.TwitterCard
import run.thespot.semantic.core.TwitterCardType
import run.thespot.semantic.core.htmlSemantic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SemanticHtmlRendererTest {
    @Test
    fun rendersExactFullHtmlDocumentForSmallPage() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText("Hello", Modifier.htmlSemantic(HtmlTag.H1))
            }
        }
        val metadata = PageMetadata(
            title = "Page title",
            description = "Short description",
            canonical = "https://example.com/",
            jsonLd = """{"@context":"https://schema.org"}""",
        )

        val html = SemanticHtmlRenderer().render(tree, metadata)
        val expected = """
            <!DOCTYPE html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>Page title</title>
              <meta name="description" content="Short description">
              <link rel="canonical" href="https://example.com/">
              <meta property="og:title" content="Page title">
              <meta property="og:description" content="Short description">
              <script type="application/ld+json">{"@context":"https://schema.org"}</script>
            </head>
            <body>
              <div id="semantic-root">
                <main data-cmp-id="c-0">
                  <h1 data-cmp-id="c-0-0">Hello</h1>
                </main>
              </div>
              <canvas id="ComposeTarget"></canvas>
              <script type="module" src="/app.js"></script>
            </body>
            </html>
        """.trimIndent() + "\n"

        assertEquals(expected, html)
    }

    @Test
    fun escapesScriptTagsInTextAndAttributes() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText(
                    """<script>alert("xss")</script> & 'quote'""",
                    Modifier.htmlSemantic(HtmlTag.P),
                )
                Box(
                    Modifier
                        .size(width = 120.dp, height = 32.dp)
                        .htmlSemantic(
                            tag = HtmlTag.Input,
                            ariaLabel = """Search & "filter"""",
                            attributes = mapOf(
                                "type" to "text",
                                "placeholder" to """<script>bad()</script>""",
                                "value" to """" onclick="alert(1)""",
                            ),
                        ),
                )
            }
        }

        val html = SemanticHtmlRenderer().render(tree, PageMetadata(title = """A <script>& "B""""))

        assertTrue(
            html.contains("""<title>A &lt;script&gt;&amp; &quot;B&quot;</title>"""),
            "Title must be HTML-escaped",
        )
        assertTrue(
            html.contains(
                """<p data-cmp-id="c-0-0">&lt;script&gt;alert(&quot;xss&quot;)&lt;/script&gt; &amp; &#39;quote&#39;</p>""",
            ),
            "Text content must be HTML-escaped",
        )
        assertTrue(
            html.contains(
                """<input data-cmp-id="c-0-1" aria-label="Search &amp; &quot;filter&quot;" type="text" placeholder="&lt;script&gt;bad()&lt;/script&gt;" value="&quot; onclick=&quot;alert(1)">""",
            ),
            "Attribute values must be HTML-escaped and emitted in canonical order",
        )
        assertFalse(html.contains("<script>alert"))
        assertFalse(html.contains("<script>bad"))
    }

    @Test
    fun dropsUnsafeJavascriptHrefWhileKeepingElement() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText("Click me", Modifier.htmlSemantic(HtmlTag.A, href = "javascript:alert(1)"))
                BasicText("Safe", Modifier.htmlSemantic(HtmlTag.A, href = "https://example.com/safe"))
            }
        }

        val html = SemanticHtmlRenderer().render(tree, PageMetadata(title = "Links"))

        assertTrue(html.contains("""<a data-cmp-id="c-0-0">Click me</a>"""))
        assertTrue(html.contains("""<a data-cmp-id="c-0-1" href="https://example.com/safe">Safe</a>"""))
        assertFalse(html.contains("javascript:"))
    }

    @Test
    fun neutralizesScriptBreakoutInJsonLd() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText("JsonLd", Modifier.htmlSemantic(HtmlTag.H1))
            }
        }
        val metadata = PageMetadata(
            title = "JsonLd",
            jsonLd = """{"name":"</script><script>alert(1)</script>&""" + "\u2028\u2029" + """"}""",
        )

        val html = SemanticHtmlRenderer().render(tree, metadata)

        assertTrue(
            html.contains(
                """<script type="application/ld+json">{"name":"\u003c/script\u003e\u003cscript\u003ealert(1)\u003c/script\u003e\u0026\u2028\u2029"}</script>""",
            ),
        )
        assertFalse(html.contains("</script><script>"))
    }

    @Test
    fun refusesEventHandlerAndScriptUrlAttributesFromCustomAttributes() {
        val tree = HeadlessSemanticComposition().capture {
            Column(
                Modifier.htmlSemantic(
                    tag = HtmlTag.Main,
                    attributes = mapOf(
                        "onclick" to "alert(1)",
                        "ONERROR" to "alert(2)",
                        "srcdoc" to "<script>alert(3)</script>",
                        "bad name" to "space-in-name",
                        "1bad" to "digit-first",
                        "formaction" to "javascript:alert(4)",
                        "poster" to "/poster.png",
                        "data-ok" to "kept",
                    ),
                ),
            ) {
                BasicText("Hardened", Modifier.htmlSemantic(HtmlTag.H1))
            }
        }

        val html = SemanticHtmlRenderer().render(tree, PageMetadata(title = "Hardened"))

        assertTrue(html.contains(""" data-ok="kept"""))
        assertTrue(html.contains(""" poster="/poster.png"""))
        assertFalse(html.contains("onclick"), "Event handler attributes must never be serialized")
        assertFalse(html.contains("ONERROR"), "Event handler attributes must never be serialized")
        assertFalse(html.contains("srcdoc"), "srcdoc must never be serialized")
        assertFalse(html.contains("javascript:"), "Unsafe URL attributes must be dropped")
        assertFalse(html.contains("space-in-name"), "Invalid attribute names must be dropped")
        assertFalse(html.contains("digit-first"), "Invalid attribute names must be dropped")
    }

    @Test
    fun handlesEmptyDescriptionAndOrdersRemainingAttributes() {
        val tree = HeadlessSemanticComposition().capture {
            Column(
                Modifier.htmlSemantic(
                    tag = HtmlTag.Main,
                    role = "main",
                    ariaLabel = "Content",
                    attributes = mapOf(
                        "data-z" to "last",
                        "data-a" to "first",
                        "data-empty" to "",
                    ),
                ),
            ) {
                BasicText("Minimal", Modifier.htmlSemantic(HtmlTag.H1))
            }
        }
        val metadata = PageMetadata(
            title = "Minimal",
            description = "",
        )

        val html = SemanticHtmlRenderer(
            HtmlRenderOptions(includeHydrationScript = false),
        ).render(tree, metadata)

        assertFalse(html.contains("""name="description""""))
        assertFalse(html.contains("""property="og:description""""))
        assertFalse(html.contains("""type="module""""))
        assertTrue(
            html.contains(
                """<main data-cmp-id="c-0" role="main" aria-label="Content" data-a="first" data-z="last">""",
            ),
        )
    }

    @Test
    fun rendersBareTextInlineAndInBlockContainers() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                Box(Modifier.htmlSemantic(HtmlTag.Button)) {
                    BasicText("Submit")
                }
                BasicText("Loose <text>")
            }
        }

        val html = SemanticHtmlRenderer().render(tree, PageMetadata(title = "Bare text"))

        assertTrue(html.contains("""    <main data-cmp-id="c-0">"""))
        assertTrue(html.contains("""      <button data-cmp-id="c-0-0">Submit</button>"""))
        assertTrue(html.contains("""      Loose &lt;text&gt;"""))
    }

    @Test
    fun rendersTwitterCardAndTypedStructuredDataAndNeutralizesScriptBreakout() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText("Article", Modifier.htmlSemantic(HtmlTag.H1))
            }
        }
        val metadata = PageMetadata(
            title = "SEO Guide",
            description = "Structured metadata guide",
            canonical = "https://example.com/guide",
            ogType = OpenGraphType.Article,
            ogUrl = "https://example.com/guide",
            ogImage = "https://example.com/og.png",
            ogSiteName = "Example",
            twitter = TwitterCard(
                card = TwitterCardType.SummaryLargeImage,
                image = "https://example.com/twitter.png",
                site = "@example",
            ),
            structuredData = listOf(
                JsonLd.Article(
                    headline = "Safe </script><script>alert(1)</script> & Guide",
                    url = "https://example.com/guide",
                    datePublished = "2026-12-03",
                ),
            ),
        )

        val html = SemanticHtmlRenderer().render(tree, metadata)

        assertTrue(html.contains("""  <meta property="og:type" content="article">"""))
        assertTrue(html.contains("""  <meta property="og:url" content="https://example.com/guide">"""))
        assertTrue(html.contains("""  <meta property="og:image" content="https://example.com/og.png">"""))
        assertTrue(html.contains("""  <meta property="og:site_name" content="Example">"""))
        assertTrue(html.contains("""  <meta name="twitter:card" content="summary_large_image">"""))
        assertTrue(html.contains("""  <meta name="twitter:title" content="SEO Guide">"""))
        assertTrue(html.contains("""  <meta name="twitter:description" content="Structured metadata guide">"""))
        assertTrue(html.contains("""  <meta name="twitter:image" content="https://example.com/twitter.png">"""))
        assertTrue(html.contains("""  <meta name="twitter:site" content="@example">"""))
        assertTrue(
            html.contains(
                """  <script type="application/ld+json">{"@context":"https://schema.org","@type":"Article","headline":"Safe \u003c/script\u003e\u003cscript\u003ealert(1)\u003c/script\u003e \u0026 Guide","url":"https://example.com/guide","datePublished":"2026-12-03"}</script>""",
            ),
        )
        assertFalse(html.contains("</script><script>"))
    }

    @Test
    fun emitsSanitizedFontStylesheetLinkAndDropsUnsafeSchemes() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText("Hello", Modifier.htmlSemantic(HtmlTag.H1))
            }
        }
        val safeUrl = "https://fonts.googleapis.com/css2?family=Roboto:wght@400;500&display=swap"
        val withSafeFont = SemanticHtmlRenderer(
            HtmlRenderOptions(
                includeCriticalCss = true,
                fontStylesheetUrl = safeUrl,
            ),
        ).render(tree, PageMetadata(title = "Font parity"))

        assertTrue(
            withSafeFont.contains(
                """  <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Roboto:wght@400;500&amp;display=swap">""",
            ),
            "Safe font stylesheet URL must be emitted and HTML-attribute escaped",
        )
        assertTrue(
            withSafeFont.indexOf("""rel="stylesheet"""") < withSafeFont.indexOf("""id="semantic-critical-css""""),
            "Font stylesheet link must precede inline critical CSS",
        )
        assertTrue(
            withSafeFont.contains("font-synthesis:none") || withSafeFont.contains("font-synthesis: none"),
            "Critical CSS must disable browser faux-bold synthesis",
        )

        val withUnsafeFont = SemanticHtmlRenderer(
            HtmlRenderOptions(fontStylesheetUrl = "javascript:alert(1)"),
        ).render(tree, PageMetadata(title = "Unsafe font"))

        assertFalse(
            withUnsafeFont.contains("""rel="stylesheet""""),
            "Unsafe font stylesheet schemes must be dropped",
        )
    }
}
