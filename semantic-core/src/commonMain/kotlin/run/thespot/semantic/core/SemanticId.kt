package run.thespot.semantic.core

/**
 * Assigns deterministic structural identifiers to an [HtmlSemanticNode] tree.
 *
 * Each identifier is a pure structural path starting at [ROOT_ID] (`"c"`), with each child
 * receiving `"${parent.id}-$index"` (for example, `c-0`, `c-0-2`). Because the identifier depends
 * solely on composition shape, the build-time SSG and the Wasm runtime generate identical
 * `data-cmp-id` values for matching compositions, enabling hydration matching.
 *
 * Identifiers are recomputed after every composition pass; reordering a list therefore produces
 * new identifiers (stable application-level keys are introduced in a later milestone).
 */
object SemanticId {
    /** Identifier assigned to the root [HtmlSemanticNode]. */
    const val ROOT_ID: String = "c"

    /**
     * Walks [root] in child order and assigns deterministic identifiers to every node in the tree,
     * starting from [ROOT_ID].
     *
     * When a node carries a non-blank [HtmlSemanticSpec.key], its identifier uses a sanitized
     * keyed segment (`"${parent.id}-k_$sanitizedKey"`), allowing reordered or dynamically inserted
     * siblings to preserve DOM element identity and focus. Unkeyed nodes retain positional path
     * identifiers (`"${parent.id}-$index"`).
     */
    fun assign(root: HtmlSemanticNode) {
        root.id = ROOT_ID
        assignChildren(root)
    }

    /**
     * Sanitizes a user- or compiler-supplied semantic key to safe ASCII identifier characters
     * (`[A-Za-z0-9_-]`). Returns `null` if no valid characters remain.
     */
    fun sanitizeKey(rawKey: String?): String? {
        if (rawKey.isNullOrBlank()) return null
        val sanitized = buildString(rawKey.length) {
            for (ch in rawKey.trim()) {
                when {
                    ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-' -> append(ch)
                    else -> append('_')
                }
            }
        }.trim('_')
        return sanitized.takeIf { it.isNotEmpty() }
    }

    private fun assignChildren(parent: HtmlSemanticNode) {
        val usedKeyCounts = HashMap<String, Int>()
        parent.children.forEachIndexed { index, child ->
            val sanitizedKey = sanitizeKey(child.spec?.key)
            child.id = if (sanitizedKey != null) {
                val count = usedKeyCounts[sanitizedKey] ?: 0
                usedKeyCounts[sanitizedKey] = count + 1
                if (count == 0) {
                    "${parent.id}-k_$sanitizedKey"
                } else {
                    "${parent.id}-k_${sanitizedKey}_$count"
                }
            } else {
                "${parent.id}-$index"
            }
            assignChildren(child)
        }
    }
}
