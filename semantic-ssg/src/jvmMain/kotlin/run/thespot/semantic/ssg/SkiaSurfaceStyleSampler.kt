package run.thespot.semantic.ssg

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SurfaceStyleSampler

/**
 * JVM Skia adapter for [SurfaceStyleSampler], sampling surface colors, borders, and corner radii
 * directly from [HeadlessSemanticComposition]'s rendered Skia [Image].
 */
internal object SkiaSurfaceStyleSampler {
    fun enrichTree(tree: HtmlSemanticNode, renderedImage: Image): HtmlSemanticNode {
        val bitmap = Bitmap.makeFromImage(renderedImage)
        return try {
            SurfaceStyleSampler.enrichTree(
                tree = tree,
                width = bitmap.width,
                height = bitmap.height,
                sampler = bitmap::getColor,
            ).tree
        } finally {
            bitmap.close()
        }
    }
}
