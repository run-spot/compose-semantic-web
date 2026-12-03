@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.runtime.wasm

import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import run.thespot.semantic.core.ExtractedSemantics
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SemanticId
import run.thespot.semantic.core.signature
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class SemanticHydrationBrowserTest {
    private fun mountRoot(id: String = "semantic-root-hydration-test"): HTMLElement {
        val el = document.createElement("div") as HTMLElement
        el.id = id
        document.body!!.appendChild(el)
        return el
    }

    private fun buildSampleTree(): HtmlSemanticNode {
        val root = HtmlSemanticNode(spec = null)
        val main = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main))
        main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1, text = "Compose Semantic Web")))
        val nav = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Nav, ariaLabel = "Primary"))
        nav.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.A, text = "Home", href = "/")))
        nav.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.A, text = "About", href = "/about")))
        main.children.add(nav)
        root.children.add(main)
        SemanticId.assign(root)
        return root
    }

    @Test
    fun hydrateReusesEveryExistingElementInstanceAndPreservesSignature() {
        val root = mountRoot()
        val runtime = SemanticWebRuntime(root, document)
        try {
            val tree = buildSampleTree()
            val seedIndex = LinkedHashMap<String, Element>()
            SemanticDomPatcher(document, root).render(tree, seedIndex)

            // Simulate SSG pretty-printed indentation whitespace around elements.
            root.insertBefore(document.createTextNode("\n  "), root.firstChild)
            root.appendChild(document.createTextNode("\n"))

            val beforeMain = root.querySelector("""[data-cmp-id="c-0"]""")
            val beforeH1 = root.querySelector("""[data-cmp-id="c-0-0"]""")
            val beforeNav = root.querySelector("""[data-cmp-id="c-0-1"]""")
            val beforeHome = root.querySelector("""[data-cmp-id="c-0-1-0"]""")
            val beforeAbout = root.querySelector("""[data-cmp-id="c-0-1-1"]""")
            assertNotNull(beforeMain)
            assertNotNull(beforeH1)
            assertNotNull(beforeNav)
            assertNotNull(beforeHome)
            assertNotNull(beforeAbout)

            val extracted = ExtractedSemantics(tree = tree, nodesById = emptyMap())
            val firstResult = runtime.hydrate(extracted)
            assertEquals(listOf("c-0", "c-0-0", "c-0-1", "c-0-1-0", "c-0-1-1"), firstResult.reusedIds)
            assertEquals(emptyList(), firstResult.createdIds)
            assertEquals(emptyList(), firstResult.replacedIds)
            assertEquals(emptyList(), firstResult.removedIds)
            assertEquals(emptyList(), firstResult.operations)

            val secondResult = runtime.hydrate(extracted)
            assertEquals(listOf("c-0", "c-0-0", "c-0-1", "c-0-1-0", "c-0-1-1"), secondResult.reusedIds)
            assertEquals(emptyList(), secondResult.createdIds)
            assertEquals(emptyList(), secondResult.operations)

            assertSame(beforeMain, root.querySelector("""[data-cmp-id="c-0"]"""))
            assertSame(beforeH1, root.querySelector("""[data-cmp-id="c-0-0"]"""))
            assertSame(beforeNav, root.querySelector("""[data-cmp-id="c-0-1"]"""))
            assertSame(beforeHome, root.querySelector("""[data-cmp-id="c-0-1-0"]"""))
            assertSame(beforeAbout, root.querySelector("""[data-cmp-id="c-0-1-1"]"""))

            assertEquals(tree.signature(), SemanticDomTreeReader.read(root).signature())
        } finally {
            runtime.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun hydrateRemovesStaleIdsAndReplacesMismatchedTag() {
        val root = mountRoot("semantic-root-hydrate-mismatch")
        val runtime = SemanticWebRuntime(root, document)
        try {
            val initial = HtmlSemanticNode(spec = null).apply {
                val main = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1, text = "Title")))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Footer, text = "Stale")))
                children.add(main)
                SemanticId.assign(this)
            }
            SemanticDomPatcher(document, root).render(initial, LinkedHashMap())
            val beforeMain = root.querySelector("""[data-cmp-id="c-0"]""")

            val next = HtmlSemanticNode(spec = null).apply {
                val main = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H2, text = "Title")))
                children.add(main)
                SemanticId.assign(this)
            }
            val result = runtime.hydrate(ExtractedSemantics(next, emptyMap()))

            assertEquals(listOf("c-0"), result.reusedIds)
            assertEquals(listOf("c-0-0"), result.replacedIds)
            assertEquals(listOf("c-0-1"), result.removedIds)
            assertSame(beforeMain, root.querySelector("""[data-cmp-id="c-0"]"""))
            assertEquals("h2", root.querySelector("""[data-cmp-id="c-0-0"]""")?.tagName?.lowercase())
            assertNull(root.querySelector("""[data-cmp-id="c-0-1"]"""))
            assertEquals(next.signature(), SemanticDomTreeReader.read(root).signature())
        } finally {
            runtime.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun attachRejectsMissingOrCloakedSemanticRoot(): Promise<JsAny?> = withSkikoReady {
        val scene = androidx.compose.ui.ImageComposeScene(width = 200, height = 100) {}
        val hiddenRoot = mountRoot("semantic-root-hidden-test")
        try {
            scene.render(0L).close()
            val owner = scene.semanticsOwners.first()

            assertFailsWith<IllegalStateException> {
                attachSemanticRuntime(
                    owner = owner,
                    document = document,
                    options = SemanticRuntimeOptions(rootElementId = "does-not-exist"),
                )
            }

            hiddenRoot.style.display = "none"
            assertFailsWith<IllegalStateException> {
                attachSemanticRuntime(
                    owner = owner,
                    document = document,
                    options = SemanticRuntimeOptions(rootElementId = hiddenRoot.id),
                )
            }

            hiddenRoot.style.display = "block"
            hiddenRoot.style.visibility = "hidden"
            assertFailsWith<IllegalStateException> {
                attachSemanticRuntime(
                    owner = owner,
                    document = document,
                    options = SemanticRuntimeOptions(rootElementId = hiddenRoot.id),
                )
            }
        } finally {
            scene.close()
            hiddenRoot.parentNode?.removeChild(hiddenRoot)
        }
    }
}
