package run.thespot.semantic.dom.web

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.browser.window
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event
import run.thespot.semantic.core.HtmlAttributePolicy
import run.thespot.semantic.dom.DomCanvasIslandNode
import run.thespot.semantic.dom.DomElementNode
import run.thespot.semantic.dom.DomMountedCanvas
import run.thespot.semantic.dom.DomNode
import run.thespot.semantic.dom.DomNodeApplier
import run.thespot.semantic.dom.DomPseudoStyles
import run.thespot.semantic.dom.DomRootNode
import run.thespot.semantic.dom.DomTextNode

/**
 * Browser-backed [DomMountedCanvas] passed to `CanvasIsland`'s `onMount` callback on WasmJS.
 *
 * Wraps the live [HTMLCanvasElement] in a Kotlin class so it safely crosses Kotlin/Wasm's
 * `kotlin.Any` / `kotlin.js.JsAny` boundary.
 */
class BrowserCanvasElement(
    islandId: String,
    widthPx: Int,
    heightPx: Int,
    val element: HTMLCanvasElement,
) : DomMountedCanvas(islandId = islandId, widthPx = widthPx, heightPx = heightPx)

/**
 * Extracts the underlying [HTMLCanvasElement] if this value is a [BrowserCanvasElement].
 */
fun Any.asHtmlCanvasElementOrNull(): HTMLCanvasElement? = (this as? BrowserCanvasElement)?.element

/**
 * Summary of element reuse and mutation counts recorded during initial hydration or render.
 */
data class DomHydrationStats(
    val reusedCount: Int = 0,
    val createdCount: Int = 0,
    val replacedCount: Int = 0,
    val removedCount: Int = 0,
)

/**
 * Active handle returned by [hydrateDomApp] and [renderDomApp].
 */
interface DomAppHandle {
    /** Hydration or initial mount statistics for this app root. */
    val hydrationStats: DomHydrationStats

    /** Current virtual [DomRootNode] managed by Compose Runtime. */
    val rootNode: DomRootNode

    /**
     * Synchronously flushes pending snapshot notifications, recompositions, and DOM patches.
     */
    fun flushNow()

    /**
     * Disposes the Compose [Composition], cancels the [Recomposer] and frame clock, removes the
     * global snapshot write observer, and detaches browser event listeners.
     */
    fun close()
}

/**
 * Hydrates existing SSR markup inside [container] in place without rebuilding matching DOM
 * elements, then keeps the live DOM reactively patched on every Compose recomposition.
 *
 * Elements are matched by `data-cmp-id` and lowercase HTML tag name. Uses strict DOM APIs only
 * (`createElement`, `createTextNode`, `setAttribute`, `removeAttribute`, `insertBefore`,
 * `removeChild`) — never `innerHTML`, `outerHTML`, or `insertAdjacentHTML`.
 */
fun hydrateDomApp(
    container: Element,
    document: Document = kotlinx.browser.document,
    content: @Composable () -> Unit,
): DomAppHandle = DomWebAppController(
    container = container,
    document = document,
    hydrateExisting = true,
    content = content,
)

/**
 * Clears [container] using strict DOM node removal and mounts [content] as a live reactive
 * DOM-first Compose application.
 */
fun renderDomApp(
    container: Element,
    document: Document = kotlinx.browser.document,
    content: @Composable () -> Unit,
): DomAppHandle = DomWebAppController(
    container = container,
    document = document,
    hydrateExisting = false,
    content = content,
)

private class BrowserFrameClock : MonotonicFrameClock {
    private class Awaiter<R>(
        val onFrame: (Long) -> R,
        val continuation: CancellableContinuation<R>,
    ) {
        fun resume(frameTimeNanos: Long) {
            if (continuation.isActive) {
                continuation.resumeWith(runCatching { onFrame(frameTimeNanos) })
            }
        }
    }

    private val awaiters = mutableListOf<Awaiter<*>>()
    private var rafId: Int? = null
    private var closed = false
    private var lastFrameNanos: Long = 0L

    override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R =
        suspendCancellableCoroutine { continuation ->
            if (closed) {
                continuation.cancel()
                return@suspendCancellableCoroutine
            }
            val awaiter = Awaiter(onFrame, continuation)
            awaiters.add(awaiter)
            continuation.invokeOnCancellation {
                awaiters.remove(awaiter)
            }
            scheduleRafIfNeeded()
        }

    fun flushFrameNow() {
        if (closed) return
        val pendingRaf = rafId
        if (pendingRaf != null) {
            rafId = null
            window.cancelAnimationFrame(pendingRaf)
        }
        if (awaiters.isNotEmpty()) {
            dispatchFrame(lastFrameNanos + 16_000_000L)
        }
    }

    fun close() {
        if (closed) return
        closed = true
        val pendingRaf = rafId
        rafId = null
        if (pendingRaf != null) {
            window.cancelAnimationFrame(pendingRaf)
        }
        val batch = awaiters.toList()
        awaiters.clear()
        for (awaiter in batch) {
            awaiter.continuation.cancel()
        }
    }

    private fun scheduleRafIfNeeded() {
        if (closed || rafId != null || awaiters.isEmpty()) return
        rafId = window.requestAnimationFrame { timestampMs ->
            rafId = null
            if (!closed) {
                val nanos = (timestampMs * 1_000_000.0).toLong()
                val nextNanos = if (nanos > lastFrameNanos) nanos else lastFrameNanos + 16_000_000L
                dispatchFrame(nextNanos)
            }
        }
    }

    private fun dispatchFrame(frameNanos: Long) {
        lastFrameNanos = frameNanos
        if (awaiters.isEmpty()) return
        val batch = awaiters.toList()
        awaiters.clear()
        for (awaiter in batch) {
            awaiter.resume(frameNanos)
        }
    }
}

private class DomWebAppController(
    private val container: Element,
    private val document: Document,
    hydrateExisting: Boolean,
    content: @Composable () -> Unit,
) : DomAppHandle {
    override val rootNode: DomRootNode = DomRootNode()
    override var hydrationStats: DomHydrationStats = DomHydrationStats()
        private set

    private val frameClock = BrowserFrameClock()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined + frameClock)
    private val recomposer = Recomposer(scope.coroutineContext)

    private val boundElements = LinkedHashMap<String, Element>()
    private val appliedAttributesById = HashMap<String, Pair<Element, Map<String, String>>>()
    private val clickHandlers = HashMap<String, () -> Unit>()
    private val inputHandlers = HashMap<String, (String) -> Unit>()
    private val submitHandlers = HashMap<String, () -> Unit>()
    private val imeComposingIds = HashSet<String>()
    private val mountedCanvases = HashMap<String, HTMLCanvasElement>()
    private var dynamicStyleElement: Element? = null
    private var lastDynamicCss: String = ""

    private var closed = false
    private var applyScheduled = false
    private var domDirty = false
    private var readyToSync = false

    private val clickListener: (Event) -> Unit = { event -> handleClick(event) }
    private val inputListener: (Event) -> Unit = { event -> handleInput(event) }
    private val compositionStartListener: (Event) -> Unit = { event -> handleCompositionStart(event) }
    private val compositionEndListener: (Event) -> Unit = { event -> handleCompositionEnd(event) }
    private val submitListener: (Event) -> Unit = { event -> handleSubmit(event) }

    private val applier = DomNodeApplier(rootNode) {
        domDirty = true
        if (readyToSync && !closed) {
            reconcileDom(isHydrationPass = false)
        }
    }
    private val composition = Composition(applier, recomposer)
    private val snapshotObserverHandle = Snapshot.registerGlobalWriteObserver {
        if (!closed && !applyScheduled) {
            applyScheduled = true
            scope.launch(Dispatchers.Default) {
                if (!closed && applyScheduled) {
                    applyScheduled = false
                    Snapshot.sendApplyNotifications()
                }
            }
        }
    }

    init {
        if (!hydrateExisting) {
            while (container.firstChild != null) {
                container.removeChild(container.firstChild!!)
            }
        }
        attachListeners()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        composition.setContent(content)
        reconcileDom(isHydrationPass = hydrateExisting)
        readyToSync = true
    }

    override fun flushNow() {
        if (closed) return
        applyScheduled = false
        Snapshot.sendApplyNotifications()
        var guard = 0
        while (recomposer.hasPendingWork && guard < 16) {
            frameClock.flushFrameNow()
            Snapshot.sendApplyNotifications()
            guard++
        }
        if (domDirty) {
            reconcileDom(isHydrationPass = false)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        applyScheduled = false
        snapshotObserverHandle.dispose()
        detachListeners()
        composition.dispose()
        recomposer.cancel()
        frameClock.close()
        scope.cancel()
        boundElements.clear()
        appliedAttributesById.clear()
        clickHandlers.clear()
        inputHandlers.clear()
        submitHandlers.clear()
        imeComposingIds.clear()
        mountedCanvases.clear()
        dynamicStyleElement?.let { el -> el.parentNode?.removeChild(el) }
        dynamicStyleElement = null
        lastDynamicCss = ""
    }

    private fun attachListeners() {
        container.addEventListener("click", clickListener)
        container.addEventListener("input", inputListener)
        container.addEventListener("compositionstart", compositionStartListener)
        container.addEventListener("compositionend", compositionEndListener)
        container.addEventListener("submit", submitListener)
    }

    private fun detachListeners() {
        container.removeEventListener("click", clickListener)
        container.removeEventListener("input", inputListener)
        container.removeEventListener("compositionstart", compositionStartListener)
        container.removeEventListener("compositionend", compositionEndListener)
        container.removeEventListener("submit", submitListener)
    }

    private fun handleClick(event: Event) {
        if (closed) return
        var current: Node? = event.target as? Node
        while (current != null) {
            if (current.nodeType == Node.ELEMENT_NODE) {
                val element = current as Element
                val id = element.getAttribute("data-cmp-id")
                if (!id.isNullOrEmpty()) {
                    val handler = clickHandlers[id]
                    if (handler != null) {
                        if (element.tagName.lowercase() == "a") {
                            event.preventDefault()
                        }
                        handler.invoke()
                        return
                    }
                }
            }
            if (current === container) break
            current = current.parentNode
        }
    }

    private fun handleCompositionStart(event: Event) {
        if (closed) return
        val element = event.target as? Element ?: return
        val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() } ?: return
        imeComposingIds.add(id)
    }

    private fun handleCompositionEnd(event: Event) {
        if (closed) return
        val element = event.target as? Element ?: return
        val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() } ?: return
        imeComposingIds.remove(id)
        val value = readInputValue(element) ?: return
        inputHandlers[id]?.invoke(value)
    }

    private fun handleInput(event: Event) {
        if (closed) return
        val element = event.target as? Element ?: return
        val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() } ?: return
        if (id in imeComposingIds) return
        val value = readInputValue(element) ?: return
        inputHandlers[id]?.invoke(value)
    }

    private fun handleSubmit(event: Event) {
        if (closed) return
        // The DOM-First renderer owns navigation: a semantic `<form>` either runs a registered
        // submit handler or swallows the submission, so pressing Enter in a field never reloads the
        // page and discards live Compose state.
        event.preventDefault()
        var current: Node? = event.target as? Node
        while (current != null) {
            if (current.nodeType == Node.ELEMENT_NODE) {
                val element = current as Element
                val id = element.getAttribute("data-cmp-id")
                if (!id.isNullOrEmpty()) {
                    val handler = submitHandlers[id]
                    if (handler != null) {
                        handler.invoke()
                        return
                    }
                }
            }
            if (current === container) break
            current = current.parentNode
        }
    }

    private fun readInputValue(element: Element): String? = when (element.tagName.lowercase()) {
        "input" -> (element as HTMLInputElement).value
        "textarea" -> (element as HTMLTextAreaElement).value
        else -> null
    }

    private class ReconcileContext(
        val existingById: MutableMap<String, Element>,
        val nextBoundElements: MutableMap<String, Element>,
        val nextCanvasIds: MutableSet<String>,
        val postMountCallbacks: MutableList<() -> Unit>,
        val recordStats: Boolean,
    ) {
        var reusedCount: Int = 0
        var createdCount: Int = 0
        var replacedCount: Int = 0
        var removedCount: Int = 0
    }

    private fun reconcileDom(isHydrationPass: Boolean) {
        domDirty = false
        rootNode.assignIds()

        val existingById = LinkedHashMap<String, Element>()
        if (isHydrationPass) {
            stripIndentationTextNodes(container)
            scanExistingElements(container, existingById)
        } else {
            existingById.putAll(boundElements)
        }

        clickHandlers.clear()
        inputHandlers.clear()
        submitHandlers.clear()

        val ctx = ReconcileContext(
            existingById = existingById,
            nextBoundElements = LinkedHashMap(),
            nextCanvasIds = HashSet(),
            postMountCallbacks = mutableListOf(),
            recordStats = isHydrationPass || !readyToSync,
        )

        reconcileChildren(container, rootNode.children, ctx)
        syncDynamicPseudoStyles()

        boundElements.clear()
        boundElements.putAll(ctx.nextBoundElements)

        val staleAttrIds = appliedAttributesById.keys.filter { it !in ctx.nextBoundElements }
        for (staleId in staleAttrIds) {
            appliedAttributesById.remove(staleId)
        }

        val staleCanvasIds = mountedCanvases.keys.filter { it !in ctx.nextCanvasIds }
        for (staleId in staleCanvasIds) {
            mountedCanvases.remove(staleId)
        }

        if (ctx.recordStats) {
            hydrationStats = DomHydrationStats(
                reusedCount = ctx.reusedCount,
                createdCount = ctx.createdCount,
                replacedCount = ctx.replacedCount,
                removedCount = ctx.removedCount,
            )
        }

        for (callback in ctx.postMountCallbacks) {
            callback.invoke()
        }
    }

    private fun reconcileChildren(
        parentDom: Element,
        desiredChildren: List<DomNode>,
        ctx: ReconcileContext,
    ) {
        val desiredDomNodes = ArrayList<Node>(desiredChildren.size)
        var textCursor = 0

        for (child in desiredChildren) {
            when (child) {
                is DomTextNode -> {
                    val reusableText = findReusableTextNode(parentDom, textCursor, desiredDomNodes)
                    val textNode = if (reusableText != null) {
                        if (reusableText.nodeValue != child.text) {
                            reusableText.nodeValue = child.text
                        }
                        reusableText
                    } else {
                        document.createTextNode(child.text)
                    }
                    textCursor++
                    desiredDomNodes.add(textNode)
                }

                is DomElementNode -> {
                    val element = reconcileElementNode(child, ctx)
                    desiredDomNodes.add(element)
                }

                is DomCanvasIslandNode -> {
                    val canvas = reconcileCanvasNode(child, ctx)
                    desiredDomNodes.add(canvas)
                }

                is DomRootNode -> {
                    // Nested DomRootNode is flattened if ever present.
                    reconcileChildren(parentDom, child.children, ctx)
                }
            }
        }

        // Remove any current child nodes not in desiredDomNodes.
        var existing = parentDom.firstChild
        while (existing != null) {
            val next = existing.nextSibling
            if (!containsNodeReference(desiredDomNodes, existing)) {
                if (ctx.recordStats && existing.nodeType == Node.ELEMENT_NODE) {
                    ctx.removedCount += countUnclaimedElementsWithId(existing as Element, ctx.nextBoundElements)
                }
                parentDom.removeChild(existing)
            }
            existing = next
        }

        // Insert or move desired nodes into exact order without touching already-aligned nodes.
        for (i in desiredDomNodes.indices) {
            val desired = desiredDomNodes[i]
            val currentAtIndex = parentDom.childNodes.item(i)
            if (currentAtIndex !== desired) {
                parentDom.insertBefore(desired, currentAtIndex)
            }
        }
    }

    private fun reconcileElementNode(
        node: DomElementNode,
        ctx: ReconcileContext,
    ): Element {
        val desiredTag = node.tag.htmlName
        val candidate = ctx.existingById.remove(node.id)
        val element: Element = when {
            candidate != null && candidate.tagName.lowercase() == desiredTag -> {
                if (ctx.recordStats) ctx.reusedCount++
                candidate
            }

            candidate != null -> {
                if (ctx.recordStats) ctx.replacedCount++
                document.createElement(desiredTag)
            }

            else -> {
                if (ctx.recordStats) ctx.createdCount++
                document.createElement(desiredTag)
            }
        }

        if (node.id.isNotEmpty()) {
            ctx.nextBoundElements[node.id] = element
            node.modifier.onClick?.let { clickHandlers[node.id] = it }
            node.modifier.onInput?.let { inputHandlers[node.id] = it }
            node.modifier.onSubmit?.let { submitHandlers[node.id] = it }
        }

        val desiredAttrs = node.effectiveAttributes()
        val isComposing = node.id in imeComposingIds
        syncAttributes(
            nodeId = node.id,
            element = element,
            desiredAttrs = desiredAttrs,
            skipValueAttribute = isComposing && desiredTag == "input",
        )

        if (desiredTag == "input") {
            val inputElement = element as HTMLInputElement
            val desiredValue = desiredAttrs["value"] ?: ""
            if (!isComposing && inputElement.value != desiredValue) {
                inputElement.value = desiredValue
            }
        } else if (desiredTag == "textarea") {
            val textareaElement = element as HTMLTextAreaElement
            val desiredValue = buildString {
                for (child in node.children) {
                    if (child is DomTextNode) append(child.text)
                }
            }
            if (!isComposing && textareaElement.value != desiredValue) {
                textareaElement.value = desiredValue
            }
        } else if (!node.tag.isVoid) {
            reconcileChildren(element, node.children, ctx)
        }

        return element
    }

    private fun syncDynamicPseudoStyles() {
        val rules = DomPseudoStyles.collectRules(rootNode)
        val css = rules.joinToString("\n")
        if (css == lastDynamicCss) return
        lastDynamicCss = css
        if (css.isEmpty()) {
            dynamicStyleElement?.textContent = ""
            return
        }
        val styleEl = dynamicStyleElement ?: document.createElement("style").also { el ->
            el.setAttribute("data-dom-dynamic-styles", "true")
            (document.head ?: document.body ?: container).appendChild(el)
            dynamicStyleElement = el
        }
        styleEl.textContent = css
    }

    private fun reconcileCanvasNode(
        node: DomCanvasIslandNode,
        ctx: ReconcileContext,
    ): Element {
        val candidate = ctx.existingById.remove(node.id)
        val element: Element = when {
            candidate != null && candidate.tagName.lowercase() == "canvas" -> {
                if (ctx.recordStats) ctx.reusedCount++
                candidate
            }

            candidate != null -> {
                if (ctx.recordStats) ctx.replacedCount++
                document.createElement("canvas")
            }

            else -> {
                if (ctx.recordStats) ctx.createdCount++
                document.createElement("canvas")
            }
        }

        if (node.id.isNotEmpty()) {
            ctx.nextBoundElements[node.id] = element
            ctx.nextCanvasIds.add(node.id)
            node.modifier.onClick?.let { clickHandlers[node.id] = it }
        }

        syncAttributes(
            nodeId = node.id,
            element = element,
            desiredAttrs = node.effectiveAttributes(),
            skipValueAttribute = false,
        )

        val fallback = node.fallbackText
        if (fallback.isNullOrEmpty()) {
            while (element.firstChild != null) {
                element.removeChild(element.firstChild!!)
            }
        } else {
            val first = element.firstChild
            if (first != null && first.nodeType == Node.TEXT_NODE && element.childNodes.length == 1) {
                if (first.nodeValue != fallback) {
                    first.nodeValue = fallback
                }
            } else {
                while (element.firstChild != null) {
                    element.removeChild(element.firstChild!!)
                }
                element.appendChild(document.createTextNode(fallback))
            }
        }

        val canvasElement = element as HTMLCanvasElement
        val previouslyMounted = mountedCanvases[node.id]
        if (previouslyMounted !== canvasElement) {
            mountedCanvases[node.id] = canvasElement
            val onMount = node.onMount
            if (onMount != null) {
                val mountedHandle = BrowserCanvasElement(
                    islandId = node.islandId,
                    widthPx = node.widthPx,
                    heightPx = node.heightPx,
                    element = canvasElement,
                )
                ctx.postMountCallbacks.add { onMount.invoke(mountedHandle) }
            }
        }

        return element
    }

    private fun syncAttributes(
        nodeId: String,
        element: Element,
        desiredAttrs: Map<String, String>,
        skipValueAttribute: Boolean,
    ) {
        val sanitizedDesired = LinkedHashMap<String, String>(desiredAttrs.size)
        for ((name, value) in desiredAttrs) {
            val sanitized = HtmlAttributePolicy.sanitizeValue(name, value) ?: continue
            sanitizedDesired[name] = sanitized
        }

        val previousEntry = if (nodeId.isNotEmpty()) appliedAttributesById[nodeId] else null
        val previousApplied = if (previousEntry != null && previousEntry.first === element) {
            previousEntry.second
        } else {
            null
        }

        if (previousApplied != null) {
            // Incremental diff against the attributes Compose previously applied to this exact
            // DOM element. Untouched attributes edited externally (for example, live CSS tweaks in
            // browser DevTools) are preserved across unrelated recompositions.
            for (name in previousApplied.keys) {
                if (skipValueAttribute && name == "value") continue
                if (name !in sanitizedDesired) {
                    element.removeAttribute(name)
                }
            }
            for ((name, sanitized) in sanitizedDesired) {
                if (skipValueAttribute && name == "value") continue
                if (previousApplied[name] != sanitized && element.getAttribute(name) != sanitized) {
                    element.setAttribute(name, sanitized)
                }
            }
        } else {
            val existingAttrs = element.attributes
            val toRemove = ArrayList<String>()
            for (i in 0 until existingAttrs.length) {
                val attr = existingAttrs.item(i) ?: continue
                val name = attr.name
                if (skipValueAttribute && name == "value") continue
                if (name !in sanitizedDesired) {
                    toRemove.add(name)
                }
            }
            for (name in toRemove) {
                element.removeAttribute(name)
            }

            for ((name, sanitized) in sanitizedDesired) {
                if (skipValueAttribute && name == "value") continue
                if (element.getAttribute(name) != sanitized) {
                    element.setAttribute(name, sanitized)
                }
            }
        }

        if (nodeId.isNotEmpty()) {
            appliedAttributesById[nodeId] = element to sanitizedDesired
        }
    }

    private fun findReusableTextNode(
        parentDom: Element,
        startIndex: Int,
        alreadyClaimed: List<Node>,
    ): Node? {
        val childNodes = parentDom.childNodes
        for (i in startIndex until childNodes.length) {
            val candidate = childNodes.item(i) ?: continue
            if (candidate.nodeType == Node.TEXT_NODE && !containsNodeReference(alreadyClaimed, candidate)) {
                return candidate
            }
        }
        return null
    }

    private fun containsNodeReference(nodes: List<Node>, target: Node): Boolean {
        for (node in nodes) {
            if (node === target) return true
        }
        return false
    }

    private fun scanExistingElements(
        parent: Element,
        out: MutableMap<String, Element>,
    ) {
        val childNodes = parent.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i) ?: continue
            if (child.nodeType != Node.ELEMENT_NODE) continue
            val element = child as Element
            val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() }
            if (id != null) {
                out[id] = element
            }
            scanExistingElements(element, out)
        }
    }

    private fun countUnclaimedElementsWithId(
        root: Element,
        claimed: Map<String, Element>,
    ): Int {
        var count = 0
        val id = root.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() }
        if (id != null && id !in claimed) {
            count++
        }
        val childNodes = root.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i) ?: continue
            if (child.nodeType == Node.ELEMENT_NODE) {
                count += countUnclaimedElementsWithId(child as Element, claimed)
            }
        }
        return count
    }

    private fun stripIndentationTextNodes(parent: Element) {
        val tag = parent.tagName.lowercase()
        if (tag == "textarea" || tag == "pre") return

        var hasElementChild = false
        val childNodes = parent.childNodes
        for (i in 0 until childNodes.length) {
            val child = childNodes.item(i) ?: continue
            if (child.nodeType == Node.ELEMENT_NODE) {
                hasElementChild = true
                break
            }
        }
        if (!hasElementChild) return

        for (i in childNodes.length - 1 downTo 0) {
            val child = childNodes.item(i) ?: continue
            when (child.nodeType) {
                Node.TEXT_NODE -> {
                    if (child.nodeValue.isNullOrBlank()) {
                        parent.removeChild(child)
                    }
                }

                Node.ELEMENT_NODE -> {
                    stripIndentationTextNodes(child as Element)
                }
            }
        }
    }
}
