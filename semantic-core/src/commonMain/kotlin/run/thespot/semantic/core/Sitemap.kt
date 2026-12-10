package run.thespot.semantic.core

import androidx.compose.runtime.Immutable

/**
 * Change frequency hint for a sitemap `<changefreq>` element.
 *
 * @property value Lowercase token defined by the Sitemaps 0.9 protocol.
 */
enum class SitemapChangeFrequency(val value: String) {
    Always("always"),
    Hourly("hourly"),
    Daily("daily"),
    Weekly("weekly"),
    Monthly("monthly"),
    Yearly("yearly"),
    Never("never"),
}

/**
 * One `<url>` entry in a `sitemap.xml` document.
 *
 * @property path Site-relative route path starting with `/` (for example, `"/"` or `"/about"`).
 *   Must not contain `.` or `..` path segments, whitespace, or control characters.
 * @property lastModified Optional ISO-8601 date (`YYYY-MM-DD`) or full date-time with timezone
 *   offset (for example, `2026-12-03T10:15:30Z`); emitted verbatim when present.
 * @property changeFrequency Optional `<changefreq>` hint.
 * @property priority Optional `<priority>` in `0.0..1.0`. Formatted deterministically to one
 *   decimal place using half-up rounding (`0.85` becomes `0.9`) without locale dependence.
 * @throws IllegalArgumentException if [path], [lastModified], or [priority] violates sitemap rules.
 */
@Immutable
data class SitemapEntry(
    val path: String,
    val lastModified: String? = null,
    val changeFrequency: SitemapChangeFrequency? = null,
    val priority: Double? = null,
) {
    init {
        SitemapGenerator.validatePath(path)
        if (lastModified != null) {
            SitemapGenerator.validateLastModified(lastModified)
        }
        if (priority != null) {
            require(!priority.isNaN() && !priority.isInfinite() && priority in 0.0..1.0) {
                "SitemapEntry priority must be between 0.0 and 1.0, got: $priority"
            }
        }
    }
}

/**
 * Deterministic generator for Sitemaps 0.9 XML documents (`sitemap.xml`).
 *
 * All validation is platform-free and serialization uses plain UTF-8 string building with `\n`
 * line endings and a trailing newline so identical inputs produce byte-identical output.
 */
object SitemapGenerator {
    private const val SITEMAP_NAMESPACE = "http://www.sitemaps.org/schemas/sitemap/0.9"
    private val ISO_DATE_TIME_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2})(?::(\d{2})(?:\.\d{1,9})?)?(?:Z|([+-])(\d{2}):(\d{2})))?$""",
    )

    /**
     * Generates a complete UTF-8 `sitemap.xml` document for [entries] rooted at [baseUrl].
     *
     * Entry order is preserved as given. Duplicate resolved absolute URLs are rejected so every
     * `<url>` element is unique. An empty [entries] list produces a valid empty `<urlset>`.
     *
     * @param baseUrl Absolute `http` or `https` base URL with a host and no query or fragment.
     * @param entries Ordered sitemap entries relative to [baseUrl].
     * @throws IllegalArgumentException if [baseUrl] is invalid or two entries resolve to the same URL.
     */
    fun generate(baseUrl: String, entries: List<SitemapEntry>): String {
        val normalizedBase = normalizeBaseUrl(baseUrl)
        val seenUrls = LinkedHashSet<String>(entries.size)

        return buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
            append("<urlset xmlns=\"")
            append(SITEMAP_NAMESPACE)
            append("\">\n")

            for (entry in entries) {
                val loc = joinAbsoluteUrl(normalizedBase, entry.path)
                // `/about` and `/about/` are the same served page (the first one redirects to the
                // directory index), so uniqueness is compared in directory-index form even though
                // `<loc>` keeps the authored path when an entry supplies one.
                val uniqueUrl = joinAbsoluteUrl(normalizedBase, directoryIndexPath(entry.path))
                require(seenUrls.add(uniqueUrl)) {
                    "Duplicate sitemap URL '$loc' for path '${entry.path}'"
                }

                append("  <url>\n")
                append("    <loc>")
                append(escapeXml(loc))
                append("</loc>\n")

                if (entry.lastModified != null) {
                    append("    <lastmod>")
                    append(escapeXml(entry.lastModified))
                    append("</lastmod>\n")
                }

                if (entry.changeFrequency != null) {
                    append("    <changefreq>")
                    append(escapeXml(entry.changeFrequency.value))
                    append("</changefreq>\n")
                }

                if (entry.priority != null) {
                    append("    <priority>")
                    append(formatPriority(entry.priority))
                    append("</priority>\n")
                }

                append("  </url>\n")
            }

            append("</urlset>\n")
        }
    }

    /**
     * Joins [baseUrl] and site-relative [path] with a single `/` separator.
     *
     * Trailing slashes on [baseUrl] are stripped before joining:
     * `absoluteUrl("https://example.com/", "/about")` yields `"https://example.com/about"` and
     * `absoluteUrl("https://example.com", "/")` yields `"https://example.com/"`.
     *
     * @throws IllegalArgumentException if [baseUrl] or [path] violates URL/path rules.
     */
    fun absoluteUrl(baseUrl: String, path: String): String {
        val normalizedBase = normalizeBaseUrl(baseUrl)
        validatePath(path)
        return joinAbsoluteUrl(normalizedBase, path)
    }

    /**
     * Joins [baseUrl] and route [path] as the URL the generated site actually serves.
     *
     * Static site generation writes every route to a directory index (`/about` →
     * `about/index.html`), so the served URL keeps a trailing slash:
     * `directoryIndexUrl("https://example.com", "/about")` yields
     * `"https://example.com/about/"` and `directoryIndexUrl("https://example.com", "/")` yields
     * `"https://example.com/"`.
     *
     * Use this for `canonical`, `og:url`, and `sitemap.xml` `<loc>` values so each one resolves with
     * `200` instead of an `https://example.com/about` → `https://example.com/about/` redirect.
     * Paths carrying a query or fragment are returned unchanged, because a trailing slash belongs to
     * the path component only.
     *
     * @throws IllegalArgumentException if [baseUrl] or [path] violates URL/path rules.
     */
    fun directoryIndexUrl(baseUrl: String, path: String): String {
        val normalizedBase = normalizeBaseUrl(baseUrl)
        validatePath(path)
        return joinAbsoluteUrl(normalizedBase, directoryIndexPath(path))
    }

    /**
     * Returns route [path] in the directory-index form static generation writes: `"/about"` becomes
     * `"/about/"`, while `"/"`, `"/about/"`, and paths carrying a query or fragment are returned
     * unchanged.
     *
     * @throws IllegalArgumentException if [path] violates route path rules.
     */
    fun directoryIndexPath(path: String): String {
        validatePath(path)
        if (path == "/" || path.endsWith("/")) return path
        if ('?' in path || '#' in path) return path
        return "$path/"
    }

    internal fun normalizeBaseUrl(baseUrl: String): String {
        require(baseUrl.isNotBlank()) {
            "Base URL must not be blank: '$baseUrl'"
        }
        require(!containsWhitespaceOrControl(baseUrl)) {
            "Base URL must not contain whitespace or control characters: '$baseUrl'"
        }
        require('?' !in baseUrl && '#' !in baseUrl) {
            "Base URL must not contain query or fragment components: '$baseUrl'"
        }

        val schemeDelimiter = baseUrl.indexOf("://")
        require(schemeDelimiter > 0) {
            "Base URL must be an absolute http or https URL: '$baseUrl'"
        }
        val scheme = baseUrl.substring(0, schemeDelimiter).lowercase()
        require(scheme == "http" || scheme == "https") {
            "Base URL scheme must be http or https, got '$scheme' in '$baseUrl'"
        }

        val afterScheme = baseUrl.substring(schemeDelimiter + 3)
        val pathStart = afterScheme.indexOf('/')
        val authority = if (pathStart >= 0) afterScheme.substring(0, pathStart) else afterScheme
        require(authority.isNotEmpty() && !authority.startsWith(':') && '@' !in authority) {
            "Base URL must include a valid host: '$baseUrl'"
        }
        val hostPart = extractHostPart(authority)
        require(hostPart.isNotEmpty()) {
            "Base URL must include a non-empty host: '$baseUrl'"
        }

        return baseUrl.trimEnd('/')
    }

    internal fun validatePath(path: String) {
        require(path.startsWith("/")) {
            "Sitemap path must start with '/': '$path'"
        }
        require(!containsWhitespaceOrControl(path)) {
            "Sitemap path must not contain whitespace or control characters: '$path'"
        }
        require(!path.startsWith("//")) {
            "Sitemap path must not start with '//': '$path'"
        }

        val pathWithoutQuery = path.substringBefore('?').substringBefore('#')
        for (segment in pathWithoutQuery.split('/')) {
            require(segment != "." && segment != "..") {
                "Sitemap path must not contain '.' or '..' segments: '$path'"
            }
        }
    }

    internal fun validateLastModified(lastModified: String) {
        val match = ISO_DATE_TIME_REGEX.matchEntire(lastModified)
        require(match != null) {
            "Sitemap lastModified must be YYYY-MM-DD or an ISO-8601 date-time with timezone: '$lastModified'"
        }

        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].toInt()
        val day = match.groupValues[3].toInt()
        require(month in 1..12) {
            "Sitemap lastModified has invalid month $month in '$lastModified'"
        }
        val maxDay = daysInMonth(year, month)
        require(day in 1..maxDay) {
            "Sitemap lastModified has invalid day $day for $year-${match.groupValues[2]} in '$lastModified'"
        }

        val hourGroup = match.groupValues[4]
        if (hourGroup.isNotEmpty()) {
            val hour = hourGroup.toInt()
            val minute = match.groupValues[5].toInt()
            require(hour in 0..23 && minute in 0..59) {
                "Sitemap lastModified has invalid time in '$lastModified'"
            }
            val secondGroup = match.groupValues[6]
            if (secondGroup.isNotEmpty()) {
                val second = secondGroup.toInt()
                require(second in 0..59) {
                    "Sitemap lastModified has invalid second $second in '$lastModified'"
                }
            }
            val tzHourGroup = match.groupValues[8]
            if (tzHourGroup.isNotEmpty()) {
                val tzHour = tzHourGroup.toInt()
                val tzMinute = match.groupValues[9].toInt()
                require(tzHour in 0..23 && tzMinute in 0..59) {
                    "Sitemap lastModified has invalid timezone offset in '$lastModified'"
                }
            }
        }
    }

    private fun joinAbsoluteUrl(normalizedBase: String, path: String): String =
        if (path == "/") "$normalizedBase/" else "$normalizedBase$path"

    /**
     * Rounds [priority] (already validated in `0.0..1.0`) to one decimal place using half-up
     * rounding without relying on platform `Locale`.
     */
    private fun formatPriority(priority: Double): String {
        val tenths = ((priority * 10.0) + 0.5).toInt().coerceIn(0, 10)
        return "${tenths / 10}.${tenths % 10}"
    }

    private fun escapeXml(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> append(ch)
            }
        }
    }

    private fun extractHostPart(authority: String): String {
        if (authority.startsWith('[')) {
            val closing = authority.indexOf(']')
            if (closing <= 1) return ""
            val remainder = authority.substring(closing + 1)
            if (remainder.isNotEmpty() && (!remainder.startsWith(':') || remainder.length == 1 ||
                    !remainder.substring(1).all { it.isDigit() })
            ) {
                return ""
            }
            return authority.substring(1, closing)
        }

        val colonIndex = authority.indexOf(':')
        if (colonIndex < 0) return authority
        val port = authority.substring(colonIndex + 1)
        if (port.isEmpty() || !port.all { it.isDigit() }) return ""
        return authority.substring(0, colonIndex)
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
        else -> 0
    }

    internal fun containsWhitespaceOrControl(value: String): Boolean =
        value.any { ch -> ch.code <= 0x20 || ch.code == 0x7F || ch.isWhitespace() }
}
