package run.thespot.semantic.dom

import androidx.compose.runtime.AbstractApplier
import run.thespot.semantic.core.HtmlAttributePolicy
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SafeUrl
import run.thespot.semantic.core.SemanticId

/**
 * Platform-neutral handle passed to `CanvasIsland`'s `onMount` callback when the `<canvas>`
 * element is mounted in a host environment.
 *
 * On WasmJS, the runtime passes a `BrowserCanvasElement` subclass exposing the live
 * `org.w3c.dom.HTMLCanvasElement` across Kotlin/Wasm's `Any`/`JsAny` boundary.
 */
open class DomMountedCanvas(
    val islandId: String,
    val widthPx: Int,
    val heightPx: Int,
)

/**
 * Virtual DOM node hierarchy managed directly by Compose Runtime via [DomNodeApplier].
 *
 * Both JVM SSR (`DomSsrRenderer`) and WasmJS live hydration (`DomWebRenderer`) compose into this
 * exact node tree and assign deterministic `data-cmp-id` values with [DomRootNode.assignIds].
 */
sealed class DomNode {
    /** Deterministic `data-cmp-id` path assigned by [DomRootNode.assignIds]. */
    var id: String = ""

    /** Ordered child nodes managed by [DomNodeApplier]. */
    abstract val children: MutableList<DomNode>

    /** Returns an independent deep copy of this subtree (preserving assigned [id] values). */
    abstract fun deepCopy(): DomNode
}

/**
 * Synthetic root container of a composed DOM-first tree.
 *
 * The root itself is not emitted as an HTML element; its children render directly inside the host
 * container (`#dom-root`).
 */
class DomRootNode : DomNode() {
    override val children: MutableList<DomNode> = mutableListOf()

    /**
     * Walks this tree in child order and assigns deterministic `data-cmp-id` values matching
     * [SemanticId] conventions:
     *
     * - Root receives `"c"` ([SemanticId.ROOT_ID]).
     * - Keyed element/island children receive `"${parent.id}-k_<sanitizedKey>"` (with `_<count>`
     *   suffixes on duplicate sibling keys).
     * - Unkeyed element/island children receive `"${parent.id}-<elementIndex>"`.
     */
    fun assignIds() {
        id = SemanticId.ROOT_ID
        assignChildren(this)
    }

    override fun deepCopy(): DomRootNode {
        val copy = DomRootNode()
        copy.id = id
        for (child in children) {
            copy.children.add(child.deepCopy())
        }
        return copy
    }

    private fun assignChildren(parent: DomNode) {
        val usedKeyCounts = HashMap<String, Int>()
        var elementIndex = 0
        for (child in parent.children) {
            val rawKey = when (child) {
                is DomElementNode -> child.modifier.key
                is DomCanvasIslandNode -> child.modifier.key
                is DomTextNode, is DomRootNode -> null
            }
            if (child is DomTextNode) {
                child.id = ""
                continue
            }
            val sanitizedKey = SemanticId.sanitizeKey(rawKey)
            child.id = if (sanitizedKey != null) {
                val count = usedKeyCounts[sanitizedKey] ?: 0
                usedKeyCounts[sanitizedKey] = count + 1
                if (count == 0) {
                    "${parent.id}-k_$sanitizedKey"
                } else {
                    "${parent.id}-k_${sanitizedKey}_$count"
                }
            } else {
                "${parent.id}-$elementIndex"
            }
            elementIndex++
            assignChildren(child)
        }
    }
}

/**
 * Semantic HTML element node with sanitized styles, classes, attributes, and interactive handlers.
 */
class DomElementNode(
    var tag: HtmlTag = HtmlTag.Div,
) : DomNode() {
    var modifier: DomModifier = DomModifier
    var defaultStyles: Map<String, String> = emptyMap()
    var defaultClasses: List<String> = emptyList()
    var extraAttributes: Map<String, String> = emptyMap()
    override val children: MutableList<DomNode> = mutableListOf()

    /**
     * Computes the ordered, fully sanitized HTML attribute map for this element.
     *
     * Shared by both [DomHtmlSerializer] (SSR) and `DomWebRenderer` (WasmJS hydration/patching) so
     * attribute order, CSS serialization, URL sanitization, and [HtmlAttributePolicy] enforcement
     * can never drift apart.
     */
    fun effectiveAttributes(): Map<String, String> {
        val attrs = LinkedHashMap<String, String>()
        if (id.isNotEmpty()) {
            attrs["data-cmp-id"] = id
        }
        modifier.htmlId?.takeIf { it.isNotBlank() }?.let { attrs["id"] = it }

        val pseudoClasses = DomPseudoStyles.classNamesFor(modifier)
        val combinedClasses = mergeClasses(defaultClasses, modifier.classes, pseudoClasses)
        if (combinedClasses.isNotEmpty()) {
            attrs["class"] = combinedClasses.joinToString(" ")
        }

        val inlineStyle = modifier.toInlineCss(defaultStyles)
        if (inlineStyle.isNotEmpty()) {
            attrs["style"] = inlineStyle
        }

        modifier.role?.takeIf { it.isNotBlank() }?.let { attrs["role"] = it }
        modifier.ariaLabel?.takeIf { it.isNotBlank() }?.let { attrs["aria-label"] = it }
        SafeUrl.sanitize(modifier.href)?.let { attrs["href"] = it }
        SafeUrl.sanitize(modifier.src)?.let { attrs["src"] = it }
        modifier.alt?.let { attrs["alt"] = it }

        // Extra semantic attributes (e.g., type, placeholder, value, autocomplete, target, rel)
        // and custom modifier attributes, sorted deterministically by key.
        val customEntries = LinkedHashMap<String, String>()
        for ((name, value) in extraAttributes) {
            if (name in RESERVED_OWNED_ATTRS) continue
            val sanitized = HtmlAttributePolicy.sanitizeValue(name, value) ?: continue
            customEntries[name] = sanitized
        }
        for ((name, value) in modifier.attributes) {
            if (name in RESERVED_OWNED_ATTRS) continue
            val sanitized = HtmlAttributePolicy.sanitizeValue(name, value) ?: continue
            customEntries[name] = sanitized
        }

        for (reserved in ORDERED_FORM_ATTRS) {
            val value = customEntries.remove(reserved)
            if (value != null) {
                attrs[reserved] = value
            }
        }
        for (name in customEntries.keys.sorted()) {
            attrs[name] = customEntries.getValue(name)
        }
        return attrs
    }

    override fun deepCopy(): DomElementNode {
        val copy = DomElementNode(tag = tag)
        copy.id = id
        copy.modifier = modifier
        copy.defaultStyles = LinkedHashMap(defaultStyles)
        copy.defaultClasses = ArrayList(defaultClasses)
        copy.extraAttributes = LinkedHashMap(extraAttributes)
        for (child in children) {
            copy.children.add(child.deepCopy())
        }
        return copy
    }

    private companion object {
        val RESERVED_OWNED_ATTRS = setOf(
            "data-cmp-id",
            "id",
            "class",
            "style",
            "role",
            "aria-label",
            "href",
            "src",
            "alt",
        )
        val ORDERED_FORM_ATTRS = listOf("type", "placeholder", "value")
    }
}

/**
 * Plain text node emitted inside a parent [DomElementNode].
 */
class DomTextNode(
    var text: String = "",
) : DomNode() {
    override val children: MutableList<DomNode> = mutableListOf()

    override fun deepCopy(): DomTextNode = DomTextNode(text = text).also { it.id = id }
}

/**
 * Hybrid escape-hatch node representing a `<canvas>` island embedded inside a DOM-first page.
 *
 * Emits `<canvas data-cmp-id="..." data-cmp-island="..." width="..." height="...">` with optional
 * accessible fallback text and invokes [onMount] on browser platforms once the `<canvas>` element
 * is attached to the document.
 */
class DomCanvasIslandNode(
    var islandId: String = "",
    var widthPx: Int = 300,
    var heightPx: Int = 150,
    var modifier: DomModifier = DomModifier,
    var fallbackText: String? = null,
    var onMount: ((Any) -> Unit)? = null,
) : DomNode() {
    override val children: MutableList<DomNode> = mutableListOf()

    /**
     * Computes the ordered, fully sanitized HTML attribute map for this `<canvas>` island.
     */
    fun effectiveAttributes(): Map<String, String> {
        val attrs = LinkedHashMap<String, String>()
        if (id.isNotEmpty()) {
            attrs["data-cmp-id"] = id
        }
        if (islandId.isNotBlank()) {
            attrs["data-cmp-island"] = islandId
        }
        attrs["width"] = widthPx.coerceAtLeast(0).toString()
        attrs["height"] = heightPx.coerceAtLeast(0).toString()

        modifier.htmlId?.takeIf { it.isNotBlank() }?.let { attrs["id"] = it }

        val pseudoClasses = DomPseudoStyles.classNamesFor(modifier)
        val cleanClasses = mergeClasses(emptyList(), modifier.classes, pseudoClasses)
        if (cleanClasses.isNotEmpty()) {
            attrs["class"] = cleanClasses.joinToString(" ")
        }

        val inlineStyle = modifier.toInlineCss()
        if (inlineStyle.isNotEmpty()) {
            attrs["style"] = inlineStyle
        }

        modifier.role?.takeIf { it.isNotBlank() }?.let { attrs["role"] = it }
        modifier.ariaLabel?.takeIf { it.isNotBlank() }?.let { attrs["aria-label"] = it }

        val customEntries = LinkedHashMap<String, String>()
        for ((name, value) in modifier.attributes) {
            if (name in RESERVED_CANVAS_ATTRS) continue
            val sanitized = HtmlAttributePolicy.sanitizeValue(name, value) ?: continue
            customEntries[name] = sanitized
        }
        for (name in customEntries.keys.sorted()) {
            attrs[name] = customEntries.getValue(name)
        }
        return attrs
    }

    override fun deepCopy(): DomCanvasIslandNode {
        val copy = DomCanvasIslandNode(
            islandId = islandId,
            widthPx = widthPx,
            heightPx = heightPx,
            modifier = modifier,
            fallbackText = fallbackText,
            onMount = onMount,
        )
        copy.id = id
        return copy
    }

    private companion object {
        val RESERVED_CANVAS_ATTRS = setOf(
            "data-cmp-id",
            "data-cmp-island",
            "width",
            "height",
            "id",
            "class",
            "style",
            "role",
            "aria-label",
        )
    }
}

/**
 * Pure Compose Runtime [AbstractApplier] that builds and mutates a [DomNode] tree without Skiko or
 * Compose UI Canvas.
 *
 * @param root The synthetic [DomRootNode] receiving top-level composed nodes.
 * @param onChangesApplied Optional callback invoked in [onEndChanges] after Compose finishes
 *   applying a batch of tree mutations.
 */
class DomNodeApplier(
    root: DomRootNode,
    private val onChangesApplied: (() -> Unit)? = null,
) : AbstractApplier<DomNode>(root) {

    override fun insertTopDown(index: Int, instance: DomNode) {
        current.children.add(index, instance)
    }

    override fun insertBottomUp(index: Int, instance: DomNode) {
        // Nodes are inserted top-down in insertTopDown; intentionally a no-op here.
    }

    override fun remove(index: Int, count: Int) {
        current.children.remove(index, count)
    }

    override fun move(from: Int, to: Int, count: Int) {
        current.children.move(from, to, count)
    }

    override fun onClear() {
        root.children.clear()
    }

    override fun onEndChanges() {
        onChangesApplied?.invoke()
    }
}

private fun mergeClasses(
    defaults: List<String>,
    modifierClasses: List<String>,
    extraClasses: List<String> = emptyList(),
): List<String> {
    if (defaults.isEmpty() && modifierClasses.isEmpty() && extraClasses.isEmpty()) return emptyList()
    val result = ArrayList<String>(defaults.size + modifierClasses.size + extraClasses.size)
    for (raw in defaults) {
        val clean = CssSanitizer.sanitizeClassName(raw) ?: continue
        if (clean !in result) result.add(clean)
    }
    for (raw in modifierClasses) {
        val clean = CssSanitizer.sanitizeClassName(raw) ?: continue
        if (clean !in result) result.add(clean)
    }
    for (raw in extraClasses) {
        val clean = CssSanitizer.sanitizeClassName(raw) ?: continue
        if (clean !in result) result.add(clean)
    }
    return result
}
