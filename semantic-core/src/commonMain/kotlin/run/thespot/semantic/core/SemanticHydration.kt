package run.thespot.semantic.core

/**
 * Lightweight description of an existing DOM element observed inside `#semantic-root` before
 * hydration or patching.
 *
 * @property tag Lowercase or raw HTML tag name of the existing DOM element.
 * @property text Optional trimmed text content observed on the element.
 */
data class SemanticElementDescriptor(
    val tag: String,
    val text: String?,
)

/**
 * Classification of every element identifier involved in hydrating or patching a semantic tree
 * against an existing DOM.
 *
 * All lists are deterministic: [reused], [replaced], and [created] follow the document order of
 * the target tree, and [removed] is sorted by identifier.
 *
 * @property reused Identifiers whose existing element already has the same HTML tag.
 * @property replaced Identifiers whose existing element has a different HTML tag.
 * @property created Identifiers absent from the existing DOM.
 * @property removed Existing identifiers no longer present in the target tree.
 */
data class HydrationPlan(
    val reused: List<String>,
    val replaced: List<String>,
    val created: List<String>,
    val removed: List<String>,
)

/**
 * Computes a deterministic [HydrationPlan] matching a target [HtmlSemanticNode] tree against the
 * elements already present in the document.
 */
object SemanticHydration {
    /**
     * Matches every tagged element in [tree] against [existing] by `data-cmp-id` using
     * case-insensitive tag comparison.
     */
    fun plan(
        tree: HtmlSemanticNode,
        existing: Map<String, SemanticElementDescriptor>,
    ): HydrationPlan {
        val reused = mutableListOf<String>()
        val replaced = mutableListOf<String>()
        val created = mutableListOf<String>()
        val seenIds = HashSet<String>()

        for (node in tree.walk()) {
            val spec = node.spec ?: continue
            val id = node.id
            if (id.isEmpty()) continue
            seenIds.add(id)

            val existingDescriptor = existing[id]
            when {
                existingDescriptor == null -> created.add(id)
                existingDescriptor.tag.equals(spec.tag.htmlName, ignoreCase = true) -> reused.add(id)
                else -> replaced.add(id)
            }
        }

        val removed = existing.keys
            .filter { it !in seenIds }
            .sorted()

        return HydrationPlan(
            reused = reused,
            replaced = replaced,
            created = created,
            removed = removed,
        )
    }
}
