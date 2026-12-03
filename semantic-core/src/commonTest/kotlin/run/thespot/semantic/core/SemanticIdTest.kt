package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SemanticIdTest {
    @Test
    fun assignSetsDeterministicStructuralIds() {
        val root = HtmlSemanticNode(null)
        val child0 = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main))
        val grandChild0 = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1, text = "Title"))
        val grandChild1 = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.P, text = "Body"))
        val child1 = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Footer))

        child0.children.add(grandChild0)
        child0.children.add(grandChild1)
        root.children.add(child0)
        root.children.add(child1)

        SemanticId.assign(root)

        assertEquals("c", root.id)
        assertEquals("c-0", child0.id)
        assertEquals("c-0-0", grandChild0.id)
        assertEquals("c-0-1", grandChild1.id)
        assertEquals("c-1", child1.id)

        val firstPassIds = root.walk().map { it.id }.toList()
        assertEquals(listOf("c", "c-0", "c-0-0", "c-0-1", "c-1"), firstPassIds)

        // Assigning a second time is stable and produces identical identifiers.
        SemanticId.assign(root)
        val secondPassIds = root.walk().map { it.id }.toList()
        assertEquals(firstPassIds, secondPassIds)
    }
}
