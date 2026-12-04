package run.thespot.semantic.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * State of an asynchronous resource loaded inside a semantic composition boundary.
 */
sealed interface SemanticAsyncState<out T> {
    /** The loader is still executing. */
    data object Loading : SemanticAsyncState<Nothing>

    /** The loader completed with [value]. */
    data class Ready<T>(val value: T) : SemanticAsyncState<T>

    /** The loader failed with [throwable]. */
    data class Error(val throwable: Throwable) : SemanticAsyncState<Nothing>
}

/**
 * Coordinates pending asynchronous data loads during headless SSG and SSR so the renderer waits
 * until real data settles instead of serializing loading placeholders.
 */
class SemanticAsyncCoordinator {
    private var pendingCount: Int = 0
    private var idleSignal: CompletableDeferred<Unit> = CompletableDeferred(Unit)

    /** True when at least one registered asynchronous resource is still running. */
    val hasPending: Boolean
        get() = pendingCount > 0

    /** Registers a pending task and returns an idempotent completion callback. */
    fun registerPending(): () -> Unit {
        if (pendingCount == 0) {
            idleSignal = CompletableDeferred()
        }
        pendingCount++
        var completed = false
        return {
            if (!completed) {
                completed = true
                pendingCount = (pendingCount - 1).coerceAtLeast(0)
                if (pendingCount == 0 && !idleSignal.isCompleted) {
                    idleSignal.complete(Unit)
                }
            }
        }
    }

    /**
     * Suspends until all currently registered pending tasks finish or [timeoutMillis] elapses.
     * Returns `true` when settled before the timeout, `false` if timed out.
     */
    suspend fun awaitIdle(timeoutMillis: Long = 5_000L): Boolean {
        if (pendingCount == 0) return true
        return withTimeoutOrNull(timeoutMillis) {
            while (pendingCount > 0) {
                idleSignal.await()
            }
            true
        } ?: false
    }
}

/**
 * CompositionLocal carrying the active [SemanticAsyncCoordinator] during async SSG/SSR capture.
 */
val LocalSemanticAsyncCoordinator = staticCompositionLocalOf<SemanticAsyncCoordinator?> { null }

/**
 * Provides [coordinator] to [content] so [rememberSemanticAsyncState] calls participate in
 * Suspense-style build-time or server-side settling.
 */
@Composable
fun SemanticAsyncBoundary(
    coordinator: SemanticAsyncCoordinator,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalSemanticAsyncCoordinator provides coordinator) {
        content()
    }
}

/**
 * Loads [loader] asynchronously inside Compose and notifies [LocalSemanticAsyncCoordinator] while
 * pending so SSG/SSR capture can await real data before emitting HTML.
 */
@Composable
fun <T> rememberSemanticAsyncState(
    key: Any? = Unit,
    initialValue: T? = null,
    loader: suspend () -> T,
): SemanticAsyncState<T> {
    val coordinator = LocalSemanticAsyncCoordinator.current
    var state by remember(key) {
        mutableStateOf<SemanticAsyncState<T>>(
            if (initialValue != null) SemanticAsyncState.Ready(initialValue) else SemanticAsyncState.Loading,
        )
    }

    if (initialValue == null) {
        val pendingToken = remember(key, coordinator) {
            coordinator?.registerPending()
        }
        DisposableEffect(key, pendingToken) {
            onDispose { pendingToken?.invoke() }
        }
        LaunchedEffect(key) {
            try {
                state = SemanticAsyncState.Ready(loader())
            } catch (t: Throwable) {
                state = SemanticAsyncState.Error(t)
            } finally {
                pendingToken?.invoke()
            }
        }
    }

    return state
}
