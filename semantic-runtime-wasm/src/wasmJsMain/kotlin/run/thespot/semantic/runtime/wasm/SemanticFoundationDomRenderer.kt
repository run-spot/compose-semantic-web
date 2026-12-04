@file:OptIn(
    androidx.compose.ui.InternalComposeUiApi::class,
    kotlin.js.ExperimentalWasmJsInterop::class,
)

package run.thespot.semantic.runtime.wasm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.asComposeCanvas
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
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Surface
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import run.thespot.semantic.core.ExtractedSemantics
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticCssGenerator
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticFontFace
import run.thespot.semantic.core.SurfaceStyleSampler
import run.thespot.semantic.core.SemanticsTreeExtractor
import run.thespot.semantic.core.walk
import kotlin.math.ceil
import kotlin.math.max

/**
 * Configuration for [attachSemanticFoundationDomRenderer], which renders unmodified Compose UI
 * design systems (Montage KMP, Material 3, Compose Foundation, or custom kits) directly into
 * visible, DevTools-editable semantic HTML5 + CSS inside `#semantic-root` with **zero `<canvas>`**
 * and **zero Shadow Root** in the page DOM.
 */
data class SemanticDomRenderOptions(
    val rootElementId: String = "semantic-root",
    val styleElementId: String = "semantic-critical-css",
    val extractionPolicy: SemanticExtractionPolicy = SemanticExtractionPolicy.FoundationInferred,
    val enableActivationBridge: Boolean = true,
    val fontFamily: String? = null,
    val fontFaces: List<SemanticFontFace> = emptyList(),
    val minSceneHeight: Int = 2400,
)

/**
 * Mounts a **zero-canvas, DOM-First** headless Compose UI renderer that runs any unmodified
 * Compose Multiplatform design system (Montage KMP, Material 3, Foundation) purely in memory and
 * renders the live, visible UI directly into `#semantic-root` + `<style id="semantic-critical-css">`.
 *
 * Unlike `ComposeViewport` + transparent overlay mode:
 * - **Zero `<canvas>` and zero Shadow Root** exist anywhere in the DOM.
 * - **DevTools live editing works natively**: every CSS rule lives in `<style>` (never inline
 *   `element.style`), and every element is real visible HTML5, so editing colors, fonts, layout,
 *   or text in DevTools Elements/Styles panels reflects immediately on screen.
 * - **Native browser scrolling, selection, keyboard navigation, and Korean/CJK IME** work directly
 *   without wheel-event forwarding or scroll mirror workarounds.
 * - **Zero polling**: Compose recomposition, surface style sampling, and DOM/CSS patching only run
 *   when Compose Snapshot state, interactions, or viewport width actually change.
 */
fun attachSemanticFoundationDomRenderer(
    document: Document = kotlinx.browser.document,
    options: SemanticDomRenderOptions = SemanticDomRenderOptions(),
    viewportWidth: Int = window.innerWidth.coerceAtLeast(320),
    content: @Composable () -> Unit,
): SemanticFoundationMirrorHandle {
    val root = document.getElementById(options.rootElementId)
        ?: throw IllegalStateException(
            "Semantic root element '#${options.rootElementId}' was not found in the document.",
        )

    enforceZeroCloaking(root)

    return BrowserSemanticFoundationDomRendererHandle(
        root = root,
        document = document,
        options = options,
        initialWidth = viewportWidth,
        content = content,
    )
}

private class BrowserSemanticFoundationDomRendererHandle(
    private val root: Element,
    private val document: Document,
    private val options: SemanticDomRenderOptions,
    initialWidth: Int,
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
    private var lastCss: String? = null
    private var currentWidth: Int = initialWidth.coerceAtLeast(320)
    private var currentSceneHeight: Int = max(window.innerHeight, options.minSceneHeight).coerceIn(800, 4096)

    private val resizeListener: (Event) -> Unit = {
        if (!closed) {
            val nextW = window.innerWidth.coerceAtLeast(320)
            if (nextW != currentWidth) {
                currentWidth = nextW
                scene.size = IntSize(currentWidth, currentSceneHeight)
                scheduleSync()
            }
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
            scheduleSync()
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
        size = IntSize(currentWidth, currentSceneHeight),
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
        syncNow()
    }

    override fun syncNow(): SemanticPatchResult {
        if (closed) return EMPTY_RESULT
        cancelPendingSyncFrame()

        Snapshot.sendApplyNotifications()
        frameCounter++
        val nanoTime = frameCounter * 16_000_000L
        runCatching { frameRecomposer.performFrame(nanoTime) }
        runCatching { scene.measureAndLayout() }
        val owner = activeOwner ?: return EMPTY_RESULT
        dirty = false

        val extracted = SemanticsTreeExtractor.extractWithIndex(owner, options.extractionPolicy)

        // Render one offscreen CPU Skia snapshot purely in memory (zero <canvas> in DOM) so
        // SurfaceStyleSampler extracts real live Light/Dark surfaces, borders, radii, and tab accents.
        val sampleHeight = computeContentHeight(extracted.tree).coerceIn(600, currentSceneHeight)
        val sampled = sampleOffscreenSurfaces(
            tree = extracted.tree,
            width = currentWidth,
            height = sampleHeight,
            nanoTime = nanoTime,
        )
        val enrichedExtracted = ExtractedSemantics(
            tree = sampled.tree,
            nodesById = extracted.nodesById,
        )

        val result = if (!hydrated) {
            hydrated = true
            runtime.hydrate(enrichedExtracted)
        } else {
            runtime.update(enrichedExtracted)
        }

        val nextCss = SemanticCssGenerator.generate(
            tree = sampled.tree,
            rootElementId = options.rootElementId,
            pageBackgroundColor = sampled.pageBackgroundColor,
            positionByBounds = true,
            fontFamily = options.fontFamily,
            fontFaces = options.fontFaces,
            includeCanvasRule = false,
            liveDomMode = true,
        )
        if (nextCss != lastCss) {
            updateStylesheet(nextCss)
            lastCss = nextCss
        }

        (root as? HTMLElement)?.let { rootHtml ->
            if (rootHtml.getAttribute("data-semantic-hydrated") != "true") {
                rootHtml.setAttribute("data-semantic-hydrated", "true")
            }
            if (rootHtml.getAttribute("data-semantic-render-mode") != "dom") {
                rootHtml.setAttribute("data-semantic-render-mode", "dom")
            }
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
        runtime.close()
        runCatching { scene.close() }
        runCatching { frameRecomposer.close() }
        activeOwner = null
    }

    private fun sampleOffscreenSurfaces(
        tree: HtmlSemanticNode,
        width: Int,
        height: Int,
        nanoTime: Long,
    ): run.thespot.semantic.core.SurfaceSampleResult {
        return runCatching {
            val surface = Surface.makeRasterN32Premul(width, height)
            try {
                scene.draw(surface.canvas.asComposeCanvas())
                val image = surface.makeImageSnapshot()
                try {
                    val bitmap = Bitmap.makeFromImage(image)
                    try {
                        SurfaceStyleSampler.enrichTree(
                            tree = tree,
                            width = bitmap.width,
                            height = bitmap.height,
                            sampler = bitmap::getColor,
                        )
                    } finally {
                        bitmap.close()
                    }
                } finally {
                    image.close()
                }
            } finally {
                surface.close()
            }
        }.getOrElse {
            run.thespot.semantic.core.SurfaceSampleResult(tree = tree, pageBackgroundColor = null)
        }
    }

    private fun updateStylesheet(css: String) {
        val existing = document.getElementById(options.styleElementId)
        if (existing != null) {
            existing.textContent = css
            return
        }
        val styleEl = document.createElement("style")
        styleEl.id = options.styleElementId
        styleEl.textContent = css
        val head = document.head ?: document.documentElement
        head?.appendChild(styleEl)
    }

    private fun computeContentHeight(tree: HtmlSemanticNode): Int {
        var maxBottom = 600f
        for (node in tree.walk()) {
            val b = node.bounds ?: continue
            if (!b.isEmpty && b.bottom.isFinite() && b.bottom > maxBottom) {
                maxBottom = b.bottom
            }
        }
        return ceil(maxBottom + 48f).toInt()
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
