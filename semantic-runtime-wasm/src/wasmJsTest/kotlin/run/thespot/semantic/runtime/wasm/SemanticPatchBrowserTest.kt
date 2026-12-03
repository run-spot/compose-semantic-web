package run.thespot.semantic.runtime.wasm

import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import run.thespot.semantic.core.ExtractedSemantics
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SemanticId
import run.thespot.semantic.core.signature
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SemanticPatchBrowserTest {
    private fun mountRoot(id: String): HTMLElement {
        val el = document.createElement("div") as HTMLElement
        el.id = id
        document.body!!.appendChild(el)
        return el
    }

    @Test
    fun updatePatchesTextAttributesTagsAndChildrenWhilePreservingUntouchedElements() {
        val root = mountRoot("semantic-root-patch-test")
        val runtime = SemanticWebRuntime(root, document)
        try {
            val initial = HtmlSemanticNode(spec = null).apply {
                val main = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main, ariaLabel = "Initial"))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1, text = "Old title")))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.A, text = "Docs", href = "/v1")))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.P, text = "Will be removed")))
                children.add(main)
                SemanticId.assign(this)
            }

            runtime.hydrate(ExtractedSemantics(initial, emptyMap()))
            val mainEl = root.querySelector("""[data-cmp-id="c-0"]""")
            val linkEl = root.querySelector("""[data-cmp-id="c-0-1"]""")
            assertNotNull(mainEl)
            assertNotNull(linkEl)

            // Unchanged update must be a no-op.
            val noop = runtime.update(ExtractedSemantics(initial.snapshot(), emptyMap()))
            assertEquals(emptyList(), noop.operations)

            val updated = HtmlSemanticNode(spec = null).apply {
                val main = HtmlSemanticNode(
                    HtmlSemanticSpec(
                        tag = HtmlTag.Main,
                        ariaLabel = "Updated",
                        attributes = mapOf("data-state" to "ready"),
                    ),
                )
                // Tag replaced H1 -> H2 and text changed.
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H2, text = "New title")))
                // Untouched tag, updated href attribute and text.
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.A, text = "Guide", href = "/v2")))
                // Third child replaced with a section containing a new nested paragraph.
                val section = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Section))
                section.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.P, text = "Nested body")))
                main.children.add(section)
                children.add(main)
                SemanticId.assign(this)
            }

            val patchResult = runtime.update(ExtractedSemantics(updated, emptyMap()))
            assertTrue(patchResult.operations.isNotEmpty())
            assertSame(mainEl, root.querySelector("""[data-cmp-id="c-0"]"""))
            assertSame(linkEl, root.querySelector("""[data-cmp-id="c-0-1"]"""))

            assertEquals("Updated", mainEl.getAttribute("aria-label"))
            assertEquals("ready", mainEl.getAttribute("data-state"))
            assertEquals("h2", root.querySelector("""[data-cmp-id="c-0-0"]""")?.tagName?.lowercase())
            assertEquals("New title", root.querySelector("""[data-cmp-id="c-0-0"]""")?.textContent)
            assertEquals("/v2", linkEl.getAttribute("href"))
            assertEquals("Guide", linkEl.textContent)
            assertEquals("section", root.querySelector("""[data-cmp-id="c-0-2"]""")?.tagName?.lowercase())
            assertEquals("Nested body", root.querySelector("""[data-cmp-id="c-0-2-0"]""")?.textContent)
            assertEquals(updated.signature(), SemanticDomTreeReader.read(root).signature())

            // Remove the section child completely.
            val trimmed = HtmlSemanticNode(spec = null).apply {
                val main = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main, ariaLabel = "Updated"))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H2, text = "New title")))
                main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.A, text = "Guide", href = "/v2")))
                children.add(main)
                SemanticId.assign(this)
            }

            val removeResult = runtime.update(ExtractedSemantics(trimmed, emptyMap()))
            assertEquals(listOf("c-0-2", "c-0-2-0"), removeResult.removedIds)
            assertNull(root.querySelector("""[data-cmp-id="c-0-2"]"""))
            assertNull(root.querySelector("""[data-cmp-id="c-0-2-0"]"""))
            assertNull(mainEl.getAttribute("data-state"))
            assertEquals(trimmed.signature(), SemanticDomTreeReader.read(root).signature())
        } finally {
            runtime.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun updateReordersStableIdChildrenWithoutRecreatingElements() {
        val root = mountRoot("semantic-root-move-test")
        val runtime = SemanticWebRuntime(root, document)
        try {
            val initial = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID).apply {
                val list = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Ul), id = "list")
                list.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Li, text = "A"), id = "item-a"))
                list.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Li, text = "B"), id = "item-b"))
                list.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Li, text = "C"), id = "item-c"))
                children.add(list)
            }
            runtime.hydrate(ExtractedSemantics(initial, emptyMap()))

            val elA = root.querySelector("""[data-cmp-id="item-a"]""")
            val elB = root.querySelector("""[data-cmp-id="item-b"]""")
            val elC = root.querySelector("""[data-cmp-id="item-c"]""")
            assertNotNull(elA)
            assertNotNull(elB)
            assertNotNull(elC)

            val reordered = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID).apply {
                val list = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Ul), id = "list")
                list.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Li, text = "C"), id = "item-c"))
                list.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Li, text = "A"), id = "item-a"))
                list.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Li, text = "B"), id = "item-b"))
                children.add(list)
            }
            runtime.update(ExtractedSemantics(reordered, emptyMap()))

            assertSame(elA, root.querySelector("""[data-cmp-id="item-a"]"""))
            assertSame(elB, root.querySelector("""[data-cmp-id="item-b"]"""))
            assertSame(elC, root.querySelector("""[data-cmp-id="item-c"]"""))
            assertEquals(reordered.signature(), SemanticDomTreeReader.read(root).signature())
        } finally {
            runtime.close()
            root.parentNode?.removeChild(root)
        }
    }
}
