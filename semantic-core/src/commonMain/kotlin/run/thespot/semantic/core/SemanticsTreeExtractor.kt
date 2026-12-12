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
 *
 * Supports two [SemanticExtractionPolicy] modes:
 * - [SemanticExtractionPolicy.ExplicitOnly] (default): emits HTML elements only for nodes tagged
 *   with `Modifier.htmlSemantic` / `htmlSemanticAuto` / `htmlSemanticInput`.
 * - [SemanticExtractionPolicy.FoundationInferred]: automatically infers semantic HTML5 + ARIA
 *   elements from standard Compose Foundation / UI semantics emitted by any design system
 *   (Material 3, Montage KMP, Foundation, or custom kits), while explicit `Modifier.htmlSemantic`
 *   tags always take precedence.
 */
object SemanticsTreeExtractor {
    /**
     * Extracts an [HtmlSemanticNode] tree from [owner]'s unmerged semantics tree using [policy].
     */
    fun extract(
        owner: SemanticsOwner,
        policy: SemanticExtractionPolicy = SemanticExtractionPolicy.ExplicitOnly,
    ): HtmlSemanticNode = extract(owner.unmergedRootSemanticsNode, policy)

    /**
     * Extracts an [HtmlSemanticNode] tree from [owner], assigns deterministic structural ids with
     * [SemanticId.assign], and indexes every tagged element's `data-cmp-id` to its originating
     * [SemanticsNode].
     */
    fun extractWithIndex(
        owner: SemanticsOwner,
        policy: SemanticExtractionPolicy = SemanticExtractionPolicy.ExplicitOnly,
    ): ExtractedSemantics = extractWithIndex(owner.unmergedRootSemanticsNode, policy)

    /**
     * Extracts an [HtmlSemanticNode] tree from the children of [root], assigns deterministic
     * structural ids, and maps each tagged element id to its originating [SemanticsNode].
     */
    fun extractWithIndex(
        root: SemanticsNode,
        policy: SemanticExtractionPolicy = SemanticExtractionPolicy.ExplicitOnly,
    ): ExtractedSemantics {
        val result = HtmlSemanticNode(spec = null)
        val extractedPairs = mutableListOf<Pair<HtmlSemanticNode, SemanticsNode>>()
        for (child in root.children) {
            collectInto(
                node = child,
                target = result.children,
                extractedPairs = extractedPairs,
                policy = policy,
                insideInlineContainer = false,
                fieldA11y = null,
            )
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
    fun extract(
        root: SemanticsNode,
        policy: SemanticExtractionPolicy = SemanticExtractionPolicy.ExplicitOnly,
    ): HtmlSemanticNode {
        val result = HtmlSemanticNode(spec = null)
        for (child in root.children) {
            collectInto(
                node = child,
                target = result.children,
                extractedPairs = null,
                policy = policy,
                insideInlineContainer = false,
                fieldA11y = null,
            )
        }
        return result
    }

    private fun collectInto(
        node: SemanticsNode,
        target: MutableList<HtmlSemanticNode>,
        extractedPairs: MutableList<Pair<HtmlSemanticNode, SemanticsNode>>?,
        policy: SemanticExtractionPolicy,
        insideInlineContainer: Boolean,
        fieldA11y: HtmlFieldA11y?,
    ) {
        val inheritedFieldA11y = node.config.getOrElseNullable(HtmlFieldA11yPropertyKey) { null }
            ?: fieldA11y
        val explicitSpec = node.config.getOrElseNullable(HtmlSemanticPropertyKey) { null }

        if (explicitSpec != null) {
            val enriched = if (policy == SemanticExtractionPolicy.FoundationInferred) {
                FoundationSemanticsMapper.enrichExplicit(explicitSpec, node.config)
            } else {
                explicitSpec
            }
            val text = extractVisibleText(node.config)
            val resolvedSpec = if (enriched.text == null && text != null) {
                enriched.copy(text = text)
            } else {
                enriched
            }
            val extracted = HtmlSemanticNode(
                spec = resolvedSpec,
                bounds = extractBounds(node),
            )
            extractedPairs?.add(extracted to node)
            val childInsideInline = insideInlineContainer ||
                FoundationSemanticsMapper.isInlineTextContainer(resolvedSpec.tag)
            for (child in node.children) {
                collectInto(child, extracted.children, extractedPairs, policy, childInsideInline, inheritedFieldA11y)
            }
            if (policy == SemanticExtractionPolicy.FoundationInferred && extracted.spec?.style?.fontSizePx == null &&
                FoundationSemanticsMapper.isInlineTextContainer(resolvedSpec.tag)
            ) {
                val childTypography = findFirstTypographyHint(node)
                if (childTypography != null) {
                    extracted.spec = resolvedSpec.copy(
                        style = FoundationSemanticsMapper.mergeStyleHint(resolvedSpec.style, childTypography),
                    )
                }
            }
            target.add(extracted)
            return
        }

        if (policy == SemanticExtractionPolicy.FoundationInferred) {
            if (FoundationSemanticsMapper.isHidden(node.config)) {
                return
            }
            val inferredRaw = FoundationSemanticsMapper.inferSpec(node, insideInlineContainer)
            val inferred = if (inferredRaw != null && inheritedFieldA11y != null) {
                FoundationSemanticsMapper.applyFieldAccessibility(inferredRaw, inheritedFieldA11y)
            } else {
                inferredRaw
            }
            if (inferred != null) {
                val extracted = HtmlSemanticNode(
                    spec = inferred,
                    bounds = extractBounds(node),
                )
                if (!inferred.tag.isVoid) {
                    val childInsideInline = insideInlineContainer ||
                        FoundationSemanticsMapper.isInlineTextContainer(inferred.tag)
                    for (child in node.children) {
                        collectInto(
                            child,
                            extracted.children,
                            extractedPairs,
                            policy,
                            childInsideInline,
                            inheritedFieldA11y,
                        )
                    }
                    // Absorb first child text typography onto inline buttons/headings/links when the
                    // interactive wrapper itself did not carry GetTextLayoutResult.
                    if (extracted.spec?.style == null) {
                        val childTypography = findFirstTypographyHint(node)
                        if (childTypography != null) {
                            extracted.spec = inferred.copy(style = childTypography)
                        }
                    }
                } else if (inferred.tag == HtmlTag.Input) {
                    // Extract placeholder text & typography from BasicTextField decoration children
                    // (e.g. Montage WantedTextField / WantedSearchField, Material OutlinedTextField).
                    val currentSpec = extracted.spec ?: inferred
                    val editableValue = currentSpec.attributes["value"].orEmpty()
                    val placeholder = if (currentSpec.attributes["placeholder"] == null && editableValue.isEmpty()) {
                        findFirstDescendantText(node)
                    } else {
                        null
                    }
                    val inputTypography = findFirstTypographyHint(node)
                    if (placeholder != null || inputTypography != null) {
                        val nextAttrs = if (placeholder != null) {
                            LinkedHashMap(currentSpec.attributes).apply { put("placeholder", placeholder) }
                        } else {
                            currentSpec.attributes
                        }
                        extracted.spec = currentSpec.copy(
                            attributes = nextAttrs,
                            style = FoundationSemanticsMapper.mergeStyleHint(currentSpec.style, inputTypography),
                        )
                    }
                }

                // Collapse Compose touch-overlay siblings (`Text` followed by an overlapping empty
                // clickable overlay, such as Montage's `WantedTouchArea` inside tabs & text buttons)
                // into a single accessible `<button>Label</button>` instead of `<p>Label</p><button></button>`.
                if (isEmptyUnnamedButton(extracted)) {
                    val prev = target.lastOrNull()
                    if (prev != null &&
                        prev.spec?.tag == HtmlTag.P &&
                        !prev.spec?.text.isNullOrBlank() &&
                        prev.children.isEmpty() &&
                        boundsOverlapOrNear(prev.bounds, extracted.bounds)
                    ) {
                        val absorbedSpec = (extracted.spec ?: inferred).copy(
                            text = prev.spec?.text,
                            style = FoundationSemanticsMapper.mergeStyleHint(
                                extracted.spec?.style,
                                prev.spec?.style,
                            ),
                        )
                        val merged = HtmlSemanticNode(
                            spec = absorbedSpec,
                            bounds = extracted.bounds ?: prev.bounds,
                        )
                        target[target.lastIndex] = merged
                        // Remove previous `<p>` entry from extractedPairs if present and register merged button.
                        if (extractedPairs != null) {
                            val prevIdx = extractedPairs.indexOfLast { it.first === prev }
                            if (prevIdx >= 0) extractedPairs.removeAt(prevIdx)
                            extractedPairs.add(merged to node)
                        }
                        return
                    }
                    // Omit purely decorative empty nameless `<button>` with no role, text, or children.
                    if (extracted.spec?.role == null && extracted.spec?.key == null) {
                        return
                    }
                }

                extractedPairs?.add(extracted to node)
                target.add(extracted)
                return
            }
        }

        val text = extractVisibleText(node.config)
        if (text != null) {
            target.add(HtmlSemanticNode(spec = null, text = text, bounds = extractBounds(node)))
            return
        }

        for (child in node.children) {
            collectInto(child, target, extractedPairs, policy, insideInlineContainer, inheritedFieldA11y)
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

    private fun isEmptyUnnamedButton(node: HtmlSemanticNode): Boolean {
        val spec = node.spec ?: return false
        return spec.tag == HtmlTag.Button &&
            spec.text.isNullOrBlank() &&
            spec.ariaLabel.isNullOrBlank() &&
            node.children.isEmpty()
    }

    private fun boundsOverlapOrNear(a: SemanticBounds?, b: SemanticBounds?): Boolean {
        if (a == null || b == null) return true
        val margin = 24f
        val aRight = a.left + a.width
        val aBottom = a.top + a.height
        val bRight = b.left + b.width
        val bBottom = b.top + b.height
        return a.left <= bRight + margin &&
            aRight + margin >= b.left &&
            a.top <= bBottom + margin &&
            aBottom + margin >= b.top
    }

    private fun findFirstTypographyHint(node: SemanticsNode): SemanticStyleHint? {
        FoundationSemanticsMapper.extractTypographyHint(node.config)?.let { return it }
        for (child in node.children) {
            findFirstTypographyHint(child)?.let { return it }
        }
        return null
    }

    private fun findFirstDescendantText(node: SemanticsNode): String? {
        for (child in node.children) {
            val text = child.config.getOrElseNullable(SemanticsProperties.Text) { null }
                ?.joinToString(separator = " ") { it.text }
                ?.takeIf { it.isNotBlank() }
            if (text != null) return text
            findFirstDescendantText(child)?.let { return it }
        }
        return null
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
