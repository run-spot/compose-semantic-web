package run.thespot.semantic.core

import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties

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
     * Extracts an [HtmlSemanticNode] tree from the children of [root].
     *
     * The returned root is always a transparent [HtmlSemanticNode] (`spec = null`, `text = null`)
     * holding the extracted children; [root]'s own configuration is never included in the output.
     */
    fun extract(root: SemanticsNode): HtmlSemanticNode {
        val result = HtmlSemanticNode(spec = null)
        for (child in root.children) {
            collectInto(child, result.children)
        }
        return result
    }

    private fun collectInto(node: SemanticsNode, target: MutableList<HtmlSemanticNode>) {
        val spec = node.config.getOrElseNullable(HtmlSemanticPropertyKey) { null }
        val text = extractVisibleText(node.config)

        when {
            spec != null -> {
                val resolvedSpec = if (spec.text == null && text != null) {
                    spec.copy(text = text)
                } else {
                    spec
                }
                val extracted = HtmlSemanticNode(spec = resolvedSpec)
                for (child in node.children) {
                    collectInto(child, extracted.children)
                }
                target.add(extracted)
            }

            text != null -> {
                target.add(HtmlSemanticNode(spec = null, text = text))
            }

            else -> {
                for (child in node.children) {
                    collectInto(child, target)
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
}
