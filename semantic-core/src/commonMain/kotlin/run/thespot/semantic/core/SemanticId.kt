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
     * Walks [root] in child order and assigns structural path identifiers to every node in the
     * tree, starting from [ROOT_ID].
     */
    fun assign(root: HtmlSemanticNode) {
        root.id = ROOT_ID
        assignChildren(root)
    }

    private fun assignChildren(parent: HtmlSemanticNode) {
        parent.children.forEachIndexed { index, child ->
            child.id = "${parent.id}-$index"
            assignChildren(child)
        }
    }
}
