package run.thespot.semantic.ssg

import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SafeUrl
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.openGraph

/**
 * Configuration controlling the HTML document shell emitted by [SemanticHtmlRenderer].
 *
 * @property lang BCP 47 language tag placed on the root `<html>` element.
 * @property rootElementId DOM `id` of the container wrapping the semantic HTML tree.
 * @property canvasElementId DOM `id` of the Compose Wasm `<canvas>` mount element.
 * @property scriptSrc Module script URL for the client hydration bundle.
 * @property includeHydrationScript Whether to emit the `<script type="module">` hydration tag.
 */
data class HtmlRenderOptions(
    val lang: String = "en",
    val rootElementId: String = "semantic-root",
    val canvasElementId: String = "ComposeTarget",
    val scriptSrc: String = "/app.js",
    val includeHydrationScript: Boolean = true,
)

/**
 * Deterministic, pure serializer that renders an [HtmlSemanticNode] tree and [PageMetadata] into a
 * complete HTML5 document.
 */
class SemanticHtmlRenderer(
    private val options: HtmlRenderOptions = HtmlRenderOptions(),
) {
    private val headlessComposition = HeadlessSemanticComposition()

    /**
     * Composes [route] with [HeadlessSemanticComposition] and renders the resulting HTML document.
     */
    fun renderRoute(route: SemanticRoute): String {
        val tree = headlessComposition.capture(route.content)
        return render(tree, route.metadata)
    }

    /**
     * Renders [tree] and [metadata] into a deterministic UTF-8 HTML5 document ending with `\n`.
     */
    fun render(tree: HtmlSemanticNode, metadata: PageMetadata): String = buildString {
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
                append("  <meta property=\"")
                append(escapeAttribute(property))
                append("\" content=\"")
                append(escapeAttribute(content))
                append("\">\n")
            }
        }

        val jsonLd = metadata.jsonLd
        if (!jsonLd.isNullOrBlank()) {
            append("  <script type=\"application/ld+json\">")
            append(escapeJsonLd(jsonLd))
            append("</script>\n")
        }

        append("</head>\n")
        append("<body>\n")
        append("  <div id=\"")
        append(escapeAttribute(options.rootElementId))
        append("\">\n")

        renderNode(node = tree, depth = 2)

        append("  </div>\n")
        append("  <canvas id=\"")
        append(escapeAttribute(options.canvasElementId))
        append("\"></canvas>\n")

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

    private fun StringBuilder.renderNode(node: HtmlSemanticNode, depth: Int) {
        val spec = node.spec
        if (spec == null) {
            val bareText = node.text
            if (bareText != null) {
                append("  ".repeat(depth))
                append(escapeText(bareText))
                append('\n')
                return
            }
            for (child in node.children) {
                renderNode(child, depth)
            }
            return
        }

        val indent = "  ".repeat(depth)
        val tagName = spec.tag.htmlName
        val attributes = formatAttributes(node, spec)

        if (spec.tag.isVoid) {
            append(indent)
            append('<')
            append(tagName)
            append(attributes)
            append(">\n")
            return
        }

        val hasRenderedChildren = node.children.any { it.hasTaggedNode() }
        if (!hasRenderedChildren) {
            val inlineText = buildList {
                val ownText = spec.text
                if (!ownText.isNullOrEmpty()) {
                    add(ownText)
                }
                for (child in node.children) {
                    if (child.spec == null && !child.text.isNullOrEmpty()) {
                        add(child.text)
                    }
                }
            }.joinToString(separator = " ")

            append(indent)
            append('<')
            append(tagName)
            append(attributes)
            append('>')
            if (inlineText.isNotEmpty()) {
                append(escapeText(inlineText))
            }
            append("</")
            append(tagName)
            append(">\n")
            return
        }

        append(indent)
        append('<')
        append(tagName)
        append(attributes)
        append(">\n")

        val text = spec.text
        if (!text.isNullOrEmpty()) {
            append("  ".repeat(depth + 1))
            append(escapeText(text))
            append('\n')
        }

        for (child in node.children) {
            renderNode(child, depth + 1)
        }

        append(indent)
        append("</")
        append(tagName)
        append(">\n")
    }

    private fun HtmlSemanticNode.hasTaggedNode(): Boolean {
        if (spec != null) return true
        return children.any { it.hasTaggedNode() }
    }

    private fun formatAttributes(node: HtmlSemanticNode, spec: HtmlSemanticSpec): String = buildString {
        if (node.id.isNotEmpty()) {
            appendAttribute("data-cmp-id", node.id)
        }

        val role = spec.role ?: spec.attributes["role"]
        if (!role.isNullOrEmpty()) {
            appendAttribute("role", role)
        }

        val ariaLabel = spec.ariaLabel ?: spec.attributes["aria-label"]
        if (!ariaLabel.isNullOrEmpty()) {
            appendAttribute("aria-label", ariaLabel)
        }

        val href = SafeUrl.sanitize(spec.href ?: spec.attributes["href"])
        if (href != null) {
            appendAttribute("href", href)
        }

        val src = SafeUrl.sanitize(spec.src ?: spec.attributes["src"])
        if (src != null) {
            appendAttribute("src", src)
        }

        val alt = spec.alt ?: spec.attributes["alt"]
        if (alt != null && (spec.tag == HtmlTag.Img || alt.isNotEmpty())) {
            appendAttribute("alt", alt)
        }

        val type = spec.attributes["type"]
        if (!type.isNullOrEmpty()) {
            appendAttribute("type", type)
        }

        val placeholder = spec.attributes["placeholder"]
        if (!placeholder.isNullOrEmpty()) {
            appendAttribute("placeholder", placeholder)
        }

        val value = spec.attributes["value"]
        if (!value.isNullOrEmpty()) {
            appendAttribute("value", value)
        }

        val remainingKeys = spec.attributes.keys
            .filter { it !in ORDERED_ATTRIBUTE_KEYS && it.isNotBlank() && isSafeAttributeName(it) }
            .sorted()

        for (key in remainingKeys) {
            val rawValue = spec.attributes[key]
            if (rawValue.isNullOrEmpty()) continue
            // A URL-bearing attribute is sanitized even when the caller passed it as a custom
            // attribute, so `javascript:` can never enter the document through `attributes`.
            val value = if (key.lowercase() in URL_ATTRIBUTE_NAMES) {
                SafeUrl.sanitize(rawValue) ?: continue
            } else {
                rawValue
            }
            appendAttribute(key, value)
        }
    }

    /**
     * Accepts only attribute names a browser treats as plain attributes, and refuses event handler
     * (`on*`) and raw-markup (`srcdoc`) attributes: the semantic tree renders app-provided strings,
     * and an attribute map must never become a script injection surface.
     */
    private fun isSafeAttributeName(name: String): Boolean {
        if (name.lowercase().startsWith("on")) return false
        if (name.equals("srcdoc", ignoreCase = true)) return false
        val first = name.first()
        if (!(first in 'a'..'z' || first in 'A'..'Z')) return false
        return name.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == ':' || it == '.' }
    }

    private fun StringBuilder.appendAttribute(name: String, value: String) {
        append(' ')
        append(name)
        append("=\"")
        append(escapeAttribute(value))
        append('"')
    }

    private fun escapeText(raw: String): String = buildString(raw.length) {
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

    private fun escapeAttribute(raw: String): String = escapeText(raw)

    private fun escapeJsonLd(raw: String): String = buildString(raw.length) {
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

    private companion object {
        private val ORDERED_ATTRIBUTE_KEYS = setOf(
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

        /** Custom attributes whose value is fetched by the browser and must pass [SafeUrl]. */
        private val URL_ATTRIBUTE_NAMES = setOf(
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
    }
}
