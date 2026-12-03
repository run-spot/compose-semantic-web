package run.thespot.semantic.core

import androidx.compose.runtime.Stable

/**
 * A node in the extracted semantic HTML tree.
 *
 * Every node is one of three kinds:
 * - **Tagged** (`spec != null`): serializes to the HTML element described by [spec].
 * - **Bare text** (`spec == null && text != null`): serializes as plain escaped text content.
 * - **Transparent** (`spec == null && text == null`): holds child nodes without emitting a wrapper
 *   element, used only for the synthetic extraction root.
 *
 * @param spec Semantic specification for a tagged element, or `null` for bare text and root nodes.
 * @param text Visible text content for a bare text node, or `null` otherwise.
 */
@Stable
class HtmlSemanticNode(
    spec: HtmlSemanticSpec? = null,
    val text: String? = null,
) {
    /** Semantic specification for this node, or `null` when untagged. */
    var spec: HtmlSemanticSpec? = spec
        internal set

    /** Ordered child nodes attached to this node during extraction. */
    val children: MutableList<HtmlSemanticNode> = mutableListOf()

    /**
     * Deterministic structural path identifier assigned by [SemanticId.assign] (for example,
     * `c`, `c-0`, `c-0-2`). Empty until [SemanticId.assign] has run.
     */
    var id: String = ""
        internal set

    /**
     * Returns a detached deep copy of this subtree, preserving [spec], [text], [id], and child
     * order.
     *
     * Used by headless composition hosts to snapshot the tree before closing the scene so that
     * callers hold a standalone result.
     */
    fun snapshot(): HtmlSemanticNode {
        val copy = HtmlSemanticNode(spec = spec, text = text)
        copy.id = id
        for (child in children) {
            copy.children.add(child.snapshot())
        }
        return copy
    }
}

/**
 * Traverses this node and all of its descendants in pre-order, including transparent root and bare
 * text nodes.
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
