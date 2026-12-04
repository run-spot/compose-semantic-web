package run.thespot.semantic.ssg

import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticBounds
import run.thespot.semantic.core.SemanticOverlayMode
import run.thespot.semantic.core.SemanticStyleHint
import run.thespot.semantic.core.walk
import kotlin.math.abs
import kotlin.math.round

/**
 * Pure, deterministic critical CSS generator for an [HtmlSemanticNode] tree.
 *
 * Emits:
 * 1. Base layout rules that keep `#semantic-root` visible in normal document flow alongside the
 *    Wasm `<canvas>` mount element (strictly zero-cloaking: never `display: none`,
 *    `visibility: hidden`, or `aria-hidden`).
 * 2. Per-node `[data-cmp-id="..."]` rules derived from [HtmlSemanticNode.bounds] and
 *    [run.thespot.semantic.core.HtmlSemanticSpec.style] (`SemanticStyleHint`), with strict CSS
 *    value sanitization and locale-independent pixel formatting.
 */
object SemanticCssExtractor {
    private val DANGEROUS_CSS_PATTERN = Regex(
        pattern = """url\s*\(|expression\s*\(|@import|@charset|@namespace|javascript:|vbscript:|-moz-binding|behavior:""",
        option = RegexOption.IGNORE_CASE,
    )

    private val ALLOWED_TEXT_ALIGN = setOf(
        "left",
        "right",
        "center",
        "justify",
        "start",
        "end",
        "match-parent",
    )

    private val ALLOWED_DISPLAY = setOf(
        "block",
        "inline",
        "inline-block",
        "flex",
        "inline-flex",
        "grid",
    )

    private val ALLOWED_FLEX_DIRECTION = setOf(
        "row",
        "column",
        "row-reverse",
        "column-reverse",
    )

    /**
     * Generates deterministic critical CSS for [tree] with base rules targeting [rootElementId]
     * and [canvasElementId].
     *
     * The returned stylesheet is pure, locale-independent, and neutralized against `</style>`
     * breakouts so it can be embedded directly inside an HTML `<style>` element.
     */
    fun extract(
        tree: HtmlSemanticNode,
        rootElementId: String = "semantic-root",
        canvasElementId: String = "ComposeTarget",
        pageBackgroundColor: String? = null,
        contentMaxWidthPx: Float? = null,
        contentPaddingHorizontalPx: Float? = null,
        contentPaddingVerticalPx: Float? = null,
        contentGapPx: Float? = null,
    ): String {
        val safeRootId = sanitizeCssId(rootElementId, fallback = "semantic-root")
        val safeCanvasId = sanitizeCssId(canvasElementId, fallback = "ComposeTarget")
        val safePageBg = sanitizeCssValue(pageBackgroundColor)

        val rawCss = buildString {
            append("html, body {\n")
            append("  margin: 0;\n")
            append("  padding: 0;\n")
            append("  font-family: \"Roboto\", system-ui, -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif;\n")
            append("  -webkit-font-smoothing: antialiased;\n")
            append("  font-synthesis: none;\n")
            if (safePageBg != null) {
                append("  background-color: ")
                append(safePageBg)
                append(";\n")
            }
            append("}\n")

            append('#')
            append(safeRootId)
            append(" {\n")
            append("  position: relative;\n")
            append("  z-index: 1;\n")
            append("  box-sizing: border-box;\n")
            if (contentMaxWidthPx != null && contentMaxWidthPx.isFinite() && contentMaxWidthPx > 0f) {
                append("  max-width: ")
                append(formatPx(contentMaxWidthPx))
                append(";\n")
                append("  margin: 0 auto;\n")
            }
            if (contentPaddingVerticalPx != null && contentPaddingVerticalPx.isFinite() && contentPaddingVerticalPx >= 0f ||
                contentPaddingHorizontalPx != null && contentPaddingHorizontalPx.isFinite() && contentPaddingHorizontalPx >= 0f
            ) {
                val pv = formatPx((contentPaddingVerticalPx ?: 0f).coerceAtLeast(0f))
                val ph = formatPx((contentPaddingHorizontalPx ?: 0f).coerceAtLeast(0f))
                append("  padding: ")
                append(pv)
                append(' ')
                append(ph)
                append(";\n")
            }
            if (contentGapPx != null && contentGapPx.isFinite() && contentGapPx >= 0f) {
                append("  display: flex;\n")
                append("  flex-direction: column;\n")
                append("  gap: ")
                append(formatPx(contentGapPx))
                append(";\n")
            }
            append("}\n")

            append('#')
            append(safeRootId)
            append(" [data-cmp-id] {\n")
            append("  box-sizing: border-box;\n")
            append("}\n")

            append('#')
            append(safeRootId)
            append(" h1, #")
            append(safeRootId)
            append(" h2, #")
            append(safeRootId)
            append(" h3, #")
            append(safeRootId)
            append(" h4, #")
            append(safeRootId)
            append(" h5, #")
            append(safeRootId)
            append(" h6, #")
            append(safeRootId)
            append(" p, #")
            append(safeRootId)
            append(" ul, #")
            append(safeRootId)
            append(" ol {\n")
            append("  margin: 0;\n")
            append("  padding: 0;\n")
            append("}\n")

            append('#')
            append(safeRootId)
            append(" ul, #")
            append(safeRootId)
            append(" ol {\n")
            append("  list-style: none;\n")
            append("}\n")

            append('#')
            append(safeRootId)
            append(" a {\n")
            append("  text-decoration: none;\n")
            append("  align-items: center;\n")
            append("  justify-content: center;\n")
            append("  white-space: nowrap;\n")
            append("}\n")

            append('#')
            append(safeRootId)
            append(" button {\n")
            append("  border: none;\n")
            append("  font-family: inherit;\n")
            append("  cursor: pointer;\n")
            append("  align-self: flex-start;\n")
            append("  display: inline-flex;\n")
            append("  align-items: center;\n")
            append("  justify-content: center;\n")
            append("  white-space: nowrap;\n")
            append("}\n")

            append('#')
            append(safeRootId)
            append(" input, #")
            append(safeRootId)
            append(" textarea {\n")
            append("  font-family: inherit;\n")
            append("}\n")

            append('#')
            append(safeCanvasId)
            append(" {\n")
            append("  position: fixed;\n")
            append("  inset: 0;\n")
            append("  width: 100%;\n")
            append("  height: 100%;\n")
            append("  z-index: 0;\n")
            append("  pointer-events: auto;\n")
            append("}\n")

            for (node in tree.walk()) {
                val spec = node.spec ?: continue
                if (!isSafeNodeId(node.id)) continue

                val declarations = buildDeclarations(node.bounds, spec.style)
                if (declarations.isEmpty()) continue

                append("[data-cmp-id=\"")
                append(node.id)
                append("\"] {\n")
                for ((property, value) in declarations) {
                    append("  ")
                    append(property)
                    append(": ")
                    append(value)
                    append(";\n")
                }
                append("}\n")
            }
        }

        return neutralizeStyleBreakout(rawCss)
    }

    /**
     * Validates and trims a CSS property value token, returning `null` if it contains characters or
     * directives that could inject CSS rules, load external resources, or break out of `<style>`.
     *
     * Rejects `{`, `}`, `;`, `<`, `>`, `\`, quotes, backticks, CSS comment delimiters (`/*`, `*/`),
     * `url(`, `expression(`, `@import`, script schemes, and ASCII/ISO control characters.
     */
    fun sanitizeCssValue(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        for (ch in trimmed) {
            if (ch.code < 0x20 || ch.code == 0x7F || ch.isISOControl()) return null
            when (ch) {
                '{', '}', ';', '<', '>', '\\', '"', '\'', '`' -> return null
            }
        }

        if (trimmed.contains("/*") || trimmed.contains("*/")) return null
        if (DANGEROUS_CSS_PATTERN.containsMatchIn(trimmed)) return null

        return trimmed
    }

    /**
     * Neutralizes any `</` sequence (such as `</style>` in any casing) so an embedded stylesheet
     * can never close its enclosing HTML `<style>` element prematurely.
     */
    fun neutralizeStyleBreakout(css: String): String =
        css.replace("</", "<\\/")

    /**
     * Formats a finite CSS pixel measurement deterministically without depending on the JVM
     * default [java.util.Locale]: emits whole numbers without a decimal point (`16px`) and
     * fractional values rounded to one decimal place (`16.5px`).
     */
    internal fun formatPx(value: Float): String {
        val normalized = if (value == 0f) 0f else value
        val tenths = round(normalized.toDouble() * 10.0).toLong()
        if (tenths == 0L) return "0px"
        val negative = tenths < 0L
        val absTenths = abs(tenths)
        val whole = absTenths / 10L
        val frac = absTenths % 10L
        val sign = if (negative) "-" else ""
        return if (frac == 0L) {
            "${sign}${whole}px"
        } else {
            "${sign}${whole}.${frac}px"
        }
    }

    private fun buildDeclarations(
        bounds: SemanticBounds?,
        style: SemanticStyleHint?,
    ): List<Pair<String, String>> {
        val declarations = mutableListOf<Pair<String, String>>()

        if (bounds != null && !bounds.isEmpty && bounds.isFinite()) {
            declarations += "--cmp-left" to formatPx(bounds.left)
            declarations += "--cmp-top" to formatPx(bounds.top)
            declarations += "--cmp-width" to formatPx(bounds.width)
            declarations += "--cmp-height" to formatPx(bounds.height)
            declarations += "min-height" to formatPx(bounds.height)
        }

        if (style != null) {
            val fontSize = style.fontSizePx
            if (fontSize != null && fontSize.isFinite() && fontSize > 0f) {
                declarations += "font-size" to formatPx(fontSize)
            }

            val fontWeight = style.fontWeight
            if (fontWeight != null && fontWeight in 1..1000) {
                declarations += "font-weight" to fontWeight.toString()
            }

            val lineHeight = style.lineHeightPx
            if (lineHeight != null && lineHeight.isFinite() && lineHeight > 0f) {
                declarations += "line-height" to formatPx(lineHeight)
            }

            sanitizeCssValue(style.color)?.let { safeColor ->
                declarations += "color" to safeColor
            }

            sanitizeCssValue(style.backgroundColor)?.let { safeBg ->
                declarations += "background-color" to safeBg
            }

            sanitizeCssValue(style.borderColor)?.let { safeBorder ->
                // Inset shadow matches Compose's Modifier.border(1.dp) without altering inner box geometry.
                declarations += "border" to "none"
                declarations += "box-shadow" to "inset 0 0 0 1px $safeBorder"
            }

            val padding = style.paddingPx
            val padH = style.paddingHorizontalPx
            val padV = style.paddingVerticalPx
            if (padH != null || padV != null) {
                val v = formatPx((padV ?: padding ?: 0f).takeIf { it.isFinite() && it >= 0f } ?: 0f)
                val h = formatPx((padH ?: padding ?: 0f).takeIf { it.isFinite() && it >= 0f } ?: 0f)
                declarations += "padding" to "$v $h"
            } else if (padding != null && padding.isFinite() && padding >= 0f) {
                declarations += "padding" to formatPx(padding)
            }

            val borderRadius = style.borderRadiusPx
            if (borderRadius != null && borderRadius.isFinite() && borderRadius >= 0f) {
                declarations += "border-radius" to formatPx(borderRadius)
            }

            sanitizeTextAlign(style.textAlign)?.let { safeAlign ->
                declarations += "text-align" to safeAlign
            }

            sanitizeCssValue(style.display)?.lowercase()?.takeIf { it in ALLOWED_DISPLAY }?.let { safeDisplay ->
                declarations += "display" to safeDisplay
            }

            sanitizeCssValue(style.flexDirection)?.lowercase()?.takeIf { it in ALLOWED_FLEX_DIRECTION }?.let { safeDir ->
                declarations += "flex-direction" to safeDir
            }

            val gap = style.gapPx
            if (gap != null && gap.isFinite() && gap >= 0f) {
                declarations += "gap" to formatPx(gap)
            }

            if (style.fullWidth) {
                declarations += "width" to "100%"
            }

            val height = style.heightPx
            if (height != null && height.isFinite() && height > 0f) {
                declarations += "height" to formatPx(height)
            }

            when (style.overlayMode) {
                SemanticOverlayMode.PointerPassThrough -> {
                    declarations += "pointer-events" to "none"
                }

                SemanticOverlayMode.InteractiveInput -> {
                    declarations += "pointer-events" to "auto"
                }

                SemanticOverlayMode.TransparentText -> {
                    declarations += "user-select" to "text"
                }

                SemanticOverlayMode.Auto -> Unit
            }
        }

        return declarations
    }

    private fun sanitizeTextAlign(raw: String?): String? {
        val cleaned = sanitizeCssValue(raw)?.lowercase() ?: return null
        return cleaned.takeIf { it in ALLOWED_TEXT_ALIGN }
    }

    private fun SemanticBounds.isFinite(): Boolean =
        left.isFinite() && top.isFinite() && width.isFinite() && height.isFinite()

    private fun isSafeNodeId(id: String): Boolean =
        id.isNotEmpty() && id.all { ch ->
            ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-'
        }

    private fun sanitizeCssId(raw: String, fallback: String): String {
        val filtered = buildString(raw.length) {
            for (ch in raw.trim()) {
                if (ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_' || ch == '-') {
                    append(ch)
                }
            }
        }
        return filtered.takeIf { it.isNotEmpty() } ?: fallback
    }
}
