package run.thespot.semantic.runtime.wasm

import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import run.thespot.semantic.core.ExtractedSemantics
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SemanticDomOperation
import run.thespot.semantic.core.SemanticId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SemanticSecurityBrowserTest {
    private fun mountRoot(id: String): HTMLElement {
        val el = document.createElement("div") as HTMLElement
        el.id = id
        document.body!!.appendChild(el)
        return el
    }

    @Test
    fun blocksUnsafeUrlsEventHandlersAndSrcdocFromReachingDom() {
        val root = mountRoot("semantic-root-security-test")
        val runtime = SemanticWebRuntime(root, document)
        try {
            val tree = HtmlSemanticNode(spec = null).apply {
                val main = HtmlSemanticNode(
                    HtmlSemanticSpec(
                        tag = HtmlTag.Main,
                        attributes = mapOf(
                            "onclick" to "window.__xss = 1",
                            "ONLOAD" to "window.__xss = 2",
                            "srcdoc" to "<script>window.__xss = 3</script>",
                            "formaction" to "javascript:alert(1)",
                            "data-safe" to "allowed",
                        ),
                    ),
                )
                main.children.add(
                    HtmlSemanticNode(
                        HtmlSemanticSpec(
                            tag = HtmlTag.A,
                            text = "Unsafe link",
                            href = "javascript:alert(1)",
                        ),
                    ),
                )
                main.children.add(
                    HtmlSemanticNode(
                        HtmlSemanticSpec(
                            tag = HtmlTag.Img,
                            src = "javascript:alert(2)",
                            alt = "Diagram",
                        ),
                    ),
                )
                children.add(main)
                SemanticId.assign(this)
            }

            runtime.hydrate(ExtractedSemantics(tree, emptyMap()))

            val main = root.querySelector("""[data-cmp-id="c-0"]""")
            val anchor = root.querySelector("""[data-cmp-id="c-0-0"]""")
            val img = root.querySelector("""[data-cmp-id="c-0-1"]""")
            assertNotNull(main)
            assertNotNull(anchor)
            assertNotNull(img)

            assertEquals("allowed", main.getAttribute("data-safe"))
            assertNull(main.getAttribute("onclick"))
            assertNull(main.getAttribute("onload"))
            assertNull(main.getAttribute("srcdoc"))
            assertNull(main.getAttribute("formaction"))
            assertNull(anchor.getAttribute("href"))
            assertEquals("Unsafe link", anchor.textContent)
            assertNull(img.getAttribute("src"))
            assertEquals("Diagram", img.getAttribute("alt"))

            // Direct SetAttribute operations through SemanticDomPatcher must enforce the same policy.
            val index = mutableMapOf<String, Element>("c-0" to main, "c-0-0" to anchor, "c-0-1" to img)
            SemanticDomPatcher(document, root).apply(
                listOf(
                    SemanticDomOperation.SetAttribute("c-0", "onclick", "alert(9)"),
                    SemanticDomOperation.SetAttribute("c-0", "srcdoc", "<script>bad()</script>"),
                    SemanticDomOperation.SetAttribute("c-0-0", "href", "javascript:alert(9)"),
                    SemanticDomOperation.SetAttribute("c-0-1", "src", "data:text/html,<script>bad()</script>"),
                ),
                index,
            )

            assertNull(main.getAttribute("onclick"))
            assertNull(main.getAttribute("srcdoc"))
            assertNull(anchor.getAttribute("href"))
            assertNull(img.getAttribute("src"))
            assertFalse(root.innerHTML.contains("javascript:"))
            assertFalse(root.innerHTML.contains("onclick"))
            assertFalse(root.innerHTML.contains("srcdoc"))
        } finally {
            runtime.close()
            root.parentNode?.removeChild(root)
        }
    }
}
