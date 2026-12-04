package run.thespot.semantic.dom.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import run.thespot.semantic.dom.DomModifier
import kotlin.math.roundToInt

/**
 * Standard Compose `Modifier` alias backed directly by [DomModifier] for zero-overhead DOM-first
 * composition.
 */
typealias Modifier = DomModifier

/** Rounded corner shape mirroring Compose Foundation's `RoundedCornerShape`. */
@Immutable
data class RoundedCornerShape(val radius: Dp)

/** Pill / circular corner shape (`border-radius: 9999px`). */
val CircleShape: RoundedCornerShape = RoundedCornerShape(9999.dp)

/**
 * Main-axis layout arrangement mirroring `androidx.compose.foundation.layout.Arrangement`.
 */
object Arrangement {
    /** Arrangement for horizontal containers (`Row`). */
    @ConsistentCopyVisibility
    @Immutable
    data class Horizontal internal constructor(
        internal val justifyContent: String? = null,
        internal val spacingPx: Int? = null,
    )

    /** Arrangement for vertical containers (`Column`). */
    @ConsistentCopyVisibility
    @Immutable
    data class Vertical internal constructor(
        internal val justifyContent: String? = null,
        internal val spacingPx: Int? = null,
    )

    /** Arrangement usable for both `Row` and `Column` (e.g. `Arrangement.spacedBy(12.dp)`). */
    @ConsistentCopyVisibility
    @Immutable
    data class HorizontalOrVertical internal constructor(
        internal val justifyContent: String? = null,
        internal val spacingPx: Int? = null,
    ) {
        internal fun toHorizontal(): Horizontal = Horizontal(justifyContent, spacingPx)
        internal fun toVertical(): Vertical = Vertical(justifyContent, spacingPx)
    }

    val Start: Horizontal = Horizontal(justifyContent = "flex-start")
    val End: Horizontal = Horizontal(justifyContent = "flex-end")
    val Top: Vertical = Vertical(justifyContent = "flex-start")
    val Bottom: Vertical = Vertical(justifyContent = "flex-end")
    val Center: HorizontalOrVertical = HorizontalOrVertical(justifyContent = "center")
    val SpaceBetween: HorizontalOrVertical = HorizontalOrVertical(justifyContent = "space-between")
    val SpaceAround: HorizontalOrVertical = HorizontalOrVertical(justifyContent = "space-around")
    val SpaceEvenly: HorizontalOrVertical = HorizontalOrVertical(justifyContent = "space-evenly")

    /** Spaces children evenly by [space] along the main axis. */
    fun spacedBy(space: Dp): HorizontalOrVertical =
        HorizontalOrVertical(spacingPx = space.toRoundedPx().coerceAtLeast(0))

    /** Spaces children by [space] with explicit main-axis [justifyContent] (e.g. `SpaceBetween`). */
    fun spacedBy(space: Dp, alignment: HorizontalOrVertical): HorizontalOrVertical =
        HorizontalOrVertical(
            justifyContent = alignment.justifyContent,
            spacingPx = space.toRoundedPx().coerceAtLeast(0),
        )
}

/**
 * Cross-axis and box alignment mirroring `androidx.compose.ui.Alignment`.
 */
object Alignment {
    @ConsistentCopyVisibility
    @Immutable
    data class Horizontal internal constructor(internal val cssValue: String)

    @ConsistentCopyVisibility
    @Immutable
    data class Vertical internal constructor(internal val cssValue: String)

    @ConsistentCopyVisibility
    @Immutable
    data class BoxAlignment internal constructor(
        internal val alignItems: String,
        internal val justifyContent: String,
    )

    val Start: Horizontal = Horizontal("flex-start")
    val CenterHorizontally: Horizontal = Horizontal("center")
    val End: Horizontal = Horizontal("flex-end")
    val Stretch: Horizontal = Horizontal("stretch")

    val Top: Vertical = Vertical("flex-start")
    val CenterVertically: Vertical = Vertical("center")
    val Bottom: Vertical = Vertical("flex-end")

    val TopStart: BoxAlignment = BoxAlignment(alignItems = "flex-start", justifyContent = "flex-start")
    val CenterStart: BoxAlignment = BoxAlignment(alignItems = "flex-start", justifyContent = "center")
    val Center: BoxAlignment = BoxAlignment(alignItems = "center", justifyContent = "center")
}

// ---------------------------------------------------------------------------
// Standard Compose-idiomatic Modifier extensions (zero raw CSS strings)
// ---------------------------------------------------------------------------

/** Applies uniform padding on all four sides. */
fun Modifier.padding(all: Dp): Modifier = padding(all.toRoundedPx())

/** Applies symmetric horizontal and vertical padding. */
fun Modifier.padding(horizontal: Dp = 0.dp, vertical: Dp = 0.dp): Modifier =
    padding(verticalPx = vertical.toRoundedPx(), horizontalPx = horizontal.toRoundedPx())

/** Applies individual start, top, end, and bottom padding. */
fun Modifier.padding(
    start: Dp = 0.dp,
    top: Dp = 0.dp,
    end: Dp = 0.dp,
    bottom: Dp = 0.dp,
): Modifier = padding(
    topPx = top.toRoundedPx(),
    rightPx = end.toRoundedPx(),
    bottomPx = bottom.toRoundedPx(),
    leftPx = start.toRoundedPx(),
)

/** Fills the background with [color] and optional [shape] corner radius. */
fun Modifier.background(
    color: Color,
    shape: RoundedCornerShape? = null,
): Modifier {
    val withBg = background(color.toCssColor())
    return if (shape != null) withBg.clip(shape) else withBg
}

/** Adds a solid border of [width] and [color] with optional [shape] corner radius. */
fun Modifier.border(
    width: Dp,
    color: Color,
    shape: RoundedCornerShape? = null,
): Modifier {
    val withBorder = border(widthPx = width.toRoundedPx(), color = color.toCssColor())
    return if (shape != null) withBorder.clip(shape) else withBorder
}

/** Adds a top accent border (useful for KPI cards and dividers). */
fun Modifier.borderTop(width: Dp, color: Color): Modifier =
    style("border-top", "${width.toRoundedPx().coerceAtLeast(0)}px solid ${color.toCssColor()}")

/** Adds a bottom divider border. */
fun Modifier.borderBottom(width: Dp, color: Color): Modifier =
    style("border-bottom", "${width.toRoundedPx().coerceAtLeast(0)}px solid ${color.toCssColor()}")

/** Clips the element's corners to [shape]. */
fun Modifier.clip(shape: RoundedCornerShape): Modifier =
    cornerRadiusPx(shape.radius.toRoundedPx())

/** Sets an explicit CSS width from [Dp]. */
fun Modifier.width(width: Dp): Modifier = widthPx(width.toRoundedPx())

/** Sets an explicit CSS height from [Dp]. */
fun Modifier.height(height: Dp): Modifier = heightPx(height.toRoundedPx())

/** Sets both width and height from [Dp]. */
fun Modifier.size(width: Dp, height: Dp): Modifier =
    width(width).height(height)

/** Constrains minimum and/or maximum width. */
fun Modifier.widthIn(min: Dp = Dp.Unspecified, max: Dp = Dp.Unspecified): Modifier {
    var result = this
    if (min.isSpecified) {
        result = result.style("min-width", "${min.toRoundedPx().coerceAtLeast(0)}px")
    }
    if (max.isSpecified) {
        result = result.style("max-width", "${max.toRoundedPx().coerceAtLeast(0)}px")
    }
    return result
}

/** Assigns flex growth weight inside a `Row` or `Column`, overriding any default `width: 100%`. */
fun Modifier.weight(weight: Float): Modifier =
    flexGrow(weight).style("flex-basis", "0").style("width", "auto")

/** Adds a soft elevation drop shadow. */
fun Modifier.shadow(
    elevation: Dp,
    color: Color = Color(0x1F0F172A),
): Modifier {
    val px = elevation.toRoundedPx().coerceAtLeast(0)
    if (px == 0) return this
    val yOffset = (px * 0.6f).roundToInt().coerceAtLeast(1)
    val blur = (px * 2.2f).roundToInt().coerceAtLeast(2)
    return style("box-shadow", "0 ${yOffset}px ${blur}px ${color.toCssColor()}")
}

/** Sets element opacity (`0f..1f`). */
fun Modifier.alpha(alpha: Float): Modifier {
    val clamped = alpha.coerceIn(0f, 1f)
    val rounded = (clamped * 100f).roundToInt() / 100.0
    return style("opacity", rounded.toString())
}

/** Centers a width-constrained block horizontally (`margin: 0 auto`). */
fun Modifier.centerHorizontally(): Modifier = style("margin", "0 auto")

/** Aligns a single child to the start of its flex cross-axis. */
fun Modifier.alignSelfStart(): Modifier = style("align-self", "flex-start")

/**
 * Attaches semantic metadata (`key`, `role`, `contentDescription`) to any DOM-first composable so
 * accessibility and deterministic `data-cmp-id` paths stay first-class in shared `commonMain` code.
 */
fun Modifier.semantics(
    key: String? = null,
    role: String? = null,
    contentDescription: String? = null,
): Modifier {
    var result = this
    if (!key.isNullOrBlank()) result = result.key(key)
    if (!role.isNullOrBlank()) result = result.role(role)
    if (!contentDescription.isNullOrBlank()) result = result.ariaLabel(contentDescription)
    return result
}

// ---------------------------------------------------------------------------
// Internal unit & color conversion helpers
// ---------------------------------------------------------------------------

internal fun Dp.toRoundedPx(): Int = value.roundToInt()

internal fun TextUnit.toRoundedPx(): Int = value.roundToInt()

internal fun Color.toCssColor(): String {
    if (this == Color.Transparent) return "transparent"
    val r = (red * 255f).roundToInt().coerceIn(0, 255)
    val g = (green * 255f).roundToInt().coerceIn(0, 255)
    val b = (blue * 255f).roundToInt().coerceIn(0, 255)
    val a = alpha.coerceIn(0f, 1f)
    if (a >= 0.999f) {
        return "#${hex2(r)}${hex2(g)}${hex2(b)}"
    }
    val alphaStr = ((a * 100f).roundToInt() / 100.0).toString()
    return "rgba($r, $g, $b, $alphaStr)"
}

private fun hex2(value: Int): String = value.toString(16).uppercase().padStart(2, '0')
