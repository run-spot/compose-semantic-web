package run.thespot.semantic.core

import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties

/**
 * Result of extracting a Compose semantics tree with deterministic identifiers and an index back to
 * the originating [SemanticsNode] for each tagged element.
 *
 * Bare-text nodes and the synthetic transparent root have no entry in [nodesById].
 *
 * @property tree Extracted [HtmlSemanticNode] tree with `data-cmp-id` values already assigned.
 * @property nodesById Map from each tagged element's `data-cmp-id` to its source [SemanticsNode].
 */
class ExtractedSemantics(
    val tree: HtmlSemanticNode,
    val nodesById: Map<String, SemanticsNode>,
)

/**
 * Pure extractor that converts a Compose UI semantics tree into an [HtmlSemanticNode] tree.
 *
 * Extraction starts from [SemanticsOwner.unmergedRootSemanticsNode] so that text nodes inside a
 * merging parent (such as a clickable container) remain visible. Untagged nodes with no visible
 * text are spliced transparently into their parent while preserving child order.
 */
object SemanticsTreeExtractor {
    /**
     * Extracts an [HtmlSemanticNode] tree from [owner]'s unmerged semantics tree.
     */
    fun extract(owner: SemanticsOwner): HtmlSemanticNode = extract(owner.unmergedRootSemanticsNode)

    /**
     * Extracts an [HtmlSemanticNode] tree from [owner], assigns deterministic structural ids with
     * [SemanticId.assign], and indexes every tagged element's `data-cmp-id` to its originating
     * [SemanticsNode].
     */
    fun extractWithIndex(owner: SemanticsOwner): ExtractedSemantics =
        extractWithIndex(owner.unmergedRootSemanticsNode)

    /**
     * Extracts an [HtmlSemanticNode] tree from the children of [root], assigns deterministic
     * structural ids, and maps each tagged element id to its originating [SemanticsNode].
     */
    fun extractWithIndex(root: SemanticsNode): ExtractedSemantics {
        val result = HtmlSemanticNode(spec = null)
        val extractedPairs = mutableListOf<Pair<HtmlSemanticNode, SemanticsNode>>()
        for (child in root.children) {
            collectInto(child, result.children, extractedPairs)
        }
        SemanticId.assign(result)
        val nodesById = LinkedHashMap<String, SemanticsNode>(extractedPairs.size)
        for ((htmlNode, semanticsNode) in extractedPairs) {
            nodesById[htmlNode.id] = semanticsNode
        }
        return ExtractedSemantics(tree = result, nodesById = nodesById)
    }

    /**
     * Extracts an [HtmlSemanticNode] tree from the children of [root].
     *
     * The returned root is always a transparent [HtmlSemanticNode] (`spec = null`, `text = null`)
     * holding the extracted children; [root]'s own configuration is never included in the output.
     */
    fun extract(root: SemanticsNode): HtmlSemanticNode {
        val result = HtmlSemanticNode(spec = null)
        for (child in root.children) {
            collectInto(child, result.children, extractedPairs = null)
        }
        return result
    }

    private fun collectInto(
        node: SemanticsNode,
        target: MutableList<HtmlSemanticNode>,
        extractedPairs: MutableList<Pair<HtmlSemanticNode, SemanticsNode>>?,
    ) {
        val spec = node.config.getOrElseNullable(HtmlSemanticPropertyKey) { null }
        val text = extractVisibleText(node.config)

        when {
            spec != null -> {
                val resolvedSpec = if (spec.text == null && text != null) {
                    spec.copy(text = text)
                } else {
                    spec
                }
                val extracted = HtmlSemanticNode(
                    spec = resolvedSpec,
                    bounds = extractBounds(node),
                )
                extractedPairs?.add(extracted to node)
                for (child in node.children) {
                    collectInto(child, extracted.children, extractedPairs)
                }
                target.add(extracted)
            }

            text != null -> {
                target.add(HtmlSemanticNode(spec = null, text = text, bounds = extractBounds(node)))
            }

            else -> {
                for (child in node.children) {
                    collectInto(child, target, extractedPairs)
                }
            }
        }
    }

    private fun extractVisibleText(config: SemanticsConfiguration): String? {
        val text = config.getOrElseNullable(SemanticsProperties.Text) { null }
            ?.joinToString(separator = " ") { it.text }
            ?.takeIf { it.isNotBlank() }
        if (text != null) return text

        val editableText = config.getOrElseNullable(SemanticsProperties.EditableText) { null }
            ?.text
            ?.takeIf { it.isNotBlank() }
        if (editableText != null) return editableText

        return config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }
            ?.joinToString(separator = " ")
            ?.takeIf { it.isNotBlank() }
    }

    private fun extractBounds(node: SemanticsNode): SemanticBounds? {
        val rect = runCatching { node.boundsInRoot }.getOrNull() ?: return null
        val width = rect.width
        val height = rect.height
        if (width <= 0f || height <= 0f || width.isNaN() || height.isNaN()) return null
        return SemanticBounds(
            left = rect.left,
            top = rect.top,
            width = width,
            height = height,
        )
    }
}
