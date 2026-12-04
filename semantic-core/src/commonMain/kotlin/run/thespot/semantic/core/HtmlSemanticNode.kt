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
    id: String = "",
    bounds: SemanticBounds? = null,
) {
    /** Semantic specification for this node, or `null` when untagged. */
    var spec: HtmlSemanticSpec? = spec
        internal set

    /** Ordered child nodes attached to this node during extraction. */
    val children: MutableList<HtmlSemanticNode> = mutableListOf()

    /**
     * Deterministic structural path identifier assigned by [SemanticId.assign] (for example,
     * `c`, `c-0`, `c-0-2`, or `c-k_hero` for keyed nodes). Empty until [SemanticId.assign] has run.
     */
    var id: String = id
        internal set

    /**
     * Optional layout bounding box in CSS pixels relative to the root scene/viewport.
     *
     * Kept outside [signature] so pure geometry/scroll changes update overlay CSS transforms without
     * forcing a structural DOM diff.
     */
    var bounds: SemanticBounds? = bounds
        internal set

    /**
     * Returns a detached deep copy of this subtree, preserving [spec], [text], [id], [bounds], and
     * child order.
     *
     * Used by headless composition hosts to snapshot the tree before closing the scene so that
     * callers hold a standalone result.
     */
    fun snapshot(): HtmlSemanticNode {
        val copy = HtmlSemanticNode(spec = spec, text = text, bounds = bounds)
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

/**
 * A deterministic, single-line textual signature of this subtree: tag, sorted attributes and
 * normalized text of every node, in document order. Two trees with the same signature render the
 * same DOM.
 */
fun HtmlSemanticNode.signature(): String = buildString {
    appendNodeSignature(this@signature)
}

private fun StringBuilder.appendNodeSignature(node: HtmlSemanticNode) {
    val spec = node.spec
    if (spec == null) {
        val bareText = node.text
        if (bareText != null) {
            append('"')
            appendEscapedSignatureValue(normalizeSignatureText(bareText))
            append('"')
            return
        }
        append("root(")
        appendChildrenSignature(HtmlSemanticDomModel.childrenOf(node))
        append(')')
        return
    }

    append(spec.tag.htmlName)
    append('[')
    val sortedAttributes = HtmlSemanticAttributes.of(node).sortedBy { it.first }
    sortedAttributes.forEachIndexed { index, (name, value) ->
        if (index > 0) append(',')
        append(name)
        append("=\"")
        appendEscapedSignatureValue(value)
        append('"')
    }
    append("](")
    appendChildrenSignature(HtmlSemanticDomModel.childrenOf(node))
    append(')')
}

private fun StringBuilder.appendChildrenSignature(children: List<HtmlSemanticDomChild>) {
    var wroteChild = false
    var pendingText = StringBuilder()

    fun flushPendingText() {
        if (pendingText.isNotEmpty()) {
            if (wroteChild) append(',')
            append('"')
            appendEscapedSignatureValue(pendingText.toString())
            append('"')
            wroteChild = true
            pendingText = StringBuilder()
        }
    }

    for (child in children) {
        when (child) {
            is HtmlSemanticDomChild.Text -> {
                val normalized = normalizeSignatureText(child.value)
                if (normalized.isNotEmpty()) {
                    if (pendingText.isNotEmpty()) pendingText.append(' ')
                    pendingText.append(normalized)
                }
            }

            is HtmlSemanticDomChild.Element -> {
                flushPendingText()
                if (wroteChild) append(',')
                appendNodeSignature(child.node)
                wroteChild = true
            }
        }
    }
    flushPendingText()
}

private fun normalizeSignatureText(raw: String): String = buildString(raw.length) {
    var inWhitespace = false
    for (ch in raw.trim()) {
        if (ch.isWhitespace()) {
            if (!inWhitespace) {
                append(' ')
                inWhitespace = true
            }
        } else {
            append(ch)
            inWhitespace = false
        }
    }
}

private fun StringBuilder.appendEscapedSignatureValue(value: String) {
    for (ch in value) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> append(ch)
        }
    }
}
