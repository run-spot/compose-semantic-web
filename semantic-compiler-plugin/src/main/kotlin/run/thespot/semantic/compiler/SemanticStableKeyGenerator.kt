package run.thespot.semantic.compiler

/**
 * Deterministic compile-time stable key generator for automatically injected semantic HTML nodes.
 *
 * Keys are computed purely from call-site source coordinates using 32-bit FNV-1a over UTF-8 bytes
 * so repeated builds produce byte-identical keys with no randomness, clock dependence, or JVM
 * `hashCode` variance.
 */
object SemanticStableKeyGenerator {
    private const val FNV1A_32_OFFSET_BASIS: Int = 0x811C9DC5.toInt()
    private const val FNV1A_32_PRIME: Int = 0x01000193
    private const val DEFAULT_PREFIX: String = "auto"

    /**
     * Generates a deterministic key of the form `"<sanitizedPrefix>_<8-hex>"` (or `"auto_<8-hex>"`
     * when [prefix] is blank or contains no safe ASCII identifier characters).
     */
    fun generate(
        prefix: String,
        filePath: String,
        fqName: String,
        startOffset: Int,
    ): String {
        val sanitizedPrefix = sanitizePrefix(prefix) ?: DEFAULT_PREFIX
        val normalizedPath = filePath.replace('\\', '/')
        val canonicalInput = "$normalizedPath|$fqName|$startOffset"
        val hash = fnv1a32(canonicalInput)
        val hex = hash.toUInt().toString(radix = 16).padStart(length = 8, padChar = '0')
        return "${sanitizedPrefix}_$hex"
    }

    /**
     * Computes a deterministic 32-bit FNV-1a hash over the UTF-8 encoding of [input].
     */
    internal fun fnv1a32(input: String): Int {
        var hash = FNV1A_32_OFFSET_BASIS
        for (byte in input.encodeToByteArray()) {
            hash = hash xor (byte.toInt() and 0xFF)
            hash *= FNV1A_32_PRIME
        }
        return hash
    }

    /**
     * Sanitizes [rawPrefix] to safe ASCII identifier characters (`[A-Za-z0-9_-]`), matching the
     * sanitization contract in `:semantic-core`'s `SemanticId`. Returns `null` when no valid
     * characters remain.
     */
    internal fun sanitizePrefix(rawPrefix: String): String? {
        if (rawPrefix.isBlank()) return null
        val sanitized = buildString(rawPrefix.length) {
            for (ch in rawPrefix.trim()) {
                when {
                    ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-' ->
                        append(ch)
                    else -> append('_')
                }
            }
        }.trim('_')
        return sanitized.takeIf { it.isNotEmpty() }
    }
}
