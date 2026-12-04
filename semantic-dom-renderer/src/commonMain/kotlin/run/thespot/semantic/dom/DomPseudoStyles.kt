package run.thespot.semantic.dom

/**
 * Deterministic CSS-in-Kotlin rule collector for `:hover` and `:focus` declarations authored via
 * [DomModifier.hover] and [DomModifier.focus].
 *
 * Shared by JVM SSR ([DomHtmlSerializer]) and WasmJS live hydration (`DomWebRenderer`) so both
 * platforms assign byte-identical hashed class names (`dh-<hex>`, `df-<hex>`) and emit matching
 * CSS rules without requiring developers to author raw CSS strings.
 */
object DomPseudoStyles {
    /**
     * Returns the deterministic class name for [hoverStyles], or `null` when no safe declarations
     * are present.
     */
    fun hoverClassName(hoverStyles: Map<String, String>): String? {
        val body = CssSanitizer.serializeInlineStyle(hoverStyles)
        if (body.isEmpty()) return null
        return "dh-${fnv1a32Hex(body)}"
    }

    /**
     * Returns the deterministic class name for [focusStyles], or `null` when no safe declarations
     * are present.
     */
    fun focusClassName(focusStyles: Map<String, String>): String? {
        val body = CssSanitizer.serializeInlineStyle(focusStyles)
        if (body.isEmpty()) return null
        return "df-${fnv1a32Hex(body)}"
    }

    /**
     * Returns the ordered list of auto-generated pseudo-state class names for [modifier].
     */
    fun classNamesFor(modifier: DomModifier): List<String> {
        if (modifier.hoverStyles.isEmpty() && modifier.focusStyles.isEmpty()) return emptyList()
        val classes = ArrayList<String>(2)
        hoverClassName(modifier.hoverStyles)?.let(classes::add)
        focusClassName(modifier.focusStyles)?.let(classes::add)
        return classes
    }

    /**
     * Walks [root] and collects all unique `:hover` and `:focus` CSS rules in deterministic
     * lexicographical order.
     */
    fun collectRules(root: DomRootNode): List<String> {
        val rulesByKey = LinkedHashMap<String, String>()
        visit(root, rulesByKey)
        if (rulesByKey.isEmpty()) return emptyList()
        return rulesByKey.keys.sorted().map { rulesByKey.getValue(it) }
    }

    private fun visit(node: DomNode, out: MutableMap<String, String>) {
        val modifier = when (node) {
            is DomElementNode -> node.modifier
            is DomCanvasIslandNode -> node.modifier
            is DomRootNode, is DomTextNode -> null
        }
        if (modifier != null) {
            if (modifier.hoverStyles.isNotEmpty()) {
                val body = CssSanitizer.serializeInlineStyle(modifier.hoverStyles)
                if (body.isNotEmpty()) {
                    val cls = "dh-${fnv1a32Hex(body)}"
                    if (cls !in out) out[cls] = ".$cls:hover { $body; }"
                }
            }
            if (modifier.focusStyles.isNotEmpty()) {
                val body = CssSanitizer.serializeInlineStyle(modifier.focusStyles)
                if (body.isNotEmpty()) {
                    val cls = "df-${fnv1a32Hex(body)}"
                    if (cls !in out) out[cls] = ".$cls:focus { $body; }"
                }
            }
        }
        for (child in node.children) {
            visit(child, out)
        }
    }

    private fun fnv1a32Hex(input: String): String {
        var hash = 0x811c9dc5u
        for (ch in input) {
            hash = hash xor ch.code.toUInt()
            hash *= 0x01000193u
        }
        return hash.toString(16).padStart(8, '0')
    }
}
