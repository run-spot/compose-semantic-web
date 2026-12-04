package run.thespot.semantic.ssg

import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SafeUrl
import run.thespot.semantic.core.SemanticBounds
import run.thespot.semantic.core.SemanticOverlayMode
import run.thespot.semantic.core.SemanticStyleHint
import run.thespot.semantic.core.walk
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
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
        positionByBounds: Boolean = false,
        fontFamily: String? = null,
        fontFaces: List<SemanticFontFace> = emptyList(),
    ): String {
        val safeRootId = sanitizeCssId(rootElementId, fallback = "semantic-root")
        val safeCanvasId = sanitizeCssId(canvasElementId, fallback = "ComposeTarget")
        val safePageBg = sanitizeCssValue(pageBackgroundColor)
        val safeFontFamily = sanitizeFontFamily(fontFamily)
            ?: "\"Roboto\", system-ui, -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif"

        val frame = if (positionByBounds) computeContentFrame(tree) else null

        val rawCss = buildString {
            for (face in fontFaces) {
                val safeFamily = sanitizeCssValue(face.family) ?: continue
                val safeSrc = SafeUrl.sanitize(face.srcUrl) ?: continue
                val safeFormat = sanitizeCssValue(face.format) ?: "opentype"
                val safeWeight = face.weight.coerceIn(100, 900)
                append("@font-face {\n")
                append("  font-family: \"")
                append(safeFamily)
                append("\";\n")
                append("  src: url(\"")
                append(safeSrc)
                append("\") format(\"")
                append(safeFormat)
                append("\");\n")
                append("  font-weight: ")
                append(safeWeight)
                append(";\n")
                append("  font-style: normal;\n")
                append("  font-display: swap;\n")
                append("}\n")
            }

            append("html, body {\n")
            append("  margin: 0;\n")
            append("  padding: 0;\n")
            append("  font-family: ")
            append(safeFontFamily)
            append(";\n")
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
            if (frame != null) {
                append("  width: ")
                append(formatPx(frame.width))
                append(";\n")
                append("  max-width: 100%;\n")
                append("  height: ")
                append(formatPx(frame.bottom + 28f))
                append(";\n")
                append("  margin: 0 auto;\n")
                append("  padding: 0;\n")
            } else {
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

            if (frame != null) {
                append('#')
                append(safeRootId)
                append(":not([data-semantic-hydrated=\"true\"]) [role=\"switch\"] {\n")
                append("  justify-content: flex-start;\n")
                append("  gap: 8px;\n")
                append("}\n")
                append('#')
                append(safeRootId)
                append(":not([data-semantic-hydrated=\"true\"]) [role=\"switch\"]::before {\n")
                append("  content: \"\";\n")
                append("  width: 38px;\n")
                append("  height: 22px;\n")
                append("  border-radius: 11px;\n")
                append("  flex-shrink: 0;\n")
                append("  background: radial-gradient(circle 8px at 11px 11px, #FFFFFF 98%, transparent 100%), #70737C;\n")
                append("}\n")
                append('#')
                append(safeRootId)
                append(":not([data-semantic-hydrated=\"true\"]) [role=\"switch\"][aria-checked=\"true\"]::before {\n")
                append("  background: radial-gradient(circle 8px at 27px 11px, #FFFFFF 98%, transparent 100%), #0066FF;\n")
                append("}\n")
            }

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

            if (frame != null) {
                emitPositionedRules(
                    node = tree,
                    ancestorLeft = frame.left,
                    ancestorTop = 0f,
                    out = this,
                )
            } else {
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

    private data class ContentFrame(
        val left: Float,
        val width: Float,
        val bottom: Float,
    )

    private fun computeContentFrame(tree: HtmlSemanticNode): ContentFrame? {
        var minLeft = Float.POSITIVE_INFINITY
        var maxRight = Float.NEGATIVE_INFINITY
        var maxBottom = 0f
        for (node in tree.walk()) {
            val b = node.bounds ?: continue
            if (b.isEmpty || !b.isFinite()) continue
            minLeft = min(minLeft, b.left)
            maxRight = max(maxRight, b.left + b.width)
            maxBottom = max(maxBottom, b.top + b.height)
        }
        if (!minLeft.isFinite() || !maxRight.isFinite() || maxRight <= minLeft) return null
        return ContentFrame(
            left = minLeft,
            width = maxRight - minLeft,
            bottom = maxBottom,
        )
    }

    private fun emitPositionedRules(
        node: HtmlSemanticNode,
        ancestorLeft: Float,
        ancestorTop: Float,
        out: StringBuilder,
    ) {
        val spec = node.spec
        val bounds = node.bounds
        var nextLeft = ancestorLeft
        var nextTop = ancestorTop

        if (spec != null && isSafeNodeId(node.id)) {
            val declarations = mutableListOf<Pair<String, String>>()
            val style = spec.style
            val isInput = spec.tag == HtmlTag.Input || spec.tag == HtmlTag.Textarea
            val inputExpandPad = if (isInput) {
                style?.paddingPx?.takeIf { it.isFinite() && it > 0f } ?: 0f
            } else {
                0f
            }
            if (bounds != null && !bounds.isEmpty && bounds.isFinite()) {
                declarations += "position" to "absolute"
                declarations += "left" to formatPx(bounds.left - ancestorLeft - inputExpandPad)
                declarations += "top" to formatPx(bounds.top - ancestorTop - inputExpandPad)
                declarations += "width" to formatPx(bounds.width + inputExpandPad * 2f)
                declarations += "height" to formatPx(bounds.height + inputExpandPad * 2f)
                nextLeft = bounds.left
                nextTop = bounds.top
            }
            if (spec.tag == HtmlTag.Button || spec.tag == HtmlTag.A) {
                declarations += "display" to "flex"
                declarations += "align-items" to "center"
                declarations += "justify-content" to "center"
                declarations += "padding" to "0"
                declarations += "background-color" to "transparent"
            } else if (isInput) {
                declarations += "padding" to if (inputExpandPad > 0f) "0 ${formatPx(inputExpandPad)}" else "0"
                declarations += "outline" to "none"
                declarations += "border" to "none"
                declarations += "background-color" to "transparent"
            } else if (isTextTag(spec.tag) && bounds != null && isSingleLineText(bounds, style)) {
                // Prevent slight JVM-Skia vs browser font-advance differences from wrapping
                // single-line headings/labels onto a second line and colliding with siblings.
                declarations += "white-space" to "nowrap"
            }
            val effectiveStyle = if (isInput && inputExpandPad > 0f && style != null) {
                style.copy(paddingPx = null)
            } else {
                style
            }
            val styleDecls = buildDeclarations(bounds = null, style = effectiveStyle)
            // Later declarations override defaults (e.g. sampled background-color overrides transparent).
            val merged = LinkedHashMap<String, String>(declarations.size + styleDecls.size)
            for ((k, v) in declarations) merged[k] = v
            for ((k, v) in styleDecls) merged[k] = v

            if (merged.isNotEmpty()) {
                out.append("[data-cmp-id=\"")
                out.append(node.id)
                out.append("\"] {\n")
                for ((property, value) in merged) {
                    out.append("  ")
                    out.append(property)
                    out.append(": ")
                    out.append(value)
                    out.append(";\n")
                }
                out.append("}\n")
            }
        }

        for (child in node.children) {
            emitPositionedRules(child, nextLeft, nextTop, out)
        }
    }

    private fun isTextTag(tag: HtmlTag): Boolean = when (tag) {
        HtmlTag.H1,
        HtmlTag.H2,
        HtmlTag.H3,
        HtmlTag.H4,
        HtmlTag.H5,
        HtmlTag.H6,
        HtmlTag.P,
        HtmlTag.Span,
        -> true

        else -> false
    }

    private fun isSingleLineText(bounds: SemanticBounds, style: SemanticStyleHint?): Boolean {
        if (bounds.height <= 0f || !bounds.height.isFinite()) return false
        val lineHeight = style?.lineHeightPx?.takeIf { it.isFinite() && it > 0f }
            ?: style?.fontSizePx?.takeIf { it.isFinite() && it > 0f }?.times(1.35f)
            ?: return false
        return bounds.height <= lineHeight * 1.45f
    }

    private fun sanitizeFontFamily(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        for (ch in trimmed) {
            if (ch.code < 0x20 || ch.code == 0x7F || ch == '{' || ch == '}' || ch == ';' || ch == '<' || ch == '>') {
                return null
            }
        }
        if (DANGEROUS_CSS_PATTERN.containsMatchIn(trimmed)) return null
        return trimmed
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
