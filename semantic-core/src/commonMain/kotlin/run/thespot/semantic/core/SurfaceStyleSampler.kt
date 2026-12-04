package run.thespot.semantic.core

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Platform-independent pixel lookup into an offscreen rendered Compose surface (e.g. Skia `Bitmap`
 * on JVM SSG or Skiko raster `Surface` on WasmJS DOM-First rendering).
 *
 * Returns packed `0xAARRGGBB` color values matching Skia's `Bitmap.getColor(x, y)`.
 */
fun interface PixelSurfaceSampler {
    fun getColor(x: Int, y: Int): Int
}

/**
 * Enriched semantic tree and sampled root page background color returned by [SurfaceStyleSampler].
 */
data class SurfaceSampleResult(
    val tree: HtmlSemanticNode,
    val pageBackgroundColor: String?,
)

/**
 * Pure, design-system-agnostic visual surface sampler that extracts `backgroundColor`, 4-sided
 * `borderColor`, bottom-only `bottomBorderColor` (e.g. active tab indicators), `borderRadiusPx`,
 * outward input container `paddingPx`, and the page background color directly from Compose's
 * offscreen rendered pixels and layout bounds.
 *
 * Shared identically between build-time JVM SSG and browser WasmJS live DOM-First rendering so
 * 0ms static HTML and live hydrated DOM stay visually identical across any third-party Compose
 * design system (Montage KMP, Material 3, Compose Foundation, or custom kits).
 */
object SurfaceStyleSampler {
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

    /**
     * Enriches [tree] with sampled surface colors, borders, and corner radii from a rendered
     * surface of dimensions [width] × [height] queried via [sampler].
     */
    fun enrichTree(
        tree: HtmlSemanticNode,
        width: Int,
        height: Int,
        sampler: PixelSurfaceSampler,
    ): SurfaceSampleResult {
        if (width <= 4 || height <= 4) {
            return SurfaceSampleResult(tree = tree, pageBackgroundColor = null)
        }
        val pageBg = sampler.getColor(4, 4)
        val enriched = enrichNode(tree, sampler, width, height, parentBg = pageBg)
        return SurfaceSampleResult(
            tree = enriched,
            pageBackgroundColor = argbToHex(pageBg),
        )
    }

    private fun enrichNode(
        node: HtmlSemanticNode,
        sampler: PixelSurfaceSampler,
        imgW: Int,
        imgH: Int,
        parentBg: Int,
    ): HtmlSemanticNode {
        val spec = node.spec
        val bounds = node.bounds
        var nextParentBg = parentBg
        var updatedSpec = spec

        if (spec != null && bounds != null && !bounds.isEmpty && spec.tag in SURFACE_TAGS) {
            val x0 = bounds.left.roundToInt().coerceIn(0, imgW - 1)
            val y0 = bounds.top.roundToInt().coerceIn(0, imgH - 1)
            val x1 = (bounds.left + bounds.width).roundToInt().coerceIn(x0 + 1, imgW) - 1
            val y1 = (bounds.top + bounds.height).roundToInt().coerceIn(y0 + 1, imgH) - 1
            val boxW = x1 - x0 + 1
            val boxH = y1 - y0 + 1

            if (boxW >= 8 && boxH >= 8) {
                val midX = ((x0 + x1) / 2).coerceIn(0, imgW - 1)
                val midY = ((y0 + y1) / 2).coerceIn(0, imgH - 1)
                val insetX = min(8, (boxW / 5).coerceAtLeast(2))
                val insetY = min(8, (boxH / 5).coerceAtLeast(2))

                // Sample 4 edge-inset interior points (avoids centered text glyphs).
                val samples = intArrayOf(
                    sampler.getColor((x0 + insetX).coerceIn(0, imgW - 1), (y0 + insetY).coerceIn(0, imgH - 1)),
                    sampler.getColor((x1 - insetX).coerceIn(0, imgW - 1), (y0 + insetY).coerceIn(0, imgH - 1)),
                    sampler.getColor((x0 + insetX).coerceIn(0, imgW - 1), (y1 - insetY).coerceIn(0, imgH - 1)),
                    sampler.getColor((x1 - insetX).coerceIn(0, imgW - 1), (y1 - insetY).coerceIn(0, imgH - 1)),
                )
                val bgArgb = dominantColor(samples)
                val topBorderArgb = sampler.getColor(midX, y0)
                val bottomBorderArgb = sampler.getColor(midX, y1)
                val leftBorderArgb = sampler.getColor(x0, midY)
                val outsideArgb = sampler.getColor(midX, (y0 - 2).coerceAtLeast(0))

                if (spec.role in NON_SURFACE_ROLES) {
                    // For tabs, preserve bottom-only active indicator underlines if drawn on the bottom edge.
                    if (spec.role == "tab") {
                        val bottomAccent = sampleBottomIndicator(sampler, midX, y1, imgH, bgArgb, topBorderArgb)
                        if (bottomAccent != null) {
                            updatedSpec = spec.copy(
                                style = FoundationSemanticsMapper.mergeStyleHint(
                                    spec.style,
                                    SemanticStyleHint(bottomBorderColor = argbToHex(bottomAccent)),
                                ),
                            )
                        }
                    }
                } else {
                    val bgDiffersFromParent = colorDistance(bgArgb, parentBg) >= 8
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
                    // nest BasicTextField inside an outer padded bordered container. Scan outward
                    // up to 18px to detect the enclosing field border.
                    if (borderArgb == null && (spec.tag == HtmlTag.Input || spec.tag == HtmlTag.Textarea)) {
                        for (pad in 2..18) {
                            val tx0 = (x0 - pad).coerceAtLeast(0)
                            val ty0 = (y0 - pad).coerceAtLeast(0)
                            val tx1 = (x1 + pad).coerceAtMost(imgW - 1)
                            val ty1 = (y1 + pad).coerceAtMost(imgH - 1)
                            val tb = sampler.getColor(midX, ty0)
                            val bb = sampler.getColor(midX, ty1)
                            val lb = sampler.getColor(tx0, midY)
                            val out = sampler.getColor(midX, (ty0 - 2).coerceAtLeast(0))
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

                    // Detect bottom-only accent indicator (e.g., horizontal Montage WantedTabRow active tab).
                    val bottomAccent = if (borderArgb == null && !bgDiffersFromParent && spec.tag == HtmlTag.Button) {
                        sampleBottomIndicator(sampler, midX, y1, imgH, bgArgb, topBorderArgb)
                    } else {
                        null
                    }

                    val radiusPx = if (bgDiffersFromParent || borderArgb != null) {
                        estimateCornerRadius(sampler, effX0, effY0, effW, effH, effOutsideArgb, bgArgb, imgW, imgH)
                    } else {
                        null
                    }

                    val sampledHint = SemanticStyleHint(
                        backgroundColor = if (bgDiffersFromParent) argbToHex(bgArgb) else null,
                        borderColor = borderArgb?.let(::argbToHex),
                        bottomBorderColor = bottomAccent?.let(::argbToHex),
                        paddingPx = expandedPadPx,
                        borderRadiusPx = radiusPx?.takeIf { it > 0f },
                    )
                    if (sampledHint.backgroundColor != null ||
                        sampledHint.borderColor != null ||
                        sampledHint.bottomBorderColor != null ||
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
        }

        return HtmlSemanticNode(
            spec = updatedSpec,
            text = node.text,
            id = node.id,
            bounds = node.bounds,
        ).also { copy ->
            for (child in node.children) {
                copy.children.add(enrichNode(child, sampler, imgW, imgH, nextParentBg))
            }
        }
    }

    private fun sampleBottomIndicator(
        sampler: PixelSurfaceSampler,
        midX: Int,
        y1: Int,
        imgH: Int,
        bgArgb: Int,
        topBorderArgb: Int,
    ): Int? {
        if (colorDistance(topBorderArgb, bgArgb) >= 12) return null
        // Check bottom edge and up to 2px below (tab indicators often draw right on or 1px below bottom edge).
        var best: Int? = null
        var bestDist = 0
        for (dy in 0..2) {
            val y = (y1 + dy).coerceIn(0, imgH - 1)
            val c = sampler.getColor(midX, y)
            val dist = colorDistance(c, bgArgb)
            if (dist >= 14 && dist > bestDist) {
                bestDist = dist
                best = c
            }
        }
        return best
    }

    private fun estimateCornerRadius(
        sampler: PixelSurfaceSampler,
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
            val c = sampler.getColor((x0 + d).coerceIn(0, imgW - 1), (y0 + d).coerceIn(0, imgH - 1))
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
