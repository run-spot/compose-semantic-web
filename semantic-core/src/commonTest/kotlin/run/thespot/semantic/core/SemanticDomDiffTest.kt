package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SemanticDomDiffTest {
    private sealed interface FakeNode {
        data class TextNode(var value: String) : FakeNode
        class ElementNode(
            var tag: HtmlTag,
            val attributes: MutableMap<String, String> = LinkedHashMap(),
            val children: MutableList<FakeNode> = mutableListOf(),
        ) : FakeNode
    }

    private class FakeDom {
        val root = FakeNode.ElementNode(HtmlTag.Main)
        val index = LinkedHashMap<String, FakeNode.ElementNode>()

        fun apply(operations: List<SemanticDomOperation>) {
            for (op in operations) {
                when (op) {
                    is SemanticDomOperation.InsertChild -> {
                        val parent = resolve(op.parentId)
                        val inserted = when (val child = op.child) {
                            is HtmlSemanticDomChild.Text -> FakeNode.TextNode(child.value)
                            is HtmlSemanticDomChild.Element -> {
                                val el = FakeNode.ElementNode(child.node.spec!!.tag)
                                for ((name, value) in HtmlSemanticAttributes.of(child.node)) {
                                    el.attributes[name] = value
                                }
                                if (child.node.id.isNotEmpty()) {
                                    index[child.node.id] = el
                                }
                                el
                            }
                        }
                        parent.children.add(op.index, inserted)
                    }

                    is SemanticDomOperation.RemoveChild -> {
                        val parent = resolve(op.parentId)
                        val removed = parent.children.removeAt(op.index)
                        unregister(removed)
                    }

                    is SemanticDomOperation.UpdateText -> {
                        val parent = resolve(op.parentId)
                        val target = parent.children[op.index] as FakeNode.TextNode
                        target.value = op.value
                    }

                    is SemanticDomOperation.SetAttribute -> {
                        resolve(op.elementId).attributes[op.name] = op.value
                    }

                    is SemanticDomOperation.RemoveAttribute -> {
                        resolve(op.elementId).attributes.remove(op.name)
                    }

                    is SemanticDomOperation.ReplaceTag -> {
                        val oldEl = resolve(op.elementId)
                        val newEl = FakeNode.ElementNode(
                            tag = op.tag,
                            attributes = LinkedHashMap(oldEl.attributes),
                            children = ArrayList(oldEl.children),
                        )
                        replaceInTree(root, oldEl, newEl)
                        index[op.elementId] = newEl
                    }

                    is SemanticDomOperation.MoveChild -> {
                        val parent = resolve(op.parentId)
                        val moved = parent.children.removeAt(op.fromIndex)
                        parent.children.add(op.toIndex, moved)
                    }
                }
            }
        }

        fun toSemanticTree(): HtmlSemanticNode {
            val result = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID)
            for (child in root.children) {
                result.children.add(toNode(child))
            }
            return result
        }

        private fun toNode(node: FakeNode): HtmlSemanticNode = when (node) {
            is FakeNode.TextNode -> HtmlSemanticNode(spec = null, text = node.value)
            is FakeNode.ElementNode -> {
                val id = node.attributes["data-cmp-id"].orEmpty()
                val extra = LinkedHashMap<String, String>()
                for ((k, v) in node.attributes) {
                    if (k != "data-cmp-id") extra[k] = v
                }
                val converted = HtmlSemanticNode(
                    spec = HtmlSemanticSpec(tag = node.tag, attributes = extra),
                    id = id,
                )
                for (child in node.children) {
                    converted.children.add(toNode(child))
                }
                converted
            }
        }

        private fun resolve(id: String): FakeNode.ElementNode =
            if (id == SemanticId.ROOT_ID) root else index.getValue(id)

        private fun unregister(node: FakeNode) {
            if (node is FakeNode.ElementNode) {
                val id = node.attributes["data-cmp-id"]
                if (id != null && index[id] === node) {
                    index.remove(id)
                }
                for (child in node.children) {
                    unregister(child)
                }
            }
        }

        private fun replaceInTree(
            parent: FakeNode.ElementNode,
            oldEl: FakeNode.ElementNode,
            newEl: FakeNode.ElementNode,
        ): Boolean {
            val idx = parent.children.indexOfFirst { it === oldEl }
            if (idx >= 0) {
                parent.children[idx] = newEl
                return true
            }
            for (child in parent.children) {
                if (child is FakeNode.ElementNode && replaceInTree(child, oldEl, newEl)) {
                    return true
                }
            }
            return false
        }
    }

    private fun root(vararg children: HtmlSemanticNode, assignIds: Boolean = true): HtmlSemanticNode {
        val tree = HtmlSemanticNode(spec = null, id = SemanticId.ROOT_ID)
        tree.children.addAll(children)
        if (assignIds) SemanticId.assign(tree)
        return tree
    }

    private fun elem(
        tag: HtmlTag,
        text: String? = null,
        href: String? = null,
        role: String? = null,
        ariaLabel: String? = null,
        attributes: Map<String, String> = emptyMap(),
        id: String = "",
        vararg children: HtmlSemanticNode,
    ): HtmlSemanticNode {
        val node = HtmlSemanticNode(
            spec = HtmlSemanticSpec(
                tag = tag,
                text = text,
                href = href,
                role = role,
                ariaLabel = ariaLabel,
                attributes = attributes,
            ),
            id = id,
        )
        node.children.addAll(children)
        return node
    }

    private fun assertDiffTransformsDom(previous: HtmlSemanticNode?, next: HtmlSemanticNode): List<SemanticDomOperation> {
        val dom = FakeDom()
        if (previous != null) {
            dom.apply(SemanticDomDiff.diff(null, previous))
            assertEquals(previous.signature(), dom.toSemanticTree().signature())
        }
        val ops = SemanticDomDiff.diff(previous, next)
        dom.apply(ops)
        assertEquals(next.signature(), dom.toSemanticTree().signature())
        return ops
    }

    @Test
    fun diffNullTreeEmitsPreOrderInserts() {
        val tree = root(
            elem(
                HtmlTag.Main,
                children = arrayOf(
                    elem(HtmlTag.H1, text = "Title"),
                    elem(HtmlTag.P, text = "Body"),
                ),
            ),
        )

        val ops = assertDiffTransformsDom(null, tree)
        assertEquals(5, ops.size)
        assertTrue(ops.all { it is SemanticDomOperation.InsertChild })
        val parentIds = ops.map { (it as SemanticDomOperation.InsertChild).parentId }
        assertEquals(listOf("c", "c-0", "c-0-0", "c-0", "c-0-1"), parentIds)
    }

    @Test
    fun unchangedTreeProducesEmptyDiff() {
        val tree = root(
            elem(
                HtmlTag.Main,
                children = arrayOf(
                    elem(HtmlTag.H1, text = "Same"),
                    elem(HtmlTag.A, text = "Home", href = "/"),
                ),
            ),
        )

        val ops = assertDiffTransformsDom(tree, tree.snapshot())
        assertEquals(emptyList(), ops)
    }

    @Test
    fun textChangeEmitsSingleUpdateText() {
        val previous = root(elem(HtmlTag.H1, text = "Before"))
        val next = root(elem(HtmlTag.H1, text = "After"))

        val ops = assertDiffTransformsDom(previous, next)
        assertEquals(
            listOf(SemanticDomOperation.UpdateText("c-0", 0, "After")),
            ops,
        )
    }

    @Test
    fun attributeAddChangeAndRemove() {
        val previous = root(
            elem(
                HtmlTag.A,
                text = "Link",
                href = "/old",
                ariaLabel = "Old label",
                attributes = mapOf("data-stale" to "gone"),
            ),
        )
        val next = root(
            elem(
                HtmlTag.A,
                text = "Link",
                href = "/new",
                role = "button",
                attributes = mapOf("data-fresh" to "here"),
            ),
        )

        val ops = assertDiffTransformsDom(previous, next)
        assertEquals(
            listOf(
                SemanticDomOperation.RemoveAttribute("c-0", "aria-label"),
                SemanticDomOperation.RemoveAttribute("c-0", "data-stale"),
                SemanticDomOperation.SetAttribute("c-0", "role", "button"),
                SemanticDomOperation.SetAttribute("c-0", "href", "/new"),
                SemanticDomOperation.SetAttribute("c-0", "data-fresh", "here"),
            ),
            ops,
        )
    }

    @Test
    fun tagReplacementKeepsChildrenAndEmitsReplaceTag() {
        val previous = root(
            elem(HtmlTag.H1, text = "Heading"),
        )
        val next = root(
            elem(HtmlTag.H2, text = "Heading"),
        )

        val ops = assertDiffTransformsDom(previous, next)
        assertEquals(
            listOf(SemanticDomOperation.ReplaceTag("c-0", HtmlTag.H2)),
            ops,
        )
    }

    @Test
    fun childInsertionInTheMiddleWithStableIds() {
        val previous = root(
            elem(HtmlTag.Li, text = "First", id = "item-a"),
            elem(HtmlTag.Li, text = "Third", id = "item-c"),
            assignIds = false,
        )
        val next = root(
            elem(HtmlTag.Li, text = "First", id = "item-a"),
            elem(HtmlTag.Li, text = "Second", id = "item-b"),
            elem(HtmlTag.Li, text = "Third", id = "item-c"),
            assignIds = false,
        )

        val ops = assertDiffTransformsDom(previous, next)
        assertEquals(2, ops.size)
        val insertLi = ops[0] as SemanticDomOperation.InsertChild
        assertEquals("c", insertLi.parentId)
        assertEquals(1, insertLi.index)
        assertEquals("item-b", (insertLi.child as HtmlSemanticDomChild.Element).node.id)
        assertEquals(
            SemanticDomOperation.InsertChild("item-b", 0, HtmlSemanticDomChild.Text("Second")),
            ops[1],
        )
    }

    @Test
    fun childRemovalEmitsFromHighestIndexToLowest() {
        val previous = root(
            elem(HtmlTag.Li, text = "Keep", id = "item-a"),
            elem(HtmlTag.Li, text = "Drop 1", id = "item-b"),
            elem(HtmlTag.Li, text = "Drop 2", id = "item-c"),
            assignIds = false,
        )
        val next = root(
            elem(HtmlTag.Li, text = "Keep", id = "item-a"),
            assignIds = false,
        )

        val ops = assertDiffTransformsDom(previous, next)
        assertEquals(
            listOf(
                SemanticDomOperation.RemoveChild("c", 2),
                SemanticDomOperation.RemoveChild("c", 1),
            ),
            ops,
        )
    }

    @Test
    fun handAssignedIdsReorderedEmitsMoveChildLast() {
        val previous = root(
            elem(HtmlTag.Li, text = "A", id = "item-a"),
            elem(HtmlTag.Li, text = "B", id = "item-b"),
            elem(HtmlTag.Li, text = "C", id = "item-c"),
            assignIds = false,
        )
        val next = root(
            elem(HtmlTag.Li, text = "C updated", id = "item-c"),
            elem(HtmlTag.Li, text = "A", id = "item-a"),
            elem(HtmlTag.Li, text = "B", id = "item-b"),
            assignIds = false,
        )

        val ops = assertDiffTransformsDom(previous, next)
        assertEquals(
            listOf(
                SemanticDomOperation.UpdateText("item-c", 0, "C updated"),
                SemanticDomOperation.MoveChild("c", fromIndex = 2, toIndex = 0),
            ),
            ops,
        )
    }

    @Test
    fun nestedChangesAcrossMultipleLevels() {
        val previous = root(
            elem(
                HtmlTag.Main,
                children = arrayOf(
                    elem(
                        HtmlTag.Section,
                        ariaLabel = "Old",
                        children = arrayOf(
                            elem(HtmlTag.H2, text = "Header"),
                            elem(HtmlTag.P, text = "Paragraph 1"),
                        ),
                    ),
                    elem(HtmlTag.Footer, text = "Foot"),
                ),
            ),
        )
        val next = root(
            elem(
                HtmlTag.Main,
                children = arrayOf(
                    elem(
                        HtmlTag.Section,
                        ariaLabel = "New",
                        children = arrayOf(
                            elem(HtmlTag.H3, text = "Header updated"),
                            elem(HtmlTag.P, text = "Paragraph 1"),
                            elem(HtmlTag.P, text = "Paragraph 2"),
                        ),
                    ),
                ),
            ),
        )

        val ops = assertDiffTransformsDom(previous, next)
        assertTrue(ops.any { it is SemanticDomOperation.RemoveChild && it.parentId == "c-0" && it.index == 1 })
        assertTrue(ops.any { it == SemanticDomOperation.SetAttribute("c-0-0", "aria-label", "New") })
        assertTrue(ops.any { it == SemanticDomOperation.ReplaceTag("c-0-0-0", HtmlTag.H3) })
        assertTrue(ops.any { it == SemanticDomOperation.UpdateText("c-0-0-0", 0, "Header updated") })
        assertTrue(ops.any { it is SemanticDomOperation.InsertChild && it.parentId == "c-0-0" && it.index == 2 })
    }

    @Test
    fun diffIsDeterministicAcrossRepeatedCalls() {
        val previous = root(
            elem(HtmlTag.Nav, children = arrayOf(elem(HtmlTag.A, text = "Home", href = "/"))),
            elem(HtmlTag.Main, children = arrayOf(elem(HtmlTag.P, text = "Old"))),
        )
        val next = root(
            elem(HtmlTag.Nav, children = arrayOf(elem(HtmlTag.A, text = "Docs", href = "/docs"))),
            elem(
                HtmlTag.Main,
                children = arrayOf(
                    elem(HtmlTag.H1, text = "Title"),
                    elem(HtmlTag.P, text = "New"),
                ),
            ),
        )

        val first = SemanticDomDiff.diff(previous, next)
        val second = SemanticDomDiff.diff(previous, next)
        assertEquals(first, second)
        assertDiffTransformsDom(previous, next)
    }
}
