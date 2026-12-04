package run.thespot.semantic.runtime.wasm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import kotlinx.browser.window
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.events.Event
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.RegisteredSemanticSnapshot
import run.thespot.semantic.core.SemanticBounds
import run.thespot.semantic.core.SemanticDomDiff
import run.thespot.semantic.core.SemanticElementDescriptor
import run.thespot.semantic.core.SemanticHydration
import run.thespot.semantic.core.SemanticRegistry
import run.thespot.semantic.core.SemanticRegistryProvider
import run.thespot.semantic.core.signature

/**
 * Active handle returned by [attachSemanticRegistry], exposing synchronous flushing ([syncNow]),
 * the number of structural sync passes executed ([syncCount]), and [close] to detach listeners and
 * cancel any pending animation frame.
 */
interface SemanticRegistryHandle {
    /** Number of structural DOM sync passes executed since attachment. */
    val syncCount: Int

    /** Flushes pending dirty registry state to `#semantic-root` immediately. */
    fun syncNow(): SemanticPatchResult

    /** Unsubscribes from [SemanticRegistry], cancels any pending frame, and detaches DOM listeners. */
    fun close()
}

/**
 * Attaches a push-based semantic runtime directly to [registry] and [document]'s semantic root
 * element.
 *
 * Unlike [attachSemanticRuntime], this runtime does not poll `SemanticsOwner` on a continuous
 * 60fps `requestAnimationFrame` loop:
 * - Structural and attribute mutations from [SemanticRegistry.addChangeListener] are coalesced into
 *   a single `requestAnimationFrame` callback only while [SemanticRegistry.isDirty] is `true`.
 * - Pure layout coordinate updates from [SemanticRegistry.addBoundsChangeListener] update CSS
 *   `transform: translate3d(...)` directly through [SemanticOverlayController] without running
 *   [SemanticDomDiff] (when [SemanticRuntimeOptions.syncOverlayCoordinates] is enabled).
 * - Click activations dispatch directly to [RegisteredSemanticSnapshot.clickHandlersById] while
 *   preserving native browser navigation for plain links without handlers.
 * - Native `<input>` / `<textarea>` bindings are synchronized via [SemanticInputOverlay] with full
 *   Korean/CJK IME composition safety.
 *
 * Enforces the same zero-cloaking check as [attachSemanticRuntime]: throws [IllegalStateException]
 * if `#semantic-root` is missing or hidden with `display: none`, `visibility: hidden`, or
 * `aria-hidden="true"`.
 */
fun attachSemanticRegistry(
    registry: SemanticRegistry,
    document: Document = kotlinx.browser.document,
    options: SemanticRuntimeOptions = SemanticRuntimeOptions(),
): SemanticRegistryHandle {
    val root = document.getElementById(options.rootElementId)
        ?: throw IllegalStateException(
            "Semantic root element '#${options.rootElementId}' was not found in the document.",
        )

    enforceZeroCloaking(root)

    return BrowserSemanticRegistryHandle(
        registry = registry,
        root = root,
        document = document,
        options = options,
    )
}

/**
 * Hosts a Compose UI subtree inside a live browser viewport (including `ComposeViewport`),
 * providing a [SemanticRegistry] via [SemanticRegistryProvider] and automatically attaching and
 * disposing [attachSemanticRegistry] through [DisposableEffect].
 *
 * Enables zero-polling live hydration and incremental DOM/overlay/input synchronization without
 * requiring an external `SemanticsOwner`.
 */
@Composable
fun SemanticWebHost(
    options: SemanticRuntimeOptions = SemanticRuntimeOptions(),
    document: Document = kotlinx.browser.document,
    content: @Composable () -> Unit,
) {
    val registry = remember { SemanticRegistry() }
    SemanticRegistryProvider(registry = registry) {
        content()
    }
    DisposableEffect(registry, document, options) {
        val handle = attachSemanticRegistry(
            registry = registry,
            document = document,
            options = options,
        )
        onDispose {
            handle.close()
        }
    }
}

private class BrowserSemanticRegistryHandle(
    private val registry: SemanticRegistry,
    private val root: Element,
    document: Document,
    private val options: SemanticRuntimeOptions,
) : SemanticRegistryHandle {
    private val patcher = SemanticDomPatcher(document, root)
    private val index = LinkedHashMap<String, Element>()
    private val inputOverlay = SemanticInputOverlay()
    private val overlayController: SemanticOverlayController? =
        if (options.syncOverlayCoordinates) {
            SemanticOverlayController(root = root, deferVisualTakeover = options.deferVisualTakeover)
        } else {
            null
        }
    private val clickBridge: RegistryClickBridge? =
        if (options.enableActivationBridge) RegistryClickBridge(root).also { it.install() } else null

    private var hydrated = false
    private var lastTree: HtmlSemanticNode? = null
    private var lastSignature: String? = null
    private var closed = false
    private var pendingFrameId: Int? = null

    private val unsubscribeChanges: () -> Unit
    private val unsubscribeBounds: () -> Unit

    override var syncCount: Int = 0
        private set

    init {
        unsubscribeChanges = registry.addChangeListener { onRegistryChanged() }
        unsubscribeBounds = registry.addBoundsChangeListener { id, bounds -> onBoundsChanged(id, bounds) }

        // Hydrate immediately when the composition has already populated the registry (for example
        // inside DisposableEffect after initial composition). When attached before any node has
        // ever registered, defer hydration until the first change arrives so static SSG markup is
        // not cleared prematurely.
        if (registry.version > 0L || registry.rootCount > 0) {
            syncNow()
        }
    }

    override fun syncNow(): SemanticPatchResult {
        if (closed) return EMPTY_RESULT

        cancelPendingFrame()

        if (hydrated && !registry.isDirty) {
            return EMPTY_RESULT
        }

        val snapshot = registry.snapshot()
        return if (!hydrated) {
            hydrated = true
            syncCount++
            hydrate(snapshot)
        } else {
            syncCount++
            update(snapshot)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        cancelPendingFrame()
        unsubscribeChanges()
        unsubscribeBounds()
        clickBridge?.close()
        inputOverlay.close()
        overlayController?.close()
        index.clear()
        lastTree = null
        lastSignature = null
    }

    private fun onRegistryChanged() {
        if (closed || !registry.isDirty) return
        if (pendingFrameId != null) return
        pendingFrameId = window.requestAnimationFrame {
            pendingFrameId = null
            if (!closed && registry.isDirty) {
                syncNow()
            }
        }
    }

    private fun onBoundsChanged(id: String, bounds: SemanticBounds) {
        if (closed) return
        overlayController?.updateBounds(id, bounds)
    }

    private fun cancelPendingFrame() {
        val frameId = pendingFrameId
        pendingFrameId = null
        if (frameId != null) {
            window.cancelAnimationFrame(frameId)
        }
    }

    private fun hydrate(snapshot: RegisteredSemanticSnapshot): SemanticPatchResult {
        stripIndentationTextNodes(root)
        index.clear()
        val existing = LinkedHashMap<String, SemanticElementDescriptor>()
        scanExistingElements(root, existing)

        val readTree = SemanticDomTreeReader.read(root)
        val plan = SemanticHydration.plan(snapshot.tree, existing)
        val operations = SemanticDomDiff.diff(readTree, snapshot.tree)
        patcher.apply(operations, index)

        lastTree = snapshot.tree.snapshot()
        lastSignature = snapshot.tree.signature()

        syncAuxiliaryBridges(snapshot)

        return SemanticPatchResult(
            operations = operations,
            reusedIds = plan.reused,
            createdIds = plan.created,
            replacedIds = plan.replaced,
            removedIds = plan.removed,
        )
    }

    private fun update(snapshot: RegisteredSemanticSnapshot): SemanticPatchResult {
        val previousTree = lastTree ?: return hydrate(snapshot)
        val nextSignature = snapshot.tree.signature()
        if (nextSignature == lastSignature) {
            syncAuxiliaryBridges(snapshot)
            return EMPTY_RESULT
        }

        val existing = LinkedHashMap<String, SemanticElementDescriptor>(index.size)
        for ((id, element) in index) {
            existing[id] = SemanticElementDescriptor(
                tag = element.tagName.lowercase(),
                text = element.textContent?.trim()?.takeIf { it.isNotEmpty() },
            )
        }

        val plan = SemanticHydration.plan(snapshot.tree, existing)
        val operations = SemanticDomDiff.diff(previousTree, snapshot.tree)
        patcher.apply(operations, index)

        lastTree = snapshot.tree.snapshot()
        lastSignature = nextSignature

        syncAuxiliaryBridges(snapshot)

        return SemanticPatchResult(
            operations = operations,
            reusedIds = plan.reused,
            createdIds = plan.created,
            replacedIds = plan.replaced,
            removedIds = plan.removed,
        )
    }

    private fun syncAuxiliaryBridges(snapshot: RegisteredSemanticSnapshot) {
        clickBridge?.updateHandlers(snapshot.clickHandlersById)
        inputOverlay.sync(snapshot.inputBindingsById, index)
        overlayController?.syncAll(snapshot, index)
    }

    private fun scanExistingElements(
        container: Element,
        existing: MutableMap<String, SemanticElementDescriptor>,
    ) {
        val childNodes = container.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i) ?: continue
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val element = child as Element
            val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() }
            if (id != null) {
                index[id] = element
                existing[id] = SemanticElementDescriptor(
                    tag = element.tagName.lowercase(),
                    text = element.textContent?.trim()?.takeIf { it.isNotEmpty() },
                )
            }
            scanExistingElements(element, existing)
        }
    }

    private fun stripIndentationTextNodes(container: Element) {
        val childNodes = container.childNodes
        for (i in childNodes.length - 1 downTo 0) {
            val child = childNodes.item(i) ?: continue
            when (child.nodeType) {
                Node.TEXT_NODE -> {
                    if (child.nodeValue.isNullOrBlank()) {
                        container.removeChild(child)
                    }
                }

                Node.ELEMENT_NODE -> {
                    stripIndentationTextNodes(child as Element)
                }
            }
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

private class RegistryClickBridge(
    private val root: Element,
) {
    private var handlersById: Map<String, () -> Unit> = emptyMap()
    private var installed = false
    private val clickListener: (Event) -> Unit = { event -> handleClick(event) }

    fun install() {
        if (installed) return
        root.addEventListener("click", clickListener)
        installed = true
    }

    fun updateHandlers(handlersById: Map<String, () -> Unit>) {
        this.handlersById = handlersById
    }

    fun close() {
        if (!installed) return
        root.removeEventListener("click", clickListener)
        handlersById = emptyMap()
        installed = false
    }

    private fun handleClick(event: Event) {
        var current: Node? = event.target as? Node
        while (current != null) {
            if (current.nodeType == Node.ELEMENT_NODE) {
                val element = current as Element
                val id = element.getAttribute("data-cmp-id")
                if (!id.isNullOrEmpty()) {
                    val handler = handlersById[id]
                    if (handler != null) {
                        handler.invoke()
                        event.preventDefault()
                        event.stopPropagation()
                        return
                    }
                }
            }
            if (current === root) break
            current = current.parentNode
        }
    }
}
