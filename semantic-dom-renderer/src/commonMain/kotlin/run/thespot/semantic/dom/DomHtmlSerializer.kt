package run.thespot.semantic.dom

import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SafeUrl
import run.thespot.semantic.core.openGraph

/**
 * Configuration controlling the HTML5 document shell emitted by [DomHtmlSerializer].
 *
 * @property lang BCP 47 language tag placed on the root `<html>` element.
 * @property rootElementId DOM `id` of the container wrapping the DOM-first tree.
 * @property styleElementId DOM `id` of the inline `<style>` tag emitted in `<head>`.
 * @property scriptSrc Module script URL for the client hydration bundle.
 * @property includeHydrationScript Whether to emit the `<script type="module">` hydration tag.
 * @property extraCss Optional extra CSS rules appended to the `<style>` block (angle brackets are
 *   stripped/rejected to prevent `</style>` breakout).
 */
data class DomHtmlRenderOptions(
    val lang: String = "en",
    val rootElementId: String = "dom-root",
    val styleElementId: String = "dom-renderer-styles",
    val scriptSrc: String = "/app.js",
    val includeHydrationScript: Boolean = true,
    val pageBackgroundColor: String? = null,
    val extraCss: String? = null,
)

/**
 * Pure-Kotlin, deterministic HTML5 serializer for [DomRootNode] trees and [PageMetadata].
 *
 * Enforces `:semantic-core`'s [SafeUrl] and `HtmlAttributePolicy` along with [CssSanitizer],
 * escapes all HTML text/attributes and JSON-LD payloads, and produces byte-identical UTF-8 output
 * across repeated invocations.
 */
object DomHtmlSerializer {
    /** Default base stylesheet emitted inside `<style id="dom-renderer-styles">`. */
    const val BASE_CSS: String =
        "*, *::before, *::after { box-sizing: border-box; }\n" +
            "body { margin: 0; font-family: system-ui, -apple-system, sans-serif; }\n" +
            ".dom-col { display: flex; flex-direction: column; }\n" +
            ".dom-row { display: flex; flex-direction: row; }\n" +
            ".dom-box { position: relative; display: flex; flex-direction: column; }"

    /**
     * Renders [root] and [metadata] into a complete, deterministic UTF-8 HTML5 document ending
     * with `\n`.
     */
    fun renderDocument(
        root: DomRootNode,
        metadata: PageMetadata,
        options: DomHtmlRenderOptions = DomHtmlRenderOptions(),
    ): String {
        if (root.id.isEmpty()) {
            root.assignIds()
        }
        return buildString {
            append("<!DOCTYPE html>\n")
            append("<html lang=\"")
            append(escapeAttribute(options.lang))
            append("\">\n")
            append("<head>\n")
            append("  <meta charset=\"utf-8\">\n")
            append("  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")

            if (metadata.title.isNotBlank()) {
                append("  <title>")
                append(escapeText(metadata.title))
                append("</title>\n")
            }

            val description = metadata.description
            if (!description.isNullOrBlank()) {
                append("  <meta name=\"description\" content=\"")
                append(escapeAttribute(description))
                append("\">\n")
            }

            val canonical = SafeUrl.sanitize(metadata.canonical)
            if (canonical != null) {
                append("  <link rel=\"canonical\" href=\"")
                append(escapeAttribute(canonical))
                append("\">\n")
            }

            for ((property, content) in metadata.openGraph()) {
                if (property.isNotBlank() && content.isNotBlank()) {
                    val safeContent = if (property == "og:url" || property == "og:image") {
                        SafeUrl.sanitize(content)
                    } else {
                        content
                    }
                    if (safeContent != null) {
                        append("  <meta property=\"")
                        append(escapeAttribute(property))
                        append("\" content=\"")
                        append(escapeAttribute(safeContent))
                        append("\">\n")
                    }
                }
            }

            val twitter = metadata.twitter
            if (twitter != null) {
                val twitterTags = twitter.tags(
                    defaultTitle = metadata.title,
                    defaultDescription = metadata.description,
                )
                for (tag in twitterTags) {
                    val safeContent = if (tag.key == "twitter:image") {
                        SafeUrl.sanitize(tag.content)
                    } else {
                        tag.content
                    }
                    if (safeContent != null && safeContent.isNotBlank()) {
                        append("  <meta ")
                        append(escapeAttribute(tag.attribute))
                        append("=\"")
                        append(escapeAttribute(tag.key))
                        append("\" content=\"")
                        append(escapeAttribute(safeContent))
                        append("\">\n")
                    }
                }
            }

            val jsonLd = metadata.jsonLd
            if (!jsonLd.isNullOrBlank()) {
                append("  <script type=\"application/ld+json\">")
                append(escapeJsonLd(jsonLd))
                append("</script>\n")
            }

            for (structured in metadata.structuredData) {
                append("  <script type=\"application/ld+json\">")
                append(escapeJsonLd(structured.toJson()))
                append("</script>\n")
            }

            append("  <style id=\"")
            append(escapeAttribute(options.styleElementId))
            append("\">\n")
            for (line in BASE_CSS.lines()) {
                append("    ")
                append(line)
                append('\n')
            }
            val safePageBg = CssSanitizer.sanitizeValue(options.pageBackgroundColor)
            if (safePageBg != null) {
                append("    body { background-color: ")
                append(safePageBg)
                append("; -webkit-font-smoothing: antialiased; }\n")
            }
            for (pseudoRule in DomPseudoStyles.collectRules(root)) {
                append("    ")
                append(pseudoRule)
                append('\n')
            }
            val extraCss = sanitizeStyleSheetBlock(options.extraCss)
            if (extraCss != null) {
                for (line in extraCss.lines()) {
                    append("    ")
                    append(line)
                    append('\n')
                }
            }
            append("  </style>\n")

            append("</head>\n")
            append("<body>\n")
            append("  <div id=\"")
            append(escapeAttribute(options.rootElementId))
            append("\">\n")

            for (child in root.children) {
                renderNode(child, depth = 2)
            }

            append("  </div>\n")

            if (options.includeHydrationScript) {
                val safeScriptSrc = SafeUrl.sanitize(options.scriptSrc)
                if (safeScriptSrc != null) {
                    append("  <script type=\"module\" src=\"")
                    append(escapeAttribute(safeScriptSrc))
                    append("\"></script>\n")
                }
            }

            append("</body>\n")
            append("</html>\n")
        }
    }

    /**
     * Renders only the inner HTML fragment of [root] (without `<html>`, `<head>`, or `#dom-root`
     * wrapper), useful for partial rendering and hydration tests.
     */
    fun renderFragment(root: DomRootNode): String {
        if (root.id.isEmpty()) {
            root.assignIds()
        }
        return buildString {
            for (child in root.children) {
                renderNode(child, depth = 0)
            }
        }
    }

    private fun StringBuilder.renderNode(node: DomNode, depth: Int) {
        val indent = "  ".repeat(depth)
        when (node) {
            is DomRootNode -> {
                for (child in node.children) {
                    renderNode(child, depth)
                }
            }

            is DomTextNode -> {
                append(indent)
                append(escapeText(node.text))
                append('\n')
            }

            is DomCanvasIslandNode -> {
                append(indent)
                append("<canvas")
                appendAttributes(node.effectiveAttributes())
                append('>')
                val fallback = node.fallbackText
                if (!fallback.isNullOrEmpty()) {
                    append(escapeText(fallback))
                }
                append("</canvas>\n")
            }

            is DomElementNode -> {
                val tagName = node.tag.htmlName
                val attrs = node.effectiveAttributes()
                if (node.tag.isVoid) {
                    append(indent)
                    append('<')
                    append(tagName)
                    appendAttributes(attrs)
                    append(">\n")
                    return
                }

                val hasNonTextChild = node.children.any { it !is DomTextNode }
                if (!hasNonTextChild) {
                    append(indent)
                    append('<')
                    append(tagName)
                    appendAttributes(attrs)
                    append('>')
                    for (child in node.children) {
                        if (child is DomTextNode) {
                            append(escapeText(child.text))
                        }
                    }
                    append("</")
                    append(tagName)
                    append(">\n")
                    return
                }

                append(indent)
                append('<')
                append(tagName)
                appendAttributes(attrs)
                append(">\n")
                for (child in node.children) {
                    renderNode(child, depth + 1)
                }
                append(indent)
                append("</")
                append(tagName)
                append(">\n")
            }
        }
    }

    private fun StringBuilder.appendAttributes(attrs: Map<String, String>) {
        for ((name, value) in attrs) {
            append(' ')
            append(name)
            append("=\"")
            append(escapeAttribute(value))
            append('"')
        }
    }

    private fun sanitizeStyleSheetBlock(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val trimmed = raw.trim()
        if ('<' in trimmed || '>' in trimmed) return null
        val normalized = buildString(trimmed.length) {
            for (ch in trimmed) {
                if (!ch.isWhitespace()) append(ch.lowercaseChar())
            }
        }
        if ("@import" in normalized || "expression(" in normalized || "javascript:" in normalized) {
            return null
        }
        return trimmed
    }

    internal fun escapeText(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(ch)
            }
        }
    }

    internal fun escapeAttribute(raw: String): String = escapeText(raw)

    internal fun escapeJsonLd(raw: String): String = buildString(raw.length) {
        for (ch in raw) {
            when (ch) {
                '<' -> append("\\u003c")
                '>' -> append("\\u003e")
                '&' -> append("\\u0026")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> append(ch)
            }
        }
    }
}
