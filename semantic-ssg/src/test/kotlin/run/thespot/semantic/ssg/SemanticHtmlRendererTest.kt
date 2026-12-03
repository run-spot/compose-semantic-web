package run.thespot.semantic.ssg

import androidx.compose.ui.Modifier
import run.thespot.semantic.core.A
import run.thespot.semantic.core.H1
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.Input
import run.thespot.semantic.core.Main
import run.thespot.semantic.core.P
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.htmlSemantic
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SemanticHtmlRendererTest {
    @Test
    fun rendersExactFullHtmlDocumentForSmallPage() {
        val tree = HeadlessSemanticComposition().capture {
            Main {
                H1("Hello")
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
            Main {
                P("""<script>alert("xss")</script> & 'quote'""")
                Input(
                    value = """" onclick="alert(1)""",
                    placeholder = """<script>bad()</script>""",
                    ariaLabel = """Search & "filter"""",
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
            Main {
                A(href = "javascript:alert(1)", text = "Click me")
                A(href = "https://example.com/safe", text = "Safe")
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
            Main { H1("JsonLd") }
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
            Main(
                modifier = Modifier.htmlSemantic(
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
                H1("Hardened")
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
            Main(
                modifier = Modifier.htmlSemantic(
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
                H1("Minimal")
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
}
