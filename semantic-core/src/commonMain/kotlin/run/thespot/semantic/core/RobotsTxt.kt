package run.thespot.semantic.core

import androidx.compose.runtime.Immutable

/**
 * One `User-agent` directive block in a `robots.txt` file.
 *
 * @property userAgent Non-blank crawler token (defaults to `"*"`), with no control characters or
 *   line breaks.
 * @property allow Ordered list of allowed path prefixes; each must start with `/` and contain no
 *   whitespace or control characters.
 * @property disallow Ordered list of disallowed path prefixes; each must start with `/` and
 *   contain no whitespace or control characters.
 * @property crawlDelaySeconds Optional non-negative `Crawl-delay` value in seconds.
 * @throws IllegalArgumentException if any field violates `robots.txt` line safety rules.
 */
@Immutable
data class RobotsRule(
    val userAgent: String = "*",
    val allow: List<String> = emptyList(),
    val disallow: List<String> = emptyList(),
    val crawlDelaySeconds: Int? = null,
) {
    init {
        require(userAgent.isNotBlank() && !containsControlChars(userAgent)) {
            "RobotsRule userAgent must be non-blank and free of control characters: '$userAgent'"
        }
        for (path in allow) {
            validateRulePath("allow", path)
        }
        for (path in disallow) {
            validateRulePath("disallow", path)
        }
        if (crawlDelaySeconds != null) {
            require(crawlDelaySeconds >= 0) {
                "RobotsRule crawlDelaySeconds must be >= 0, got: $crawlDelaySeconds"
            }
        }
    }

    private fun validateRulePath(kind: String, path: String) {
        require(path.startsWith("/") && !SitemapGenerator.containsWhitespaceOrControl(path)) {
            "RobotsRule $kind path must start with '/' and contain no whitespace or control characters: '$path'"
        }
    }
}

/**
 * Full configuration for generating a `robots.txt` file.
 *
 * @property rules Ordered `User-agent` rule blocks; defaults to a single allow-all `"*"` rule.
 * @property sitemapUrl Optional absolute `http` or `https` URL emitted as a `Sitemap:` directive.
 * @property host Optional preferred host (either an absolute `http`/`https` origin or a bare
 *   hostname) emitted as a `Host:` directive.
 * @throws IllegalArgumentException if [sitemapUrl] or [host] is invalid.
 */
@Immutable
data class RobotsTxtConfig(
    val rules: List<RobotsRule> = listOf(RobotsRule()),
    val sitemapUrl: String? = null,
    val host: String? = null,
) {
    init {
        if (sitemapUrl != null) {
            validateHttpUrl("sitemapUrl", sitemapUrl)
        }
        if (host != null) {
            validateHost(host)
        }
    }
}

/**
 * Deterministic generator for `robots.txt` documents.
 */
object RobotsTxtGenerator {
    /**
     * Serializes [config] into a UTF-8 `robots.txt` document with `\n` line endings.
     *
     * Rules are emitted in order (`User-agent`, `Allow`, `Disallow`, `Crawl-delay`) separated by
     * one blank line. `Sitemap` and `Host` directives follow after a single blank line when at
     * least one rule block preceded them. The output ends with `\n` whenever non-empty.
     */
    fun generate(config: RobotsTxtConfig): String = buildString {
        for ((index, rule) in config.rules.withIndex()) {
            if (index > 0) {
                append('\n')
            }
            append("User-agent: ")
            append(rule.userAgent)
            append('\n')
            for (path in rule.allow) {
                append("Allow: ")
                append(path)
                append('\n')
            }
            for (path in rule.disallow) {
                append("Disallow: ")
                append(path)
                append('\n')
            }
            if (rule.crawlDelaySeconds != null) {
                append("Crawl-delay: ")
                append(rule.crawlDelaySeconds)
                append('\n')
            }
        }

        val hasFooter = config.sitemapUrl != null || config.host != null
        if (hasFooter && config.rules.isNotEmpty()) {
            append('\n')
        }
        if (config.sitemapUrl != null) {
            append("Sitemap: ")
            append(config.sitemapUrl)
            append('\n')
        }
        if (config.host != null) {
            append("Host: ")
            append(config.host)
            append('\n')
        }
    }
}

private fun containsControlChars(value: String): Boolean =
    value.any { ch -> ch.code < 0x20 || ch.code == 0x7F }

private fun validateHttpUrl(fieldName: String, url: String) {
    require(url.isNotBlank() && !SitemapGenerator.containsWhitespaceOrControl(url)) {
        "RobotsTxtConfig $fieldName must be a non-blank http/https URL without whitespace or control characters: '$url'"
    }
    val schemeDelimiter = url.indexOf("://")
    require(schemeDelimiter > 0) {
        "RobotsTxtConfig $fieldName must be an absolute http or https URL: '$url'"
    }
    val scheme = url.substring(0, schemeDelimiter).lowercase()
    require(scheme == "http" || scheme == "https") {
        "RobotsTxtConfig $fieldName scheme must be http or https, got '$scheme' in '$url'"
    }
    val afterScheme = url.substring(schemeDelimiter + 3)
    val pathStart = afterScheme.indexOf('/')
    val authority = if (pathStart >= 0) afterScheme.substring(0, pathStart) else afterScheme
    require(authority.isNotEmpty() && !authority.startsWith(':') && '@' !in authority) {
        "RobotsTxtConfig $fieldName must include a valid host: '$url'"
    }
}

private fun validateHost(host: String) {
    require(host.isNotBlank() && !SitemapGenerator.containsWhitespaceOrControl(host)) {
        "RobotsTxtConfig host must be non-blank and free of whitespace or control characters: '$host'"
    }
    if ("://" in host) {
        SitemapGenerator.normalizeBaseUrl(host)
        val afterScheme = host.substringAfter("://").trimEnd('/')
        require('/' !in afterScheme) {
            "RobotsTxtConfig host must not include a path: '$host'"
        }
        return
    }
    require('/' !in host && '?' !in host && '#' !in host && '@' !in host) {
        "RobotsTxtConfig host must be an http/https origin or bare hostname: '$host'"
    }
    val colonIndex = host.indexOf(':')
    if (colonIndex >= 0) {
        val hostPart = host.substring(0, colonIndex)
        val portPart = host.substring(colonIndex + 1)
        require(hostPart.isNotEmpty() && portPart.isNotEmpty() && portPart.all { it.isDigit() }) {
            "RobotsTxtConfig host has invalid port or scheme: '$host'"
        }
    }
}
