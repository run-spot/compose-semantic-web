package run.thespot.semantic.core

/**
 * URL sanitizer preventing unsafe URI schemes from being emitted into HTML attributes.
 *
 * Relative URLs (`/path`, `#fragment`, `?query`) and the explicit allowlist of schemes
 * (`http`, `https`, `mailto`, `tel`) are permitted; dangerous schemes such as `javascript`,
 * `vbscript`, `data`, and `file` are rejected even when obfuscated with case variation,
 * control characters, embedded whitespace, or percent-encoding.
 */
object SafeUrl {
    private val ALLOWED_SCHEMES = setOf("http", "https", "mailto", "tel")
    private val BLOCKED_SCHEMES = setOf("javascript", "vbscript", "data", "file")

    /**
     * Validates [raw] and returns the trimmed, control-character-free URL if safe to render, or
     * `null` when the URL is empty or uses an unsafe scheme.
     *
     * Percent-encoding is decoded solely for scheme inspection; allowed URLs are returned without
     * rewriting their encoding.
     */
    fun sanitize(raw: String?): String? {
        if (raw == null) return null

        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                if (ch.code > 0x1F && ch.code != 0x7F) {
                    append(ch)
                }
            }
        }.trim()

        if (cleaned.isEmpty()) return null

        val decodedForInspection = decodePercentForInspection(cleaned)
        val normalizedForInspection = buildString(decodedForInspection.length) {
            for (ch in decodedForInspection) {
                if (ch.code > 0x20 && ch.code != 0x7F && !ch.isWhitespace()) {
                    append(ch)
                }
            }
        }

        val scheme = extractSchemeOrNull(normalizedForInspection) ?: return cleaned
        val lowerScheme = scheme.lowercase()
        if (lowerScheme in BLOCKED_SCHEMES) return null
        if (lowerScheme !in ALLOWED_SCHEMES) return null

        // Ensure the raw (non-decoded) prefix also cleanly names an allowed scheme before ':'.
        val rawScheme = extractSchemeOrNull(cleaned)?.lowercase() ?: return null
        if (rawScheme !in ALLOWED_SCHEMES) return null

        return cleaned
    }

    private fun extractSchemeOrNull(value: String): String? {
        for (i in value.indices) {
            when (value[i]) {
                ':' -> return value.substring(0, i)
                '/', '?', '#' -> return null
            }
        }
        return null
    }

    private fun decodePercentForInspection(input: String): String {
        if ('%' !in input) return input
        return buildString(input.length) {
            var i = 0
            while (i < input.length) {
                if (input[i] == '%' && i + 2 < input.length) {
                    val hi = hexDigit(input[i + 1])
                    val lo = hexDigit(input[i + 2])
                    if (hi >= 0 && lo >= 0) {
                        val code = (hi shl 4) or lo
                        if (code <= 0x7F) {
                            append(Char(code))
                            i += 3
                            continue
                        }
                    }
                }
                append(input[i])
                i++
            }
        }
    }

    private fun hexDigit(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }
}
