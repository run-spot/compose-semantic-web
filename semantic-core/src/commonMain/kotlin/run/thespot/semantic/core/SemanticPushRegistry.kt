package run.thespot.semantic.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.TraversableNode
import androidx.compose.ui.node.TraversableNode.Companion.TraverseDescendantsAction
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.findNearestAncestor
import androidx.compose.ui.node.traverseDescendants
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity

/**
 * Bidirectional binding between a Compose text input composable and a native HTML `<input>` or
 * `<textarea>` overlay element.
 *
 * Enables native browser IME composition (including Korean/CJK), browser autofill, password
 * managers, mobile virtual keyboards, and native clipboard actions over the Compose canvas.
 */
@Immutable
data class SemanticInputBinding(
    val value: String,
    val onValueChange: (String) -> Unit,
    val placeholder: String? = null,
    val inputType: String = "text",
    val isMultiline: Boolean = false,
    val isReadOnly: Boolean = false,
    val autocomplete: String? = null,
)

/**
 * Live entry tracked by [SemanticRegistry] for a single attached [HtmlSemanticPushNode].
 */
class SemanticNodeEntry internal constructor(
    spec: HtmlSemanticSpec,
    onClick: (() -> Unit)? = null,
    inputBinding: SemanticInputBinding? = null,
) {
    /** Current semantic specification for this node. */
    var spec: HtmlSemanticSpec = spec
        internal set

    /** Latest viewport-relative layout bounds reported via `LayoutAwareModifierNode.onPlaced`. */
    var bounds: SemanticBounds? = null
        internal set

    /** Optional click handler bridged directly from Compose without needing `SemanticsOwner`. */
    var onClick: (() -> Unit)? = onClick
        internal set

    /** Optional bidirectional text input binding for native HTML input overlays. */
    var inputBinding: SemanticInputBinding? = inputBinding
        internal set

    /** Assigned deterministic `data-cmp-id` from the latest [SemanticRegistry.snapshot] pass. */
    var assignedId: String = ""
        internal set

    internal var parent: SemanticNodeEntry? = null
    internal val children: MutableList<SemanticNodeEntry> = mutableListOf()
    internal var attached: Boolean = false
}

/**
 * Immutable snapshot produced by [SemanticRegistry.snapshot] combining the extracted
 * [HtmlSemanticNode] tree with live coordinate, click-handler, and native-input lookup tables.
 */
class RegisteredSemanticSnapshot(
    val tree: HtmlSemanticNode,
    val boundsById: Map<String, SemanticBounds>,
    val clickHandlersById: Map<String, () -> Unit>,
    val inputBindingsById: Map<String, SemanticInputBinding>,
    val version: Long,
)

/**
 * Push-based, platform-agnostic semantic tree registry populated directly from Compose UI's live
 * [Modifier.Node] lifecycle inside any composition host — including `ComposeViewport` on `wasmJs`.
 *
 * Unlike external `SemanticsOwner` polling, nodes push attach, detach, spec, and layout-coordinate
 * updates directly into this registry so runtimes can coalesce DOM and CSS transform patches only
 * when state actually changes.
 */
class SemanticRegistry {
    private val roots: MutableList<SemanticNodeEntry> = mutableListOf()
    private val changeListeners: MutableList<() -> Unit> = mutableListOf()
    private val boundsListeners: MutableList<(String, SemanticBounds) -> Unit> = mutableListOf()

    /** Monotonically increasing revision incremented on structural or attribute changes. */
    var version: Long = 0L
        private set

    /** Monotonically increasing revision incremented on pure layout/coordinate updates. */
    var boundsVersion: Long = 0L
        private set

    /** True when the tree has structural or attribute changes pending since the last [snapshot]. */
    var isDirty: Boolean = false
        private set

    /** Number of top-level semantic root entries currently registered. */
    val rootCount: Int
        get() = roots.size

    /**
     * Subscribes [listener] to structural or spec changes. Returns an unsubscribe handle.
     */
    fun addChangeListener(listener: () -> Unit): () -> Unit {
        changeListeners.add(listener)
        return { changeListeners.remove(listener) }
    }

    /**
     * Subscribes [listener] to fast-path layout coordinate updates (`data-cmp-id`, new bounds)
     * without triggering a full DOM diff. Returns an unsubscribe handle.
     */
    fun addBoundsChangeListener(listener: (String, SemanticBounds) -> Unit): () -> Unit {
        boundsListeners.add(listener)
        return { boundsListeners.remove(listener) }
    }

    /** Registers [entry] under [parent] (or as a root entry when [parent] is `null`). */
    fun register(entry: SemanticNodeEntry, parent: SemanticNodeEntry?) {
        if (entry.attached) {
            if (entry.parent === parent) return
            detachFromParent(entry)
        }
        entry.parent = parent
        entry.attached = true
        if (parent != null) {
            parent.children.add(entry)
        } else {
            roots.add(entry)
        }
        markDirty()
    }

    /** Unregisters [entry] and promotes any still-attached children safely out of the detached link. */
    fun unregister(entry: SemanticNodeEntry) {
        if (!entry.attached) return
        detachFromParent(entry)
        entry.attached = false
        entry.parent = null
        markDirty()
    }

    /** Updates [entry]'s spec, click callback, and input binding; marks dirty only when changed. */
    fun update(
        entry: SemanticNodeEntry,
        spec: HtmlSemanticSpec,
        onClick: (() -> Unit)?,
        inputBinding: SemanticInputBinding?,
    ) {
        val specChanged = entry.spec != spec
        val inputChanged = entry.inputBinding != inputBinding
        entry.spec = spec
        entry.onClick = onClick
        entry.inputBinding = inputBinding
        if (specChanged || inputChanged) {
            markDirty()
        }
    }

    /** Updates [entry]'s viewport bounds; notifies fast-path bounds listeners when changed. */
    fun updateBounds(entry: SemanticNodeEntry, bounds: SemanticBounds) {
        if (bounds.isEmpty || bounds.approximatelyEquals(entry.bounds)) return
        entry.bounds = bounds
        boundsVersion++
        val id = entry.assignedId
        if (id.isNotEmpty()) {
            for (listener in boundsListeners.toList()) {
                listener(id, bounds)
            }
        }
    }

    /**
     * Builds an immutable [RegisteredSemanticSnapshot] from the currently attached tree, assigns
     * deterministic `data-cmp-id` values, and clears [isDirty].
     */
    fun snapshot(): RegisteredSemanticSnapshot {
        val rootNode = HtmlSemanticNode(spec = null)
        val entryPairs = mutableListOf<Pair<HtmlSemanticNode, SemanticNodeEntry>>()
        for (child in roots) {
            if (child.attached) {
                rootNode.children.add(buildNode(child, entryPairs))
            }
        }
        SemanticId.assign(rootNode)

        val boundsById = LinkedHashMap<String, SemanticBounds>(entryPairs.size)
        val clickHandlersById = LinkedHashMap<String, () -> Unit>()
        val inputBindingsById = LinkedHashMap<String, SemanticInputBinding>()

        for ((htmlNode, entry) in entryPairs) {
            val id = htmlNode.id
            entry.assignedId = id
            entry.bounds?.let { boundsById[id] = it }
            entry.onClick?.let { clickHandlersById[id] = it }
            entry.inputBinding?.let { inputBindingsById[id] = it }
        }

        isDirty = false
        return RegisteredSemanticSnapshot(
            tree = rootNode,
            boundsById = boundsById,
            clickHandlersById = clickHandlersById,
            inputBindingsById = inputBindingsById,
            version = version,
        )
    }

    private fun buildNode(
        entry: SemanticNodeEntry,
        pairs: MutableList<Pair<HtmlSemanticNode, SemanticNodeEntry>>,
    ): HtmlSemanticNode {
        val enrichedSpec = enrichInputSpec(entry.spec, entry.inputBinding)
        val node = HtmlSemanticNode(spec = enrichedSpec, bounds = entry.bounds)
        pairs.add(node to entry)
        for (child in entry.children) {
            if (child.attached) {
                node.children.add(buildNode(child, pairs))
            }
        }
        return node
    }

    private fun enrichInputSpec(
        spec: HtmlSemanticSpec,
        binding: SemanticInputBinding?,
    ): HtmlSemanticSpec {
        if (binding == null) return spec
        val mergedAttrs = LinkedHashMap<String, String>(spec.attributes)
        if (!binding.isMultiline && "type" !in mergedAttrs) {
            mergedAttrs["type"] = binding.inputType
        }
        if (!binding.placeholder.isNullOrEmpty() && "placeholder" !in mergedAttrs) {
            mergedAttrs["placeholder"] = binding.placeholder
        }
        if (!binding.isMultiline && binding.value.isNotEmpty() && "value" !in mergedAttrs) {
            mergedAttrs["value"] = binding.value
        }
        if (binding.isReadOnly) {
            mergedAttrs["readonly"] = "readonly"
        }
        if (!binding.autocomplete.isNullOrEmpty() && "autocomplete" !in mergedAttrs) {
            mergedAttrs["autocomplete"] = binding.autocomplete
        }
        return spec.copy(
            text = if (binding.isMultiline) binding.value.takeIf { it.isNotEmpty() } else spec.text,
            attributes = mergedAttrs,
        )
    }

    private fun detachFromParent(entry: SemanticNodeEntry) {
        val currentParent = entry.parent
        if (currentParent != null) {
            currentParent.children.remove(entry)
        } else {
            roots.remove(entry)
        }
    }

    private fun markDirty() {
        version++
        isDirty = true
        for (listener in changeListeners.toList()) {
            listener()
        }
    }
}

/**
 * CompositionLocal carrying the active [SemanticRegistry], or `null` when no semantic host is
 * mounted (zero runtime overhead on Android/iOS/Desktop hosts that do not attach a registry).
 */
val LocalSemanticRegistry = staticCompositionLocalOf<SemanticRegistry?> { null }

/**
 * Provides [registry] to all `Modifier.htmlSemantic(...)` descendants in [content].
 */
@Composable
fun SemanticRegistryProvider(
    registry: SemanticRegistry,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalSemanticRegistry provides registry) {
        content()
    }
}

internal const val HTML_SEMANTIC_TRAVERSE_KEY: String = "run.thespot.semantic.core.HtmlSemanticPushNode"

internal data class HtmlSemanticPushElement(
    val spec: HtmlSemanticSpec,
    val onClick: (() -> Unit)?,
    val inputBinding: SemanticInputBinding?,
) : ModifierNodeElement<HtmlSemanticPushNode>() {
    override fun create(): HtmlSemanticPushNode = HtmlSemanticPushNode(
        spec = spec,
        onClick = onClick,
        inputBinding = inputBinding,
    )

    override fun update(node: HtmlSemanticPushNode) {
        node.updateSpec(spec = spec, onClick = onClick, inputBinding = inputBinding)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "htmlSemantic"
        properties["tag"] = spec.tag
        properties["key"] = spec.key
    }
}

internal class HtmlSemanticPushNode(
    private var spec: HtmlSemanticSpec,
    private var onClick: (() -> Unit)?,
    private var inputBinding: SemanticInputBinding?,
) : Modifier.Node(),
    TraversableNode,
    LayoutAwareModifierNode,
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode {

    override val traverseKey: Any = HTML_SEMANTIC_TRAVERSE_KEY

    private var registry: SemanticRegistry? = null
    internal var entry: SemanticNodeEntry? = null
        private set

    override fun onAttach() {
        val activeRegistry = currentValueOf(LocalSemanticRegistry) ?: return
        registry = activeRegistry
        val ancestor = findNearestAncestor(HTML_SEMANTIC_TRAVERSE_KEY) as? HtmlSemanticPushNode
        val nodeEntry = SemanticNodeEntry(
            spec = spec,
            onClick = onClick,
            inputBinding = inputBinding,
        )
        entry = nodeEntry
        activeRegistry.register(nodeEntry, ancestor?.entry)

        // Compose UI attaches modifier nodes bottom-up in some composition paths: adopt any
        // already-attached direct semantic descendants whose parent was not yet attached.
        traverseDescendants(HTML_SEMANTIC_TRAVERSE_KEY) { descendant ->
            val childNode = descendant as? HtmlSemanticPushNode
            val childEntry = childNode?.entry
            if (childEntry != null && childEntry !== nodeEntry) {
                activeRegistry.register(childEntry, nodeEntry)
                TraverseDescendantsAction.SkipSubtreeAndContinueTraversal
            } else {
                TraverseDescendantsAction.ContinueTraversal
            }
        }
    }

    override fun onDetach() {
        val activeRegistry = registry
        val nodeEntry = entry
        if (activeRegistry != null && nodeEntry != null) {
            activeRegistry.unregister(nodeEntry)
        }
        entry = null
        registry = null
    }

    override fun onPlaced(coordinates: LayoutCoordinates) {
        reportBounds(coordinates)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        reportBounds(coordinates)
    }

    private fun reportBounds(coordinates: LayoutCoordinates) {
        val activeRegistry = registry ?: return
        val nodeEntry = entry ?: return
        if (!coordinates.isAttached) return
        val rect = runCatching { coordinates.boundsInWindow() }.getOrNull() ?: return
        val rawDensity = runCatching { currentValueOf(LocalDensity).density }.getOrDefault(1f)
        val density = if (rawDensity.isFinite() && rawDensity > 0f) rawDensity else 1f
        val width = rect.width / density
        val height = rect.height / density
        if (width <= 0f || height <= 0f || width.isNaN() || height.isNaN()) return
        activeRegistry.updateBounds(
            nodeEntry,
            SemanticBounds(
                left = rect.left / density,
                top = rect.top / density,
                width = width,
                height = height,
            ),
        )
    }

    fun updateSpec(
        spec: HtmlSemanticSpec,
        onClick: (() -> Unit)?,
        inputBinding: SemanticInputBinding?,
    ) {
        this.spec = spec
        this.onClick = onClick
        this.inputBinding = inputBinding
        val activeRegistry = registry ?: return
        val nodeEntry = entry ?: return
        activeRegistry.update(
            entry = nodeEntry,
            spec = spec,
            onClick = onClick,
            inputBinding = inputBinding,
        )
    }
}
