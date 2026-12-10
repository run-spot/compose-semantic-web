package run.thespot.semantic.ssg

import run.thespot.semantic.core.HtmlSemanticAttributes
import run.thespot.semantic.core.HtmlSemanticDomChild
import run.thespot.semantic.core.HtmlSemanticDomModel
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HeadLink
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SafeUrl
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.openGraph

/**
 * Backwards-compatible typealias to [run.thespot.semantic.core.SemanticFontFace].
 */
typealias SemanticFontFace = run.thespot.semantic.core.SemanticFontFace

/**
 * Configuration controlling the HTML document shell emitted by [SemanticHtmlRenderer].
 *
 * @property lang BCP 47 language tag placed on the root `<html>` element.
 * @property rootElementId DOM `id` of the container wrapping the semantic HTML tree.
 * @property canvasElementId DOM `id` of the Compose Wasm `<canvas>` mount element.
 * @property scriptSrc Module script URL for the client hydration bundle.
 * @property includeHydrationScript Whether to emit the `<script type="module">` hydration tag.
 * @property includeCriticalCss Whether to inline deterministic critical CSS extracted by
 *   [SemanticCssExtractor] inside `<head>` (`<style id="semantic-critical-css">`). Defaults to
 *   `false` to keep minimal static output unchanged unless opted in.
 * @property positionByBounds When `true`, positions 0ms SSG elements at their exact measured
 *   Compose coordinates (`position: absolute; left; top; width; height`) relative to the centered
 *   content frame so arbitrary third-party design systems (Montage KMP, Material 3, etc.) render
 *   without unstyled HTML stacking jumps before Wasm loads.
 * @property fontFamily Optional CSS `font-family` stack for `html, body`.
 * @property fontFaces Optional safe `@font-face` rules emitted at the top of critical CSS.
 * @property iconLinks Site-wide `<link>` elements emitted after `rel="canonical"` (favicons,
 *   `apple-touch-icon`, preloads). Hrefs are sanitized with [SafeUrl].
 */
data class HtmlRenderOptions(
    val lang: String = "en",
    val rootElementId: String = "semantic-root",
    val canvasElementId: String = "ComposeTarget",
    val scriptSrc: String = "/app.js",
    val includeHydrationScript: Boolean = true,
    val includeCriticalCss: Boolean = false,
    val fontStylesheetUrl: String? = null,
    val pageBackgroundColor: String? = null,
    val contentMaxWidthPx: Float? = null,
    val contentPaddingHorizontalPx: Float? = null,
    val contentPaddingVerticalPx: Float? = null,
    val contentGapPx: Float? = null,
    val extractionPolicy: SemanticExtractionPolicy = SemanticExtractionPolicy.ExplicitOnly,
    val positionByBounds: Boolean = false,
    val fontFamily: String? = null,
    val fontFaces: List<SemanticFontFace> = emptyList(),
    val includeCanvasMount: Boolean = true,
    val iconLinks: List<HeadLink> = emptyList(),
)

/**
 * Deterministic, pure serializer that renders an [HtmlSemanticNode] tree and [PageMetadata] into a
 * complete HTML5 document.
 */
class SemanticHtmlRenderer(
    private val options: HtmlRenderOptions = HtmlRenderOptions(),
) {
    private val headlessComposition = HeadlessSemanticComposition(
        extractionPolicy = options.extractionPolicy,
    )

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

        for (link in options.iconLinks) {
            val rel = link.rel.trim()
            val href = SafeUrl.sanitize(link.href)
            if (rel.isEmpty() || href == null) continue
            append("  <link rel=\"")
            append(escapeAttribute(rel))
            append("\" href=\"")
            append(escapeAttribute(href))
            append('"')
            val type = link.type?.takeIf { it.isNotBlank() }
            if (type != null) {
                append(" type=\"")
                append(escapeAttribute(type))
                append('"')
            }
            val sizes = link.sizes?.takeIf { it.isNotBlank() }
            if (sizes != null) {
                append(" sizes=\"")
                append(escapeAttribute(sizes))
                append('"')
            }
            append(">\n")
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

        val safeFontStylesheet = SafeUrl.sanitize(options.fontStylesheetUrl)
        if (safeFontStylesheet != null) {
            append("  <link rel=\"stylesheet\" href=\"")
            append(escapeAttribute(safeFontStylesheet))
            append("\">\n")
        }

        if (options.includeCriticalCss) {
            val criticalCss = SemanticCssExtractor.extract(
                tree = tree,
                rootElementId = options.rootElementId,
                canvasElementId = options.canvasElementId,
                pageBackgroundColor = options.pageBackgroundColor,
                contentMaxWidthPx = options.contentMaxWidthPx,
                contentPaddingHorizontalPx = options.contentPaddingHorizontalPx,
                contentPaddingVerticalPx = options.contentPaddingVerticalPx,
                contentGapPx = options.contentGapPx,
                positionByBounds = options.positionByBounds,
                fontFamily = options.fontFamily,
                fontFaces = options.fontFaces,
                includeCanvasRule = options.includeCanvasMount,
                liveDomMode = !options.includeCanvasMount,
            )
            if (criticalCss.isNotBlank()) {
                append("  <style id=\"semantic-critical-css\">\n")
                for (line in criticalCss.trimEnd('\n').lineSequence()) {
                    if (line.isNotEmpty()) {
                        append("    ")
                        append(line)
                    }
                    append('\n')
                }
                append("  </style>\n")
            }
        }

        append("</head>\n")
        append("<body>\n")
        append("  <div id=\"")
        append(escapeAttribute(options.rootElementId))
        append("\">\n")

        renderNode(node = tree, depth = 2)

        append("  </div>\n")
        if (options.includeCanvasMount) {
            append("  <canvas id=\"")
            append(escapeAttribute(options.canvasElementId))
            append("\"></canvas>\n")
        }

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
            for (child in HtmlSemanticDomModel.childrenOf(node)) {
                renderChild(child, depth)
            }
            return
        }

        val indent = "  ".repeat(depth)
        val tagName = spec.tag.htmlName
        val attributes = formatAttributes(node)

        if (spec.tag.isVoid) {
            append(indent)
            append('<')
            append(tagName)
            append(attributes)
            append(">\n")
            return
        }

        val children = HtmlSemanticDomModel.childrenOf(node)
        val hasElementChildren = children.any { it is HtmlSemanticDomChild.Element }
        if (!hasElementChildren) {
            append(indent)
            append('<')
            append(tagName)
            append(attributes)
            append('>')
            for (child in children) {
                if (child is HtmlSemanticDomChild.Text) {
                    append(escapeText(child.value))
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
        append(attributes)
        append(">\n")

        for (child in children) {
            renderChild(child, depth + 1)
        }

        append(indent)
        append("</")
        append(tagName)
        append(">\n")
    }

    private fun StringBuilder.renderChild(child: HtmlSemanticDomChild, depth: Int) {
        when (child) {
            is HtmlSemanticDomChild.Text -> {
                append("  ".repeat(depth))
                append(escapeText(child.value))
                append('\n')
            }

            is HtmlSemanticDomChild.Element -> {
                renderNode(child.node, depth)
            }
        }
    }

    private fun formatAttributes(node: HtmlSemanticNode): String = buildString {
        for ((name, value) in HtmlSemanticAttributes.of(node)) {
            appendAttribute(name, value)
        }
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
}
