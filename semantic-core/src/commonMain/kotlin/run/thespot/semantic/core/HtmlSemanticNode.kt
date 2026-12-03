package run.thespot.semantic.core

import androidx.compose.runtime.Stable

/**
 * A node in the collected semantic composition tree.
 *
 * Nodes with a `null` [spec] act as untagged structural containers (such as [Group] or the
 * synthetic composition root) that group children without emitting an HTML wrapper element.
 *
 * @param spec Initial semantic specification, or `null` for an untagged container node.
 */
@Stable
class HtmlSemanticNode(spec: HtmlSemanticSpec? = null) {
    /** Semantic specification for this node, or `null` when untagged. */
    var spec: HtmlSemanticSpec? = spec
        internal set

    /** Ordered child nodes attached to this node by [SemanticApplier]. */
    val children: MutableList<HtmlSemanticNode> = mutableListOf()

    /**
     * Deterministic structural path identifier assigned by [SemanticId.assign] (for example,
     * `c`, `c-0`, `c-0-2`). Empty until [SemanticId.assign] has run.
     */
    var id: String = ""
        internal set

    /**
     * Returns a detached deep copy of this subtree, preserving [spec], [id], and child order.
     *
     * Used by headless composition hosts to snapshot the tree before disposing the composition so
     * that subsequent applier callbacks (such as `onClear`) cannot mutate the returned result.
     */
    fun snapshot(): HtmlSemanticNode {
        val copy = HtmlSemanticNode(spec)
        copy.id = id
        for (child in children) {
            copy.children.add(child.snapshot())
        }
        return copy
    }
}

/**
 * Traverses this node and all of its descendants in pre-order, including untagged container nodes.
 */
fun HtmlSemanticNode.walk(): Sequence<HtmlSemanticNode> = sequence {
    val stack = ArrayDeque<HtmlSemanticNode>()
    stack.addLast(this@walk)
    while (stack.isNotEmpty()) {
        val current = stack.removeLast()
        yield(current)
        for (index in current.children.lastIndex downTo 0) {
            stack.addLast(current.children[index])
        }
    }
}
