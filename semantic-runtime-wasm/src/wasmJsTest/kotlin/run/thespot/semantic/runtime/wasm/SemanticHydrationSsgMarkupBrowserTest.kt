package run.thespot.semantic.runtime.wasm

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import run.thespot.semantic.core.ExtractedSemantics
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SemanticDomOperation
import run.thespot.semantic.core.SemanticId
import run.thespot.semantic.core.signature
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Hydration against markup exactly as `:semantic-ssg` pretty-prints it, indentation text nodes
 * included: the runtime must reuse every existing element and apply only the real difference.
 */
class SemanticHydrationSsgMarkupBrowserTest {
    private val ssgMarkup = """
        <header data-cmp-id="c-0">
          <h1 data-cmp-id="c-0-0">Compose Semantic Web</h1>
          <nav data-cmp-id="c-0-1">
            <a data-cmp-id="c-0-1-0" href="/">Home</a>
            <a data-cmp-id="c-0-1-1" href="/about">About</a>
          </nav>
        </header>
        <main data-cmp-id="c-1">
          <p data-cmp-id="c-1-0">Body</p>
        </main>
    """.trimIndent()

    @Test
    fun hydratesPrettyPrintedSsgMarkupInPlaceAndAppliesOnlyTheDifference() {
        val root = document.createElement("div") as HTMLElement
        root.id = "semantic-root-ssg-markup"
        // Fixture setup only: the library itself never writes markup through an HTML sink.
        root.innerHTML = ssgMarkup
        document.body!!.appendChild(root)

        val headerBefore = root.querySelector("header[data-cmp-id='c-0']")
        val headingBefore = root.querySelector("h1[data-cmp-id='c-0-0']")
        val aboutBefore = root.querySelector("a[data-cmp-id='c-0-1-1']")
        assertNotNull(headerBefore)
        assertNotNull(headingBefore)
        assertNotNull(aboutBefore)

        val runtime = SemanticWebRuntime(root = root)
        try {
            val nextTree = HtmlSemanticNode(spec = null)
            nextTree.children.add(
                element(
                    HtmlTag.Header,
                    element(HtmlTag.H1, text = "Compose Semantic Web 2"),
                    element(
                        HtmlTag.Nav,
                        element(HtmlTag.A, href = "/", text = "Home"),
                        element(HtmlTag.A, href = "/about", text = "About"),
                    ),
                ),
            )
            nextTree.children.add(
                element(HtmlTag.Main, element(HtmlTag.P, text = "Body")),
            )
            SemanticId.assign(nextTree)

            val result = runtime.hydrate(ExtractedSemantics(nextTree, emptyMap()))

            assertSame(headerBefore, root.querySelector("header[data-cmp-id='c-0']"))
            assertSame(headingBefore, root.querySelector("h1[data-cmp-id='c-0-0']"))
            assertSame(aboutBefore, root.querySelector("a[data-cmp-id='c-0-1-1']"))
            assertEquals("Compose Semantic Web 2", headingBefore.textContent)
            assertEquals("/about", aboutBefore.getAttribute("href"))
            assertTrue(result.createdIds.isEmpty(), "no element may be created: ${result.createdIds}")
            assertTrue(result.removedIds.isEmpty(), "no element may be removed: ${result.removedIds}")
            assertTrue(
                result.operations.isNotEmpty() &&
                    result.operations.all { it is SemanticDomOperation.UpdateText },
                "only the heading text changes, applied as: ${result.operations}",
            )
            assertEquals(nextTree.signature(), SemanticDomTreeReader.read(root).signature())
        } finally {
            runtime.close()
            root.parentNode?.removeChild(root)
        }
    }

    private fun element(
        tag: HtmlTag,
        vararg children: HtmlSemanticNode,
        text: String? = null,
        href: String? = null,
    ): HtmlSemanticNode {
        val node = HtmlSemanticNode(spec = HtmlSemanticSpec(tag = tag, text = text, href = href))
        node.children.addAll(children)
        return node
    }
}
