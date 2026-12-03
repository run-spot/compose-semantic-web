package run.thespot.semantic.core

/**
 * Shared attribute safety and ordering policy used by both the build-time SSG serializer and the
 * Wasm runtime DOM patcher so the two stages can never drift apart.
 *
 * The policy blocks inline event handlers (`on*`), raw-markup attributes (`srcdoc`), and malformed
 * attribute names, and routes URL-bearing attributes through [SafeUrl.sanitize].
 */
object HtmlAttributePolicy {
    /** Attribute names the renderer emits in a fixed order before any custom attribute. */
    val reservedAttributeNames: Set<String> = setOf(
        "data-cmp-id",
        "role",
        "aria-label",
        "href",
        "src",
        "alt",
        "type",
        "placeholder",
        "value",
    )

    /** Attribute names whose value is a URL and must pass [SafeUrl]. */
    val urlAttributeNames: Set<String> = setOf(
        "href",
        "src",
        "action",
        "background",
        "cite",
        "data",
        "formaction",
        "longdesc",
        "manifest",
        "ping",
        "poster",
        "srcset",
        "usemap",
    )

    /**
     * True when [name] may be emitted: a plain attribute name starting with an ASCII letter and
     * containing only letters, digits, `-`, `_`, `:`, or `.`, never `on*`, and never `srcdoc`.
     */
    fun isSafeName(name: String): Boolean {
        if (name.isEmpty()) return false
        val lower = name.lowercase()
        if (lower.startsWith("on")) return false
        if (lower == "srcdoc") return false
        val first = name.first()
        if (!(first in 'a'..'z' || first in 'A'..'Z')) return false
        return name.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == ':' || it == '.' }
    }

    /**
     * Returns the value to emit for [name], or `null` when the attribute must be dropped because
     * [name] is unsafe or its URL value fails [SafeUrl.sanitize].
     */
    fun sanitizeValue(name: String, value: String): String? {
        if (!isSafeName(name)) return null
        if (name.lowercase() in urlAttributeNames) {
            return SafeUrl.sanitize(value)
        }
        return value
    }
}
