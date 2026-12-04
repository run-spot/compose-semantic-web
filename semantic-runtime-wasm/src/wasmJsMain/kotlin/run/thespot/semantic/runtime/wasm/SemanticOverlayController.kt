package run.thespot.semantic.runtime.wasm

import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.css.CSSStyleDeclaration
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.RegisteredSemanticSnapshot
import run.thespot.semantic.core.SemanticBounds
import run.thespot.semantic.core.SemanticOverlayMode
import run.thespot.semantic.core.SemanticStyleHint
import run.thespot.semantic.core.walk

/**
 * Synchronizes viewport-relative layout bounds ([SemanticBounds]) and overlay interaction styles
 * ([SemanticOverlayMode]) onto hydrated DOM elements inside `#semantic-root`.
 *
 * Uses CSS `transform: translate3d(...)` and explicit dimensions so layout/scroll movements can
 * update element coordinates on the fast path ([updateBounds]) without triggering structural DOM
 * diffs or recreating nodes.
 *
 * Strictly obeys the zero-cloaking invariant: never sets `display: none`, `visibility: hidden`, or
 * `aria-hidden="true"`, and never writes raw HTML via `innerHTML`, `outerHTML`, or
 * `insertAdjacentHTML`.
 */
class SemanticOverlayController(
    private val root: Element,
    private val deferVisualTakeover: Boolean = false,
) {
    private val trackedElements = LinkedHashMap<String, Element>()
    private val trackedBounds = LinkedHashMap<String, SemanticBounds>()
    private var rootConfigured = false
    private var takeoverReady = !deferVisualTakeover
    private var pendingTakeoverFrame1: Int? = null
    private var pendingTakeoverFrame2: Int? = null
    private var deferredSnapshot: RegisteredSemanticSnapshot? = null
    private var closed = false

    /**
     * Synchronizes overlay interaction styles and initial layout bounds for every semantic element
     * in [snapshot] using [elementsById], refreshing the internal element lookup table used by
     * [updateBounds].
     */
    fun syncAll(
        snapshot: RegisteredSemanticSnapshot,
        elementsById: Map<String, Element>,
    ) {
        if (closed) return
        trackedElements.clear()
        trackedElements.putAll(elementsById)

        if (!takeoverReady) {
            deferredSnapshot = snapshot
            scheduleDeferredTakeover()
            return
        }

        applyAllNow(snapshot, elementsById)
    }

    private fun scheduleDeferredTakeover() {
        if (pendingTakeoverFrame1 != null || pendingTakeoverFrame2 != null || closed) return
        // Wait two animation frames so ComposeViewport's first Skiko WebGL frame has painted
        // underneath before switching `#semantic-root` from styled SSG to transparent overlay.
        pendingTakeoverFrame1 = window.requestAnimationFrame {
            pendingTakeoverFrame1 = null
            if (closed) return@requestAnimationFrame
            pendingTakeoverFrame2 = window.requestAnimationFrame {
                pendingTakeoverFrame2 = null
                if (closed) return@requestAnimationFrame
                takeoverReady = true
                val latest = deferredSnapshot
                deferredSnapshot = null
                if (latest != null) {
                    applyAllNow(latest, trackedElements)
                }
            }
        }
    }

    private fun applyAllNow(
        snapshot: RegisteredSemanticSnapshot,
        elementsById: Map<String, Element>,
    ) {
        val mergedBounds = LinkedHashMap<String, SemanticBounds>(trackedBounds)
        mergedBounds.putAll(snapshot.boundsById)
        trackedBounds.clear()

        if (mergedBounds.isNotEmpty()) {
            ensureRootOverlayContainer()
        }

        for (node in snapshot.tree.walk()) {
            val spec = node.spec ?: continue
            val id = node.id
            if (id.isEmpty()) continue
            val element = elementsById[id] as? HTMLElement ?: continue

            val styleHint = spec.style
            val mode = styleHint?.overlayMode ?: SemanticOverlayMode.Auto
            val isInteractive = id in snapshot.clickHandlersById || id in snapshot.inputBindingsById
            applyOverlayMode(
                element = element,
                mode = mode,
                tag = spec.tag,
                styleHint = styleHint,
                isInteractive = isInteractive,
            )

            val bounds = mergedBounds[id] ?: node.bounds
            if (bounds != null) {
                trackedBounds[id] = bounds
                applyBounds(element, bounds)
            }
        }
    }

    /**
     * Fast-path coordinate update for a single hydrated element identified by [id].
     *
     * Applies GPU-composited `transform: translate3d(...)`, `width`, and `height` styles directly
     * without running a DOM diff or recreating nodes. Returns `true` when the element was found
     * and [bounds] were valid.
     */
    fun updateBounds(id: String, bounds: SemanticBounds): Boolean {
        if (closed) return false
        trackedBounds[id] = bounds
        if (!takeoverReady) return false
        val element = trackedElements[id] as? HTMLElement ?: return false
        val applied = applyBounds(element, bounds)
        if (applied) {
            ensureRootOverlayContainer()
        }
        return applied
    }

    /** Releases cached element references. */
    fun close() {
        closed = true
        pendingTakeoverFrame1?.let { window.cancelAnimationFrame(it) }
        pendingTakeoverFrame2?.let { window.cancelAnimationFrame(it) }
        pendingTakeoverFrame1 = null
        pendingTakeoverFrame2 = null
        deferredSnapshot = null
        trackedElements.clear()
        trackedBounds.clear()
        rootConfigured = false
    }

    private fun ensureRootOverlayContainer() {
        if (rootConfigured) return
        val rootHtml = root as? HTMLElement ?: return
        rootHtml.setAttribute("data-semantic-hydrated", "true")
        val rootStyle = rootHtml.style
        rootStyle.setProperty("position", "fixed")
        rootStyle.setProperty("left", "0")
        rootStyle.setProperty("top", "0")
        rootStyle.setProperty("width", "100%")
        rootStyle.setProperty("height", "100%")
        rootStyle.setProperty("max-width", "none")
        rootStyle.setProperty("margin", "0")
        rootStyle.setProperty("padding", "0")
        rootStyle.setProperty("display", "block")
        rootStyle.setProperty("gap", "0")
        rootStyle.setProperty("pointer-events", "none")
        rootStyle.setProperty("color", "transparent")
        rootStyle.setProperty("z-index", "1")
        rootConfigured = true
    }

    private fun applyBounds(element: HTMLElement, bounds: SemanticBounds): Boolean {
        if (bounds.isEmpty) return false
        if (!bounds.left.isFinite() ||
            !bounds.top.isFinite() ||
            !bounds.width.isFinite() ||
            !bounds.height.isFinite()
        ) {
            return false
        }

        // Subtract nearest positioned semantic ancestor's viewport origin so nested elements with
        // `transform` containing blocks land at their exact viewport coordinates without double offset.
        val ancestorOrigin = findPositionedAncestorBounds(element)
        val relativeLeft = if (ancestorOrigin != null) bounds.left - ancestorOrigin.left else bounds.left
        val relativeTop = if (ancestorOrigin != null) bounds.top - ancestorOrigin.top else bounds.top

        val style = element.style
        style.setProperty("position", "absolute")
        style.setProperty("left", "0")
        style.setProperty("top", "0")
        style.setProperty("margin", "0")
        style.setProperty("min-height", "0")
        style.setProperty("transform-origin", "0 0")
        style.setProperty(
            "transform",
            "translate3d(${formatPx(relativeLeft)}, ${formatPx(relativeTop)}, 0)",
        )
        style.setProperty("width", formatPx(bounds.width))
        style.setProperty("height", formatPx(bounds.height))
        style.setProperty("box-sizing", "border-box")
        return true
    }

    private fun findPositionedAncestorBounds(element: HTMLElement): SemanticBounds? {
        var current = element.parentNode
        while (current != null && current !== root) {
            val parentEl = current as? Element
            val parentId = parentEl?.getAttribute("data-cmp-id")
            if (!parentId.isNullOrEmpty()) {
                val parentBounds = trackedBounds[parentId]
                if (parentBounds != null) return parentBounds
            }
            current = current.parentNode
        }
        return null
    }

    private fun applyOverlayMode(
        element: HTMLElement,
        mode: SemanticOverlayMode,
        tag: HtmlTag,
        styleHint: SemanticStyleHint?,
        isInteractive: Boolean,
    ) {
        val style = element.style
        when (mode) {
            SemanticOverlayMode.TransparentText -> {
                style.setProperty("color", "transparent")
                style.setProperty("user-select", "text")
                style.setProperty("-webkit-user-select", "text")
                style.setProperty("pointer-events", "auto")
                style.setProperty("background-color", "transparent")
                style.setProperty("border", "none")
                style.setProperty("box-shadow", "none")
                style.setProperty("margin", "0")
                style.setProperty("padding", "0")
                style.setProperty("list-style", "none")
                applyStyleHints(style, styleHint, includeColor = false, includeBackground = false)
            }

            SemanticOverlayMode.InteractiveInput -> {
                applyInteractiveInputStyle(style, styleHint)
            }

            SemanticOverlayMode.PointerPassThrough -> {
                style.setProperty("pointer-events", "none")
                style.setProperty("color", "transparent")
                style.setProperty("background-color", "transparent")
                style.setProperty("border", "none")
                style.setProperty("box-shadow", "none")
                style.setProperty("margin", "0")
                style.setProperty("padding", "0")
                style.setProperty("list-style", "none")
                applyStyleHints(style, styleHint, includeColor = false, includeBackground = false)
            }

            SemanticOverlayMode.Auto -> {
                when {
                    tag == HtmlTag.Input || tag == HtmlTag.Textarea || tag == HtmlTag.Select -> {
                        applyInteractiveInputStyle(style, styleHint)
                    }

                    isInteractive || tag.isNativelyInteractive() -> {
                        style.setProperty("pointer-events", "auto")
                        style.setProperty("color", "transparent")
                        style.setProperty("background-color", "transparent")
                        style.setProperty("border", "none")
                        style.setProperty("box-shadow", "none")
                        style.setProperty("padding", "0")
                        style.setProperty("margin", "0")
                        style.setProperty("text-decoration", "none")
                        style.setProperty("appearance", "none")
                        style.setProperty("-webkit-appearance", "none")
                        style.setProperty("cursor", "pointer")
                        applyStyleHints(style, styleHint, includeColor = false, includeBackground = false)
                    }

                    else -> {
                        style.setProperty("pointer-events", "none")
                        style.setProperty("color", "transparent")
                        style.setProperty("background-color", "transparent")
                        style.setProperty("border", "none")
                        style.setProperty("box-shadow", "none")
                        style.setProperty("margin", "0")
                        style.setProperty("padding", "0")
                        style.setProperty("list-style", "none")
                        applyStyleHints(style, styleHint, includeColor = false, includeBackground = false)
                    }
                }
            }
        }
    }

    private fun applyInteractiveInputStyle(
        style: CSSStyleDeclaration,
        styleHint: SemanticStyleHint?,
    ) {
        style.setProperty("pointer-events", "auto")
        style.setProperty("user-select", "text")
        style.setProperty("-webkit-user-select", "text")
        style.setProperty("background-color", "transparent")
        style.setProperty("color", "transparent")
        style.setProperty("caret-color", "#0066FF")
        style.setProperty("border", "none")
        style.setProperty("box-shadow", "none")
        style.setProperty("outline", "none")
        style.setProperty("margin", "0")
        style.setProperty("box-sizing", "border-box")
        applyStyleHints(style, styleHint, includeColor = false, includeBackground = false, includePadding = true)
    }

    private fun applyStyleHints(
        style: CSSStyleDeclaration,
        hint: SemanticStyleHint?,
        includeColor: Boolean,
        includeBackground: Boolean,
        includePadding: Boolean = false,
    ) {
        if (hint == null) return
        hint.fontSizePx?.takeIf { it.isFinite() && it > 0f }?.let {
            style.setProperty("font-size", formatPx(it))
        }
        hint.fontWeight?.takeIf { it in 1..1000 }?.let {
            style.setProperty("font-weight", it.toString())
        }
        hint.lineHeightPx?.takeIf { it.isFinite() && it > 0f }?.let {
            style.setProperty("line-height", formatPx(it))
        }
        if (includePadding) {
            hint.paddingPx?.takeIf { it.isFinite() && it >= 0f }?.let {
                style.setProperty("padding", formatPx(it))
            }
        }
        hint.borderRadiusPx?.takeIf { it.isFinite() && it >= 0f }?.let {
            style.setProperty("border-radius", formatPx(it))
        }
        hint.textAlign?.trim()?.lowercase()?.takeIf { it in ALLOWED_TEXT_ALIGNS }?.let {
            style.setProperty("text-align", it)
        }
        if (includeColor) {
            hint.color?.let(::sanitizeCssColor)?.let {
                style.setProperty("color", it)
            }
        }
        if (includeBackground) {
            hint.backgroundColor?.let(::sanitizeCssColor)?.let {
                style.setProperty("background-color", it)
            }
        }
    }

    private fun HtmlTag.isNativelyInteractive(): Boolean =
        this == HtmlTag.A ||
            this == HtmlTag.Button ||
            this == HtmlTag.Input ||
            this == HtmlTag.Textarea ||
            this == HtmlTag.Select ||
            this == HtmlTag.Option ||
            this == HtmlTag.Label

    private fun formatPx(value: Float): String {
        val intValue = value.toInt()
        return if (value == intValue.toFloat()) {
            "${intValue}px"
        } else {
            "${value}px"
        }
    }

    private fun sanitizeCssColor(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (lower.contains("url(") || lower.contains("expression(")) return null
        for (ch in trimmed) {
            if (ch == ';' || ch == '{' || ch == '}' || ch == '\n' || ch == '\r') {
                return null
            }
        }
        return trimmed
    }

    private companion object {
        val ALLOWED_TEXT_ALIGNS = setOf("left", "right", "center", "justify", "start", "end")
    }
}
