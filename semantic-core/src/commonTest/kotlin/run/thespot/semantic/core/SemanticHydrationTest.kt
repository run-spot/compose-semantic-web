package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals

class SemanticHydrationTest {
    private fun sampleTree(): HtmlSemanticNode {
        val root = HtmlSemanticNode(spec = null)
        val main = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main))
        main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1, text = "Hello")))
        main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.P, text = "World")))
        root.children.add(main)
        SemanticId.assign(root)
        return root
    }

    @Test
    fun fullReuseWhenAllExistingTagsMatchCaseInsensitively() {
        val tree = sampleTree()
        val existing = mapOf(
            "c-0" to SemanticElementDescriptor("MAIN", null),
            "c-0-0" to SemanticElementDescriptor("H1", "Hello"),
            "c-0-1" to SemanticElementDescriptor("p", "World"),
        )

        val plan = SemanticHydration.plan(tree, existing)
        assertEquals(listOf("c-0", "c-0-0", "c-0-1"), plan.reused)
        assertEquals(emptyList(), plan.replaced)
        assertEquals(emptyList(), plan.created)
        assertEquals(emptyList(), plan.removed)
    }

    @Test
    fun classifiesReusedReplacedCreatedAndRemovedDeterministically() {
        val tree = sampleTree()
        val existing = linkedMapOf(
            "c-9" to SemanticElementDescriptor("footer", "Old footer"),
            "c-0" to SemanticElementDescriptor("main", null),
            "c-0-0" to SemanticElementDescriptor("h2", "Hello"),
            "c-2" to SemanticElementDescriptor("aside", "Stale"),
        )

        val plan = SemanticHydration.plan(tree, existing)
        assertEquals(listOf("c-0"), plan.reused)
        assertEquals(listOf("c-0-0"), plan.replaced)
        assertEquals(listOf("c-0-1"), plan.created)
        assertEquals(listOf("c-2", "c-9"), plan.removed)
    }

    @Test
    fun emptyExistingDomMarksAllElementsCreated() {
        val tree = sampleTree()

        val plan = SemanticHydration.plan(tree, emptyMap())
        assertEquals(emptyList(), plan.reused)
        assertEquals(emptyList(), plan.replaced)
        assertEquals(listOf("c-0", "c-0-0", "c-0-1"), plan.created)
        assertEquals(emptyList(), plan.removed)
    }
}
