package run.thespot.semantic.ssg

import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticCssGenerator

/**
 * Pure, deterministic critical CSS generator for an [HtmlSemanticNode] tree.
 *
 * Delegates to the shared multiplatform [SemanticCssGenerator] in `:semantic-core` so JVM SSG and
 * WasmJS live DOM-First rendering emit identical, zero-cloaking stylesheets.
 */
object SemanticCssExtractor {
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
        includeCanvasRule: Boolean = true,
        liveDomMode: Boolean = false,
    ): String = SemanticCssGenerator.generate(
        tree = tree,
        rootElementId = rootElementId,
        canvasElementId = canvasElementId,
        pageBackgroundColor = pageBackgroundColor,
        contentMaxWidthPx = contentMaxWidthPx,
        contentPaddingHorizontalPx = contentPaddingHorizontalPx,
        contentPaddingVerticalPx = contentPaddingVerticalPx,
        contentGapPx = contentGapPx,
        positionByBounds = positionByBounds,
        fontFamily = fontFamily,
        fontFaces = fontFaces,
        includeCanvasRule = includeCanvasRule,
        liveDomMode = liveDomMode,
    )

    fun sanitizeCssValue(raw: String?): String? =
        SemanticCssGenerator.sanitizeCssValue(raw)

    fun neutralizeStyleBreakout(css: String): String =
        SemanticCssGenerator.neutralizeStyleBreakout(css)

    internal fun formatPx(value: Float): String =
        SemanticCssGenerator.formatPx(value)
}
