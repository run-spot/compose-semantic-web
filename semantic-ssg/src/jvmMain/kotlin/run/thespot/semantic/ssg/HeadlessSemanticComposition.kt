package run.thespot.semantic.ssg

import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticId
import run.thespot.semantic.core.SemanticsTreeExtractor

/**
 * Runs a real Compose UI `@Composable` inside an off-screen [ImageComposeScene] and extracts the
 * resulting [HtmlSemanticNode] tree with deterministic structural identifiers.
 *
 * The composable is composed, measured, laid out, and drawn into an off-screen CPU Skia surface,
 * so no windowing system or display is needed. Extraction reads Compose's own semantics tree from
 * the scene's `SemanticsOwner`, which is why [run.thespot.semantic.core.htmlSemantic] also feeds
 * accessibility on every platform.
 *
 * @param width Viewport width in pixels for the off-screen scene.
 * @param height Viewport height in pixels for the off-screen scene. Keep it tall enough for the
 *   whole page: the content is measured against the scene constraints, and only the semantics tree
 *   is read afterwards.
 * @param density Display density for layout and measurement.
 */
class HeadlessSemanticComposition(
    private val width: Int = DEFAULT_WIDTH,
    private val height: Int = DEFAULT_HEIGHT,
    private val density: Density = Density(1f),
) {
    /**
     * Composes [content] in a headless [ImageComposeScene], renders frames until invalidations
     * settle (bounded to avoid non-terminating loops), extracts the [HtmlSemanticNode] tree via
     * [SemanticsTreeExtractor], assigns deterministic structural identifiers with
     * [SemanticId.assign], and returns a detached snapshot after closing the scene.
     */
    fun capture(content: @Composable () -> Unit): HtmlSemanticNode {
        val scene = ImageComposeScene(
            width = width,
            height = height,
            density = density,
            content = content,
        )
        return try {
            var frameTimeNanos = 0L
            for (pass in 0 until MAX_FRAME_PASSES) {
                scene.render(frameTimeNanos).close()
                frameTimeNanos += FRAME_STEP_NANOS
                if (!scene.hasInvalidations()) {
                    break
                }
            }

            val owner = scene.semanticsOwners.firstOrNull()
                ?: throw IllegalStateException("ImageComposeScene produced no SemanticsOwner")

            val tree = SemanticsTreeExtractor.extract(owner)
            SemanticId.assign(tree)
            tree.snapshot()
        } finally {
            scene.close()
        }
    }

    private companion object {
        private const val DEFAULT_WIDTH = 1280
        private const val DEFAULT_HEIGHT = 2000
        private const val MAX_FRAME_PASSES = 8
        private const val FRAME_STEP_NANOS = 16_000_000L
    }
}
