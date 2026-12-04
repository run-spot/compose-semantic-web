@file:OptIn(androidx.compose.ui.InternalComposeUiApi::class)

package run.thespot.semantic.runtime.wasm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticsTreeExtractor

/**
 * Active handle returned by [attachSemanticFoundationMirror], exposing the underlying
 * [SemanticWebRuntime], synchronous flush ([syncNow]), sync counter ([syncCount]), and [close].
 */
interface SemanticFoundationMirrorHandle {
    /** The hydrated [SemanticWebRuntime] managing `#semantic-root`. */
    val runtime: SemanticWebRuntime

    /** Number of hydration or update sync passes executed. */
    val syncCount: Int

    /** Measures pending Compose changes and synchronizes `#semantic-root` immediately. */
    fun syncNow(): SemanticPatchResult

    /** Closes the headless semantics scene, cancels pending frames, and detaches listeners. */
    fun close()
}

/**
 * Attaches a zero-draw, push-invalidated Compose semantics mirror alongside a live `ComposeViewport`
 * so **any** third-party Compose design system (Material 3, Montage KMP, Foundation, or custom kits)
 * stays continuously synchronized with `#semantic-root` using [SemanticExtractionPolicy.FoundationInferred]
 * without modifying component source code or running a continuous 60fps polling loop.
 *
 * How it works:
 * - Creates a headless [CanvasLayersComposeScene] that never allocates a Skia render surface or
 *   calls `draw(...)`.
 * - Observes Compose snapshot invalidations and [PlatformContext.SemanticsOwnerListener] callbacks,
 *   coalescing layout + semantics extraction into a single `requestAnimationFrame` only when
 *   shared application state changes.
 * - Hydrates existing build-time SSG markup in place via [SemanticWebRuntime] and bridges DOM
 *   activations (`click`) and Korean/CJK IME-safe text input (`compositionstart`/`compositionend`/
 *   `input`) back to Compose's `SemanticsActions.OnClick` and `SemanticsActions.SetText`.
 * - When [SemanticRuntimeOptions.deferVisualTakeover] is enabled, preserves styled SSG paint for
 *   two animation frames so `ComposeViewport`'s WebGL canvas renders first, then switches
 *   `#semantic-root` into a zero-cloaking transparent accessibility/SEO layer (never using
 *   `display: none`, `visibility: hidden`, or `aria-hidden="true"`).
 */
fun attachSemanticFoundationMirror(
    document: Document = kotlinx.browser.document,
    options: SemanticRuntimeOptions = SemanticRuntimeOptions(
        extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
    ),
    viewportWidth: Int = window.innerWidth.coerceAtLeast(320),
    viewportHeight: Int = window.innerHeight.coerceAtLeast(320),
    content: @Composable () -> Unit,
): SemanticFoundationMirrorHandle {
    val root = document.getElementById(options.rootElementId)
        ?: throw IllegalStateException(
            "Semantic root element '#${options.rootElementId}' was not found in the document.",
        )

    enforceZeroCloaking(root)

    return BrowserSemanticFoundationMirrorHandle(
        root = root,
        document = document,
        options = options,
        initialWidth = viewportWidth,
        initialHeight = viewportHeight,
        content = content,
    )
}

/**
 * Convenience composable for use inside `ComposeViewport` that mounts [content] normally on the
 * live canvas while attaching a zero-draw [attachSemanticFoundationMirror] inside
 * [DisposableEffect] (guaranteed to run after `ComposeViewport`'s Skiko runtime is ready).
 *
 * Works uniformly with any third-party Compose design system (Montage KMP, Material 3, Foundation)
 * whenever shared application state is hoisted outside [content].
 */
@Composable
fun SemanticFoundationHost(
    options: SemanticRuntimeOptions = SemanticRuntimeOptions(
        extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
        deferVisualTakeover = true,
    ),
    document: Document = kotlinx.browser.document,
    content: @Composable () -> Unit,
) {
    content()
    DisposableEffect(document, options) {
        val handle = attachSemanticFoundationMirror(
            document = document,
            options = options,
            content = content,
        )
        onDispose {
            handle.close()
        }
    }
}

private class BrowserSemanticFoundationMirrorHandle(
    private val root: Element,
    document: Document,
    private val options: SemanticRuntimeOptions,
    initialWidth: Int,
    initialHeight: Int,
    content: @Composable () -> Unit,
) : SemanticFoundationMirrorHandle {
    override val runtime: SemanticWebRuntime = SemanticWebRuntime(
        root = root,
        document = document,
        enableActivationBridge = options.enableActivationBridge,
    )

    override var syncCount: Int = 0
        private set

    private var activeOwner: SemanticsOwner? = null
    private var hydrated = false
    private var dirty = true
    private var closed = false
    private var pendingSyncFrame: Int? = null
    private var takeoverFrame1: Int? = null
    private var takeoverFrame2: Int? = null

    private val resizeListener: (Event) -> Unit = {
        if (!closed) {
            val nextW = window.innerWidth.coerceAtLeast(320)
            val nextH = window.innerHeight.coerceAtLeast(320)
            scene.size = IntSize(nextW, nextH)
            scheduleSync()
        }
    }

    private val semanticsListener = object : PlatformContext.SemanticsOwnerListener {
        override fun onSemanticsOwnerAppended(semanticsOwner: SemanticsOwner) {
            if (activeOwner == null) {
                activeOwner = semanticsOwner
            }
            scheduleSync()
        }

        override fun onSemanticsOwnerRemoved(semanticsOwner: SemanticsOwner) {
            if (activeOwner === semanticsOwner) {
                activeOwner = null
            }
        }

        override fun onSemanticsChange(semanticsOwner: SemanticsOwner) {
            if (activeOwner == null) {
                activeOwner = semanticsOwner
            }
            scheduleSync()
        }

        override fun onLayoutChange(semanticsOwner: SemanticsOwner, semanticsNodeId: Int) {
            // Pure layout bounds updates do not require DOM diffing unless semantics changed.
        }
    }

    private val platformContext: PlatformContext = object : PlatformContext.Empty() {
        override val semanticsOwnerListener: PlatformContext.SemanticsOwnerListener = semanticsListener
    }

    private var frameCounter: Long = 0L

    private val frameRecomposer: FrameRecomposer = FrameRecomposer(
        coroutineContext = Dispatchers.Unconfined + SupervisorJob() + CoroutineExceptionHandler { _, _ -> },
        invalidate = { scheduleSync() },
    )

    private val scene: ComposeScene = CanvasLayersComposeScene(
        frameRecomposer = frameRecomposer,
        density = Density(1f),
        size = IntSize(initialWidth, initialHeight),
        platformContext = platformContext,
    )

    init {
        scene.setContent(content = content)
        window.addEventListener("resize", resizeListener)
        syncNow()
        if (options.deferVisualTakeover) {
            scheduleVisualTakeover()
        }
    }

    override fun syncNow(): SemanticPatchResult {
        if (closed) return EMPTY_RESULT
        cancelPendingSyncFrame()

        Snapshot.sendApplyNotifications()
        frameCounter++
        runCatching { frameRecomposer.performFrame(frameCounter * 16_000_000L) }
        runCatching { scene.measureAndLayout() }
        val owner = activeOwner ?: return EMPTY_RESULT
        dirty = false

        val extracted = SemanticsTreeExtractor.extractWithIndex(owner, options.extractionPolicy)
        val result = if (!hydrated) {
            hydrated = true
            runtime.hydrate(extracted)
        } else {
            runtime.update(extracted)
        }
        syncCount++
        return result
    }

    override fun close() {
        if (closed) return
        closed = true
        cancelPendingSyncFrame()
        takeoverFrame1?.let { window.cancelAnimationFrame(it) }
        takeoverFrame2?.let { window.cancelAnimationFrame(it) }
        takeoverFrame1 = null
        takeoverFrame2 = null
        window.removeEventListener("resize", resizeListener)
        runtime.close()
        runCatching { scene.close() }
        runCatching { frameRecomposer.close() }
        activeOwner = null
    }

    private fun scheduleSync() {
        if (closed) return
        dirty = true
        if (pendingSyncFrame != null) return
        pendingSyncFrame = window.requestAnimationFrame {
            pendingSyncFrame = null
            if (!closed && dirty) {
                syncNow()
            }
        }
    }

    private fun cancelPendingSyncFrame() {
        val frameId = pendingSyncFrame
        pendingSyncFrame = null
        if (frameId != null) {
            window.cancelAnimationFrame(frameId)
        }
    }

    private fun scheduleVisualTakeover() {
        // Wait two animation frames so ComposeViewport's first Skiko WebGL frame paints underneath
        // before `#semantic-root` transitions from styled 0ms SSG to a non-cloaked transparent
        // semantic layer over the live canvas.
        takeoverFrame1 = window.requestAnimationFrame {
            takeoverFrame1 = null
            if (closed) return@requestAnimationFrame
            takeoverFrame2 = window.requestAnimationFrame {
                takeoverFrame2 = null
                if (closed) return@requestAnimationFrame
                applyTakeoverLayering()
            }
        }
    }

    private fun applyTakeoverLayering() {
        val rootHtml = root as? HTMLElement ?: return
        rootHtml.setAttribute("data-semantic-hydrated", "true")
        val style = rootHtml.style
        style.setProperty("position", "fixed")
        style.setProperty("left", "0")
        style.setProperty("top", "0")
        style.setProperty("width", "100%")
        style.setProperty("height", "100%")
        style.setProperty("max-width", "none")
        style.setProperty("margin", "0")
        style.setProperty("padding", "0")
        style.setProperty("overflow", "hidden")
        style.setProperty("pointer-events", "none")
        style.setProperty("z-index", "0")
    }

    private companion object {
        val EMPTY_RESULT = SemanticPatchResult(
            operations = emptyList(),
            reusedIds = emptyList(),
            createdIds = emptyList(),
            replacedIds = emptyList(),
            removedIds = emptyList(),
        )
    }
}
