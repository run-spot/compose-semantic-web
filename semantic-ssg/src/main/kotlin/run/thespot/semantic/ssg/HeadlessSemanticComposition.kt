package run.thespot.semantic.ssg

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticApplier
import run.thespot.semantic.core.SemanticId

/**
 * Runs a Compose `@Composable` root in a headless single-pass composition without any UI runtime
 * and returns the resulting [HtmlSemanticNode] tree with deterministic structural identifiers.
 */
class HeadlessSemanticComposition {
    /**
     * Composes [content] into a fresh [HtmlSemanticNode] tree, pumps frames until the recomposer
     * settles (bounded to avoid non-terminating loops), assigns structural identifiers via
     * [SemanticId.assign], and returns a detached snapshot of the tree after disposing the
     * composition.
     */
    fun capture(content: @Composable () -> Unit): HtmlSemanticNode = runBlocking {
        val frameClock = BroadcastFrameClock()
        val supervisorJob = SupervisorJob()
        val compositionContext = coroutineContext.minusKey(Job) + supervisorJob + frameClock
        val scope = CoroutineScope(compositionContext)
        val recomposer = Recomposer(compositionContext)
        val root = HtmlSemanticNode(null)
        val applier = SemanticApplier(root)
        val composition = Composition(applier, recomposer)

        val recomposeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }

        try {
            composition.setContent(content)
            Snapshot.sendApplyNotifications()

            var frameTimeNanos = 0L
            var pass = 0
            while (pass < MAX_FRAME_PASSES) {
                yield()
                Snapshot.sendApplyNotifications()
                if (frameClock.hasAwaiters) {
                    frameTimeNanos += FRAME_STEP_NANOS
                    frameClock.sendFrame(frameTimeNanos)
                    yield()
                    Snapshot.sendApplyNotifications()
                }
                if (!recomposer.hasPendingWork && !frameClock.hasAwaiters) {
                    break
                }
                pass++
            }

            SemanticId.assign(root)
            root.snapshot()
        } finally {
            composition.dispose()
            recomposer.cancel()
            frameClock.cancel()
            recomposeJob.cancel()
            supervisorJob.cancel()
            withContext(NonCancellable) {
                recomposeJob.join()
            }
        }
    }

    private companion object {
        private const val MAX_FRAME_PASSES = 16
        private const val FRAME_STEP_NANOS = 16_666_667L
    }
}
