package run.thespot.semantic.ssg

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import run.thespot.semantic.core.FoundationSemanticsMapper
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SemanticStyleHint
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Samples visual surface styles (`backgroundColor`, `borderColor`, `borderRadiusPx`) directly from
 * the Skia [Image] already rendered by [HeadlessSemanticComposition] during build-time SSG.
 *
 * Because this operates purely on Compose's rendered pixel output and layout bounds, it works
 * identically across any third-party design system (Montage KMP, Material 3, Compose Foundation,
 * or custom kits) without requiring hand-authored `SemanticStyleHint` annotations or CSS.
 */
internal object SkiaSurfaceStyleSampler {
    private val SURFACE_TAGS = setOf(
        HtmlTag.Header,
        HtmlTag.Section,
        HtmlTag.Article,
        HtmlTag.Aside,
        HtmlTag.Button,
        HtmlTag.A,
        HtmlTag.Input,
        HtmlTag.Textarea,
    )

    private val NON_SURFACE_ROLES = setOf("switch", "checkbox", "radio", "tab")

    private val SNAP_RADII = intArrayOf(0, 4, 6, 8, 10, 12, 14, 16, 20, 24)

    fun enrichTree(tree: HtmlSemanticNode, renderedImage: Image): HtmlSemanticNode {
        val bitmap = Bitmap.makeFromImage(renderedImage)
        return try {
            val width = bitmap.width
            val height = bitmap.height
            if (width <= 4 || height <= 4) return tree
            val pageBg = bitmap.getColor(4, 4)
            enrichNode(tree, bitmap, width, height, parentBg = pageBg)
        } finally {
            bitmap.close()
        }
    }

    private fun enrichNode(
        node: HtmlSemanticNode,
        bitmap: Bitmap,
        imgW: Int,
        imgH: Int,
        parentBg: Int,
    ): HtmlSemanticNode {
        val spec = node.spec
        val bounds = node.bounds
        var nextParentBg = parentBg
        var updatedSpec = spec

        if (spec != null && bounds != null && !bounds.isEmpty && spec.tag in SURFACE_TAGS &&
            spec.role !in NON_SURFACE_ROLES
        ) {
            val x0 = bounds.left.roundToInt().coerceIn(0, imgW - 1)
            val y0 = bounds.top.roundToInt().coerceIn(0, imgH - 1)
            val x1 = (bounds.left + bounds.width).roundToInt().coerceIn(x0 + 1, imgW) - 1
            val y1 = (bounds.top + bounds.height).roundToInt().coerceIn(y0 + 1, imgH) - 1
            val boxW = x1 - x0 + 1
            val boxH = y1 - y0 + 1

            if (boxW >= 8 && boxH >= 8) {
                val insetX = min(8, (boxW / 5).coerceAtLeast(2))
                val insetY = min(8, (boxH / 5).coerceAtLeast(2))

                // Sample 4 edge-inset interior points (avoids centered text glyphs).
                val samples = intArrayOf(
                    bitmap.getColor((x0 + insetX).coerceIn(0, imgW - 1), (y0 + insetY).coerceIn(0, imgH - 1)),
                    bitmap.getColor((x1 - insetX).coerceIn(0, imgW - 1), (y0 + insetY).coerceIn(0, imgH - 1)),
                    bitmap.getColor((x0 + insetX).coerceIn(0, imgW - 1), (y1 - insetY).coerceIn(0, imgH - 1)),
                    bitmap.getColor((x1 - insetX).coerceIn(0, imgW - 1), (y1 - insetY).coerceIn(0, imgH - 1)),
                )
                val bgArgb = dominantColor(samples)
                val bgDiffersFromParent = colorDistance(bgArgb, parentBg) >= 8

                // Sample all 4 perimeter midpoints so only true 4-sided borders (cards, inputs,
                // outlined buttons/chips) emit an inset border, not bottom-only tab indicators.
                val midX = ((x0 + x1) / 2).coerceIn(0, imgW - 1)
                val midY = ((y0 + y1) / 2).coerceIn(0, imgH - 1)
                val topBorderArgb = bitmap.getColor(midX, y0)
                val bottomBorderArgb = bitmap.getColor(midX, y1)
                val leftBorderArgb = bitmap.getColor(x0, midY)
                val outsideArgb = bitmap.getColor(midX, (y0 - 2).coerceAtLeast(0))
                val hasFullBorder = colorDistance(topBorderArgb, bgArgb) >= 8 &&
                    colorDistance(topBorderArgb, outsideArgb) >= 6 &&
                    colorDistance(topBorderArgb, bottomBorderArgb) <= 24 &&
                    colorDistance(topBorderArgb, leftBorderArgb) <= 24
                var borderArgb = if (hasFullBorder) topBorderArgb else null
                var expandedPadPx: Float? = null
                var effX0 = x0
                var effY0 = y0
                var effW = boxW
                var effH = boxH
                var effOutsideArgb = outsideArgb

                // Text fields (e.g., Montage WantedTextField, Material OutlinedTextField) often
                // nest BasicTextField inside an outer padded bordered container. Scan outward up
                // to 18px to detect the enclosing field border so 0ms SSG renders the full field.
                if (borderArgb == null && (spec.tag == HtmlTag.Input || spec.tag == HtmlTag.Textarea)) {
                    for (pad in 2..18) {
                        val tx0 = (x0 - pad).coerceAtLeast(0)
                        val ty0 = (y0 - pad).coerceAtLeast(0)
                        val tx1 = (x1 + pad).coerceAtMost(imgW - 1)
                        val ty1 = (y1 + pad).coerceAtMost(imgH - 1)
                        val tb = bitmap.getColor(midX, ty0)
                        val bb = bitmap.getColor(midX, ty1)
                        val lb = bitmap.getColor(tx0, midY)
                        val out = bitmap.getColor(midX, (ty0 - 2).coerceAtLeast(0))
                        val found = colorDistance(tb, bgArgb) >= 8 &&
                            colorDistance(tb, out) >= 6 &&
                            colorDistance(tb, bb) <= 24 &&
                            colorDistance(tb, lb) <= 24
                        if (found) {
                            borderArgb = tb
                            expandedPadPx = pad.toFloat()
                            effX0 = tx0
                            effY0 = ty0
                            effW = tx1 - tx0 + 1
                            effH = ty1 - ty0 + 1
                            effOutsideArgb = out
                            break
                        }
                    }
                }

                // Estimate corner radius along the top-left diagonal when a visible box surface exists.
                val radiusPx = if (bgDiffersFromParent || borderArgb != null) {
                    estimateCornerRadius(bitmap, effX0, effY0, effW, effH, effOutsideArgb, bgArgb, imgW, imgH)
                } else {
                    null
                }

                val sampledHint = SemanticStyleHint(
                    backgroundColor = if (bgDiffersFromParent) argbToHex(bgArgb) else null,
                    borderColor = borderArgb?.let(::argbToHex),
                    paddingPx = expandedPadPx,
                    borderRadiusPx = radiusPx?.takeIf { it > 0f },
                )
                if (sampledHint.backgroundColor != null ||
                    sampledHint.borderColor != null ||
                    sampledHint.borderRadiusPx != null ||
                    sampledHint.paddingPx != null
                ) {
                    updatedSpec = spec.copy(
                        style = FoundationSemanticsMapper.mergeStyleHint(spec.style, sampledHint),
                    )
                }
                if (bgDiffersFromParent) {
                    nextParentBg = bgArgb
                }
            }
        }

        return HtmlSemanticNode(
            spec = updatedSpec,
            text = node.text,
            id = node.id,
            bounds = node.bounds,
        ).also { copy ->
            for (child in node.children) {
                copy.children.add(enrichNode(child, bitmap, imgW, imgH, nextParentBg))
            }
        }
    }

    private fun estimateCornerRadius(
        bitmap: Bitmap,
        x0: Int,
        y0: Int,
        boxW: Int,
        boxH: Int,
        outsideArgb: Int,
        interiorArgb: Int,
        imgW: Int,
        imgH: Int,
    ): Float? {
        val maxDiag = min(14, min(boxW, boxH) / 3)
        var outsideCount = 0
        for (d in 0 until maxDiag) {
            val c = bitmap.getColor((x0 + d).coerceIn(0, imgW - 1), (y0 + d).coerceIn(0, imgH - 1))
            if (colorDistance(c, outsideArgb) < colorDistance(c, interiorArgb) && colorDistance(c, outsideArgb) <= 18) {
                outsideCount++
            } else {
                break
            }
        }
        if (outsideCount == 0) return 0f
        // For a rounded corner of radius R, diagonal distance from corner vertex to arc is R * (1 - 1/sqrt(2)) ≈ 0.2929 * R.
        val rawRadius = outsideCount / 0.2929f
        var best = SNAP_RADII[0]
        var bestDiff = Float.MAX_VALUE
        for (candidate in SNAP_RADII) {
            val diff = abs(candidate - rawRadius)
            if (diff < bestDiff) {
                bestDiff = diff
                best = candidate
            }
        }
        return best.toFloat()
    }

    private fun dominantColor(colors: IntArray): Int {
        var bestColor = colors[0]
        var bestCount = 0
        for (c in colors) {
            var count = 0
            for (other in colors) {
                if (colorDistance(c, other) <= 6) count++
            }
            if (count > bestCount) {
                bestCount = count
                bestColor = c
            }
        }
        return bestColor
    }

    private fun colorDistance(a: Int, b: Int): Int {
        val dr = abs(((a ushr 16) and 0xFF) - ((b ushr 16) and 0xFF))
        val dg = abs(((a ushr 8) and 0xFF) - ((b ushr 8) and 0xFF))
        val db = abs((a and 0xFF) - (b and 0xFF))
        return dr + dg + db
    }

    private fun argbToHex(argb: Int): String {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        val digits = "0123456789ABCDEF"
        return buildString(7) {
            append('#')
            append(digits[(r ushr 4) and 0xF]); append(digits[r and 0xF])
            append(digits[(g ushr 4) and 0xF]); append(digits[g and 0xF])
            append(digits[(b ushr 4) and 0xF]); append(digits[b and 0xF])
        }
    }
}
