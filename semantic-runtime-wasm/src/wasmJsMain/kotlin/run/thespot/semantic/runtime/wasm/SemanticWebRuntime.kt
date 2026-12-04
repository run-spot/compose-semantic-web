package run.thespot.semantic.runtime.wasm

import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import run.thespot.semantic.core.ExtractedSemantics
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.SemanticDomDiff
import run.thespot.semantic.core.SemanticDomOperation
import run.thespot.semantic.core.SemanticElementDescriptor
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticHydration
import run.thespot.semantic.core.signature

/**
 * Options configuring how [attachSemanticRuntime] and [attachSemanticRegistry] locate and wire
 * `#semantic-root`.
 *
 * @property rootElementId DOM `id` of the semantic container emitted by `:semantic-ssg`.
 * @property enableActivationBridge Whether to install the delegated click bridge to dispatch
 *   DOM activations back to Compose click callbacks.
 * @property syncOverlayCoordinates Whether to synchronize Compose layout coordinates (`SemanticBounds`)
 *   and overlay styles (`SemanticOverlayMode`) onto hydrated DOM elements via
 *   [SemanticOverlayController]. Defaults to `false` to preserve legacy layout behavior.
 */
data class SemanticRuntimeOptions(
    val rootElementId: String = "semantic-root",
    val enableActivationBridge: Boolean = true,
    val syncOverlayCoordinates: Boolean = false,
    val deferVisualTakeover: Boolean = false,
    val extractionPolicy: SemanticExtractionPolicy = SemanticExtractionPolicy.ExplicitOnly,
)

/**
 * Summary of a single hydration or incremental update pass performed by [SemanticWebRuntime].
 *
 * @property operations DOM mutations applied during the pass (empty on no-op frames).
 * @property reusedIds Existing element ids kept in place without recreating DOM nodes.
 * @property createdIds New element ids inserted into the DOM.
 * @property replacedIds Existing element ids whose HTML tag changed and was swapped in place.
 * @property removedIds Stale element ids removed from the DOM.
 */
data class SemanticPatchResult(
    val operations: List<SemanticDomOperation>,
    val reusedIds: List<String>,
    val createdIds: List<String>,
    val replacedIds: List<String>,
    val removedIds: List<String>,
)

/**
 * Manages hydration and incremental DOM patching of a semantic container [root] from extracted
 * Compose semantics trees.
 */
class SemanticWebRuntime(
    private val root: Element,
    private val document: Document = requireNotNull(root.ownerDocument) {
        "Semantic root element must belong to a Document"
    },
    private val enableActivationBridge: Boolean = true,
) {
    private val patcher = SemanticDomPatcher(document, root)
    private val index = LinkedHashMap<String, Element>()
    private var lastTree: HtmlSemanticNode? = null
    private var lastSignature: String? = null
    private var activationBridge: SemanticActivationBridge? = null

    /**
     * Hydrates [root]'s existing SSG markup against [extracted].
     *
     * Existing elements whose `data-cmp-id` and HTML tag already match are reused in place without
     * recreation, mismatched tags are swapped in place, missing elements are created, and stale
     * elements are removed.
     */
    fun hydrate(extracted: ExtractedSemantics): SemanticPatchResult {
        stripIndentationTextNodes(root)
        index.clear()
        val existing = LinkedHashMap<String, SemanticElementDescriptor>()
        scanExistingElements(root, existing)

        val readTree = SemanticDomTreeReader.read(root)
        val plan = SemanticHydration.plan(extracted.tree, existing)
        val operations = SemanticDomDiff.diff(readTree, extracted.tree)
        patcher.apply(operations, index)

        lastTree = extracted.tree.snapshot()
        lastSignature = extracted.tree.signature()

        if (enableActivationBridge) {
            val bridge = activationBridge
            if (bridge == null) {
                activationBridge = SemanticActivationBridge(root, extracted.nodesById).also {
                    it.install()
                }
            } else {
                bridge.updateNodes(extracted.nodesById)
            }
        }

        return SemanticPatchResult(
            operations = operations,
            reusedIds = plan.reused,
            createdIds = plan.created,
            replacedIds = plan.replaced,
            removedIds = plan.removed,
        )
    }

    /**
     * Applies an incremental update from the previous hydrated tree to [extracted].
     *
     * When [extracted]'s tree signature matches the previous pass, no DOM mutations are performed
     * and an empty [SemanticPatchResult] is returned while refreshing the activation bridge node
     * references.
     */
    fun update(extracted: ExtractedSemantics): SemanticPatchResult {
        val previousTree = lastTree ?: return hydrate(extracted)
        val nextSignature = extracted.tree.signature()
        if (nextSignature == lastSignature) {
            activationBridge?.updateNodes(extracted.nodesById)
            return EMPTY_RESULT
        }

        val existing = LinkedHashMap<String, SemanticElementDescriptor>(index.size)
        for ((id, element) in index) {
            existing[id] = SemanticElementDescriptor(
                tag = element.tagName.lowercase(),
                text = element.textContent?.trim()?.takeIf { it.isNotEmpty() },
            )
        }
        val plan = SemanticHydration.plan(extracted.tree, existing)
        val operations = SemanticDomDiff.diff(previousTree, extracted.tree)
        patcher.apply(operations, index)

        lastTree = extracted.tree.snapshot()
        lastSignature = nextSignature
        activationBridge?.updateNodes(extracted.nodesById)

        return SemanticPatchResult(
            operations = operations,
            reusedIds = plan.reused,
            createdIds = plan.created,
            replacedIds = plan.replaced,
            removedIds = plan.removed,
        )
    }

    /** Detaches the activation bridge and releases runtime listeners. */
    fun close() {
        activationBridge?.close()
        activationBridge = null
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

    // SSG output is pretty-printed with whitespace-only indentation text nodes between elements.
    // Removing purely blank text nodes aligns live DOM child indices with HtmlSemanticDomModel
    // without touching any semantic element or visible text node.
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
