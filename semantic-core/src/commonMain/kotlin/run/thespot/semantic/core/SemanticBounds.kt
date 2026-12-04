package run.thespot.semantic.core

import androidx.compose.runtime.Immutable

/**
 * Axis-aligned bounding rectangle of a semantic node in CSS pixels relative to the viewport or
 * scene root.
 *
 * Captured automatically from Compose layout coordinates (via `LayoutAwareModifierNode.onPlaced` in
 * live apps or `SemanticsNode.boundsInRoot` during headless SSG) so critical CSS generation and
 * coordinate-synced browser overlays can align DOM elements directly with Compose visuals.
 */
@Immutable
data class SemanticBounds(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    /** Right edge (`left + width`) in CSS pixels. */
    val right: Float get() = left + width

    /** Bottom edge (`top + height`) in CSS pixels. */
    val bottom: Float get() = top + height

    /** True when either dimension is zero or negative. */
    val isEmpty: Boolean get() = width <= 0f || height <= 0f

    /** Returns true when this rectangle matches [other] within [epsilon] pixels on every edge. */
    fun approximatelyEquals(other: SemanticBounds?, epsilon: Float = 0.5f): Boolean {
        if (other == null) return false
        return kotlin.math.abs(left - other.left) <= epsilon &&
            kotlin.math.abs(top - other.top) <= epsilon &&
            kotlin.math.abs(width - other.width) <= epsilon &&
            kotlin.math.abs(height - other.height) <= epsilon
    }
}

/**
 * Controls how a hydrated DOM element participates in coordinate-synced browser overlays above the
 * Compose canvas.
 */
enum class SemanticOverlayMode {
    /** Automatically selects behavior from the element tag (`Input`/`Textarea` interactive, links/buttons focusable). */
    Auto,

    /** Positions transparent selectable text directly over canvas glyphs to enable `Ctrl+F` and copy/paste. */
    TransparentText,

    /** Mounts a live native interactive control (such as `<input>` or `<textarea>`) synced with Compose state. */
    InteractiveInput,

    /** Keeps the element in the accessible DOM tree while passing pointer events through to the canvas. */
    PointerPassThrough,
}

/**
 * Pure-Kotlin visual style hints attached to a semantic node for FOUC-free critical CSS generation
 * during SSG/SSR and consistent styling before WebAssembly boots.
 *
 * All values are plain primitives and validated CSS tokens so `:semantic-core` stays free of
 * platform or DOM types.
 */
@Immutable
data class SemanticStyleHint(
    val fontSizePx: Float? = null,
    val fontWeight: Int? = null,
    val lineHeightPx: Float? = null,
    val color: String? = null,
    val backgroundColor: String? = null,
    val borderColor: String? = null,
    val bottomBorderColor: String? = null,
    val paddingPx: Float? = null,
    val paddingHorizontalPx: Float? = null,
    val paddingVerticalPx: Float? = null,
    val borderRadiusPx: Float? = null,
    val textAlign: String? = null,
    val display: String? = null,
    val flexDirection: String? = null,
    val gapPx: Float? = null,
    val heightPx: Float? = null,
    val fullWidth: Boolean = false,
    val overlayMode: SemanticOverlayMode = SemanticOverlayMode.Auto,
)

/**
 * Safe `@font-face` declaration shared between build-time SSG and live DOM-First rendering so
 * static HTML and hydrated WebAssembly render with identical bundled fonts without CDN fetches.
 */
@Immutable
data class SemanticFontFace(
    val family: String,
    val srcUrl: String,
    val weight: Int = 400,
    val format: String = "opentype",
)
