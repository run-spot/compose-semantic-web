package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class HtmlSemanticDomModelTest {
    @Test
    fun joinsOwnTextWithDirectBareTextChildrenInline() {
        val button = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Button, text = "Save"))
        button.children.add(HtmlSemanticNode(spec = null, text = "changes"))
        button.children.add(HtmlSemanticNode(spec = null, text = "now"))

        assertEquals(
            listOf(HtmlSemanticDomChild.Text("Save changes now")),
            HtmlSemanticDomModel.childrenOf(button),
        )
    }

    @Test
    fun rendersOwnTextThenChildrenWhenTaggedDescendantsExist() {
        val section = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Section, text = "Intro"))
        val heading = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H2, text = "Details"))
        val trailing = HtmlSemanticNode(spec = null, text = "Footnote")
        section.children.add(heading)
        section.children.add(trailing)

        val children = HtmlSemanticDomModel.childrenOf(section)
        assertEquals(3, children.size)
        assertEquals(HtmlSemanticDomChild.Text("Intro"), children[0])
        assertEquals(HtmlSemanticDomChild.Element(heading), children[1])
        assertEquals(HtmlSemanticDomChild.Text("Footnote"), children[2])
    }

    @Test
    fun emptyElementAndVoidElementYieldNoChildren() {
        val emptyP = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.P))
        assertEquals(emptyList(), HtmlSemanticDomModel.childrenOf(emptyP))

        val img = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Img, text = "ignored", src = "/a.png", alt = ""))
        img.children.add(HtmlSemanticNode(spec = null, text = "also ignored"))
        assertEquals(emptyList(), HtmlSemanticDomModel.childrenOf(img))
    }

    @Test
    fun emitsAttributesInCanonicalOrderAndFiltersUnsafeEntries() {
        val node = HtmlSemanticNode(
            spec = HtmlSemanticSpec(
                tag = HtmlTag.A,
                role = "link",
                ariaLabel = "Docs",
                href = "https://example.com/docs",
                attributes = mapOf(
                    "data-z" to "last",
                    "data-a" to "first",
                    "data-empty" to "",
                    "onclick" to "alert(1)",
                    "srcdoc" to "<script></script>",
                    "formaction" to "javascript:alert(1)",
                    "poster" to "/poster.png",
                ),
            ),
            id = "c-0",
        )

        assertEquals(
            listOf(
                "data-cmp-id" to "c-0",
                "role" to "link",
                "aria-label" to "Docs",
                "href" to "https://example.com/docs",
                "data-a" to "first",
                "data-z" to "last",
                "poster" to "/poster.png",
            ),
            HtmlSemanticAttributes.of(node),
        )
    }

    @Test
    fun signatureNormalizesWhitespaceAndDistinguishesStructure() {
        val first = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID).apply {
            children.add(
                HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1, text = "  Hello   \n  world  "), id = "c-0"),
            )
        }
        val second = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID).apply {
            children.add(
                HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1), id = "c-0").apply {
                    children.add(HtmlSemanticNode(spec = null, text = "Hello world"))
                },
            )
        }
        val third = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID).apply {
            children.add(
                HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H2, text = "Hello world"), id = "c-0"),
            )
        }

        assertEquals(first.signature(), second.signature())
        assertNotEquals(first.signature(), third.signature())
        assertEquals(false, '\n' in first.signature())
    }
}
