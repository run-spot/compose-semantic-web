package run.thespot.semantic.ssg

import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticAsyncBoundary
import run.thespot.semantic.core.SemanticAsyncCoordinator
import run.thespot.semantic.core.SemanticExtractionPolicy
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
    private val extractionPolicy: SemanticExtractionPolicy = SemanticExtractionPolicy.ExplicitOnly,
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
            var finalImage: org.jetbrains.skia.Image? = null
            try {
                for (pass in 0 until MAX_FRAME_PASSES) {
                    finalImage?.close()
                    finalImage = scene.render(frameTimeNanos)
                    frameTimeNanos += FRAME_STEP_NANOS
                    if (!scene.hasInvalidations()) {
                        break
                    }
                }

                val owner = scene.semanticsOwners.firstOrNull()
                    ?: throw IllegalStateException("ImageComposeScene produced no SemanticsOwner")

                val tree = SemanticsTreeExtractor.extract(owner, extractionPolicy)
                SemanticId.assign(tree)
                val finalTree = if (extractionPolicy == SemanticExtractionPolicy.FoundationInferred && finalImage != null) {
                    SkiaSurfaceStyleSampler.enrichTree(tree, finalImage)
                } else {
                    tree
                }
                finalTree.snapshot()
            } finally {
                finalImage?.close()
            }
        } finally {
            scene.close()
        }
    }

    /**
     * Composes [content] inside a [SemanticAsyncBoundary] backed by a headless [ImageComposeScene],
     * awaits pending [run.thespot.semantic.core.rememberSemanticAsyncState] loaders via
     * [SemanticAsyncCoordinator] while pumping recomposition frames until both async loaders and
     * scene invalidations settle (bounded by [timeoutMillis] and a maximum number of async passes),
     * then extracts a detached [HtmlSemanticNode] snapshot and closes the scene in `finally`.
     *
     * If async work does not settle before [timeoutMillis] elapses, capture stops waiting cleanly
     * and extracts the current semantic tree (such as fallback/loading UI) without hanging.
     *
     * @param timeoutMillis Maximum time in milliseconds to wait for pending async loaders to settle.
     * @throws IllegalArgumentException if [timeoutMillis] is not positive.
     */
    suspend fun captureSuspended(
        timeoutMillis: Long = DEFAULT_ASYNC_TIMEOUT_MILLIS,
        content: @Composable () -> Unit,
    ): HtmlSemanticNode {
        require(timeoutMillis > 0L) {
            "timeoutMillis must be positive, got $timeoutMillis"
        }

        val coordinator = SemanticAsyncCoordinator()
        val sceneContext = currentCoroutineContext().minusKey(Job)
        val scene = ImageComposeScene(
            width = width,
            height = height,
            density = density,
            coroutineContext = sceneContext,
            content = {
                SemanticAsyncBoundary(coordinator) {
                    content()
                }
            },
        )
        return try {
            var frameTimeNanos = 0L

            fun renderUntilLocalIdle() {
                for (pass in 0 until MAX_FRAME_PASSES) {
                    Snapshot.sendApplyNotifications()
                    scene.render(frameTimeNanos).close()
                    frameTimeNanos += FRAME_STEP_NANOS
                    Snapshot.sendApplyNotifications()
                    if (!scene.hasInvalidations()) {
                        break
                    }
                }
            }

            renderUntilLocalIdle()

            withTimeoutOrNull(timeoutMillis) {
                val deadlineNanos = System.nanoTime() + timeoutMillis * 1_000_000L
                for (asyncPass in 0 until MAX_ASYNC_PASSES) {
                    if (!coordinator.hasPending && !scene.hasInvalidations()) {
                        break
                    }
                    if (coordinator.hasPending) {
                        val remainingMillis = ((deadlineNanos - System.nanoTime()) / 1_000_000L)
                            .coerceIn(1L, timeoutMillis)
                        if (!coordinator.awaitIdle(remainingMillis)) {
                            break
                        }
                    }
                    yield()
                    renderUntilLocalIdle()
                }
            }

            val owner = scene.semanticsOwners.firstOrNull()
                ?: throw IllegalStateException("ImageComposeScene produced no SemanticsOwner")

            val tree = SemanticsTreeExtractor.extract(owner, extractionPolicy)
            SemanticId.assign(tree)
            val finalTree = if (extractionPolicy == SemanticExtractionPolicy.FoundationInferred) {
                val finalImage = scene.render(frameTimeNanos)
                try {
                    SkiaSurfaceStyleSampler.enrichTree(tree, finalImage)
                } finally {
                    finalImage.close()
                }
            } else {
                tree
            }
            finalTree.snapshot()
        } finally {
            scene.close()
        }
    }

    private companion object {
        private const val DEFAULT_WIDTH = 1280
        private const val DEFAULT_HEIGHT = 2000
        private const val MAX_FRAME_PASSES = 8
        private const val MAX_ASYNC_PASSES = 16
        private const val DEFAULT_ASYNC_TIMEOUT_MILLIS = 5_000L
        private const val FRAME_STEP_NANOS = 16_000_000L
    }
}
