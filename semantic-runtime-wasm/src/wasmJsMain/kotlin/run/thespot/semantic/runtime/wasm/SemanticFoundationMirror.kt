@file:OptIn(
    androidx.compose.ui.InternalComposeUiApi::class,
    kotlin.js.ExperimentalWasmJsInterop::class,
)

package run.thespot.semantic.runtime.wasm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.scene.ComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import kotlinx.browser.window
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event
import run.thespot.semantic.core.ExtractedSemantics
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.RegisteredSemanticSnapshot
import run.thespot.semantic.core.SemanticBounds
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticInputBinding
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
 * When [SemanticRuntimeOptions.syncOverlayCoordinates] is enabled (recommended alongside
 * `ComposeViewport`), `#semantic-root` stays at `z-index: 1` **on top of** `#ComposeTarget`
 * (`z-index: 0`), with [SemanticOverlayController] aligning every semantic `<button>`, `<a>`,
 * `<input>`, `<h1>`, `<h2>`, and `<p>` to its exact live Compose `boundsInRoot` coordinates so
 * browser DevTools inspection, native text selection, pointer hover, clicks, and Korean/CJK IME
 * all operate directly on real semantic HTML5 elements.
 */
fun attachSemanticFoundationMirror(
    document: Document = kotlinx.browser.document,
    options: SemanticRuntimeOptions = SemanticRuntimeOptions(
        extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
    ),
    viewportWidth: Int = window.innerWidth.coerceAtLeast(320),
    viewportHeight: Int = window.innerHeight.coerceAtLeast(320),
    canvasContainerId: String = "ComposeTarget",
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
        canvasContainerId = canvasContainerId,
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
        syncOverlayCoordinates = true,
        deferVisualTakeover = true,
    ),
    document: Document = kotlinx.browser.document,
    canvasContainerId: String = "ComposeTarget",
    content: @Composable () -> Unit,
) {
    content()
    DisposableEffect(document, options, canvasContainerId) {
        val handle = attachSemanticFoundationMirror(
            document = document,
            options = options,
            canvasContainerId = canvasContainerId,
            content = content,
        )
        onDispose {
            handle.close()
        }
    }
}

private class BrowserSemanticFoundationMirrorHandle(
    private val root: Element,
    private val document: Document,
    private val options: SemanticRuntimeOptions,
    initialWidth: Int,
    initialHeight: Int,
    private val canvasContainerId: String,
    content: @Composable () -> Unit,
) : SemanticFoundationMirrorHandle {
    override val runtime: SemanticWebRuntime = SemanticWebRuntime(
        root = root,
        document = document,
        enableActivationBridge = options.enableActivationBridge,
    )

    private val overlayController: SemanticOverlayController? =
        if (options.syncOverlayCoordinates) {
            SemanticOverlayController(root = root, deferVisualTakeover = options.deferVisualTakeover)
        } else {
            null
        }

    override var syncCount: Int = 0
        private set

    private var activeOwner: SemanticsOwner? = null
    private var hydrated = false
    private var dirty = true
    private var closed = false
    private var pendingSyncFrame: Int? = null
    private var snapshotVersion: Long = 0L

    private val resizeListener: (Event) -> Unit = {
        if (!closed) {
            val nextW = window.innerWidth.coerceAtLeast(320)
            val nextH = window.innerHeight.coerceAtLeast(320)
            scene.size = IntSize(nextW, nextH)
            scheduleSync()
        }
    }

    private val wheelForwardListener: (Event) -> Unit = { event ->
        if (!closed && options.syncOverlayCoordinates) {
            forwardWheelToCanvas(document, canvasContainerId, event)
        }
    }

    private val interactionSyncListener: (Event) -> Unit = {
        if (!closed) {
            scheduleSync()
        }
    }

    private var snapshotApplyObserver: ObserverHandle? = null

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
            if (options.syncOverlayCoordinates) {
                scheduleSync()
            }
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
        snapshotApplyObserver = Snapshot.registerApplyObserver { _, _ ->
            if (!closed) {
                scheduleSync()
            }
        }
        window.addEventListener("resize", resizeListener)
        root.addEventListener("click", interactionSyncListener)
        root.addEventListener("input", interactionSyncListener)
        root.addEventListener("compositionend", interactionSyncListener)
        if (options.syncOverlayCoordinates) {
            root.addEventListener("wheel", wheelForwardListener)
        }
        syncNow()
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

        val controller = overlayController
        if (controller != null) {
            snapshotVersion++
            val snapshot = buildOverlaySnapshot(extracted, snapshotVersion)
            val elementsById = collectElementsByCmpId(root)
            controller.syncAll(snapshot, elementsById)
        } else {
            (root as? HTMLElement)?.setAttribute("data-semantic-hydrated", "true")
        }

        syncCount++
        return result
    }

    override fun close() {
        if (closed) return
        closed = true
        cancelPendingSyncFrame()
        snapshotApplyObserver?.dispose()
        snapshotApplyObserver = null
        window.removeEventListener("resize", resizeListener)
        root.removeEventListener("click", interactionSyncListener)
        root.removeEventListener("input", interactionSyncListener)
        root.removeEventListener("compositionend", interactionSyncListener)
        if (options.syncOverlayCoordinates) {
            root.removeEventListener("wheel", wheelForwardListener)
        }
        overlayController?.close()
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

    private fun buildOverlaySnapshot(
        extracted: ExtractedSemantics,
        version: Long,
    ): RegisteredSemanticSnapshot {
        val boundsById = LinkedHashMap<String, SemanticBounds>(extracted.nodesById.size)
        val clickHandlersById = LinkedHashMap<String, () -> Unit>()
        val inputBindingsById = LinkedHashMap<String, SemanticInputBinding>()

        for ((id, semNode) in extracted.nodesById) {
            extractBounds(semNode)?.let { boundsById[id] = it }

            val config = semNode.config
            val onClick = config.getOrElseNullable(SemanticsActions.OnClick) { null }?.action
            if (onClick != null) {
                clickHandlersById[id] = { onClick.invoke() }
            }

            val setText = config.getOrElseNullable(SemanticsActions.SetText) { null }?.action
            if (setText != null) {
                val editable = config.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text.orEmpty()
                val isPassword = config.contains(SemanticsProperties.Password)
                val isReadOnly = config.getOrElseNullable(SemanticsProperties.IsEditable) { null } == false
                inputBindingsById[id] = SemanticInputBinding(
                    value = editable,
                    onValueChange = { next -> setText.invoke(AnnotatedString(next)) },
                    inputType = if (isPassword) "password" else "text",
                    isReadOnly = isReadOnly,
                )
            }
        }

        return RegisteredSemanticSnapshot(
            tree = extracted.tree,
            boundsById = boundsById,
            clickHandlersById = clickHandlersById,
            inputBindingsById = inputBindingsById,
            version = version,
        )
    }

    private fun extractBounds(node: SemanticsNode): SemanticBounds? {
        val rect = runCatching { node.boundsInRoot }.getOrNull() ?: return null
        val w = rect.width
        val h = rect.height
        if (w <= 0f || h <= 0f || !w.isFinite() || !h.isFinite()) return null
        return SemanticBounds(
            left = rect.left,
            top = rect.top,
            width = w,
            height = h,
        )
    }

    private fun collectElementsByCmpId(container: Element): Map<String, Element> {
        val map = LinkedHashMap<String, Element>()
        fun scan(el: Element) {
            val childNodes = el.childNodes
            for (i in 0 until childNodes.length) {
                val child = childNodes.item(i) ?: continue
                if (child.nodeType != Node.ELEMENT_NODE) continue
                val childEl = child as Element
                val id = childEl.getAttribute("data-cmp-id")
                if (!id.isNullOrEmpty()) {
                    map[id] = childEl
                }
                scan(childEl)
            }
        }
        scan(container)
        return map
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

private fun forwardWheelToCanvas(document: Document, canvasContainerId: String, event: Event) {
    js(
        """
        const host = document.getElementById(canvasContainerId);
        if (!host) return;
        function findCanvas(node) {
            if (!node) return null;
            if (node.tagName === "CANVAS") return node;
            if (node.shadowRoot) {
                const hit = findCanvas(node.shadowRoot);
                if (hit) return hit;
            }
            const children = node.children || node.childNodes;
            if (children) {
                for (let i = 0; i < children.length; i++) {
                    const hit = findCanvas(children[i]);
                    if (hit) return hit;
                }
            }
            return null;
        }
        const canvas = findCanvas(host);
        if (!canvas) return;
        try {
            const rect = canvas.getBoundingClientRect();
            const relX = event.clientX - rect.left;
            const relY = event.clientY - rect.top;
            const clone = new WheelEvent("wheel", {
                deltaX: event.deltaX,
                deltaY: event.deltaY,
                deltaZ: event.deltaZ,
                deltaMode: event.deltaMode,
                clientX: event.clientX,
                clientY: event.clientY,
                screenX: event.screenX,
                screenY: event.screenY,
                ctrlKey: event.ctrlKey,
                shiftKey: event.shiftKey,
                altKey: event.altKey,
                metaKey: event.metaKey,
                bubbles: true,
                cancelable: true
            });
            try {
                Object.defineProperty(clone, "offsetX", { value: relX });
                Object.defineProperty(clone, "offsetY", { value: relY });
            } catch (ignored) {}
            canvas.dispatchEvent(clone);
            event.preventDefault();
        } catch (e) {}
        """,
    )
}
