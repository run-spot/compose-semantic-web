package run.thespot.semantic.runtime.wasm

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.text.AnnotatedString
import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.Node
import org.w3c.dom.events.Event

/**
 * Bridges browser activation and IME-safe text input events on hydrated semantic elements inside
 * [root] back to Compose's standard [SemanticsActions.OnClick] and [SemanticsActions.SetText]
 * actions.
 *
 * Works uniformly across both explicitly tagged (`Modifier.htmlSemantic`) elements and elements
 * inferred automatically from standard Compose Foundation / UI semantics (Material 3, Montage KMP,
 * Compose Foundation, or custom design systems).
 */
class SemanticActivationBridge(
    private val root: Element,
    private var nodesById: Map<String, SemanticsNode>,
) {
    private var installed = false
    private val imeComposingIds = HashSet<String>()
    private val clickListener: (Event) -> Unit = { event -> handleClick(event) }
    private val inputListener: (Event) -> Unit = { event -> handleInput(event) }
    private val compositionStartListener: (Event) -> Unit = { event -> handleCompositionStart(event) }
    private val compositionEndListener: (Event) -> Unit = { event -> handleCompositionEnd(event) }

    /** Installs the delegated click and IME-safe input listeners on [root] if not already installed. */
    fun install() {
        if (installed) return
        root.addEventListener("click", clickListener)
        root.addEventListener("input", inputListener)
        root.addEventListener("compositionstart", compositionStartListener)
        root.addEventListener("compositionend", compositionEndListener)
        installed = true
    }

    /** Replaces the live `data-cmp-id` to [SemanticsNode] lookup map after a semantics sync. */
    fun updateNodes(nodesById: Map<String, SemanticsNode>) {
        this.nodesById = nodesById
    }

    /** Detaches all delegated listeners from [root]. */
    fun close() {
        if (!installed) return
        root.removeEventListener("click", clickListener)
        root.removeEventListener("input", inputListener)
        root.removeEventListener("compositionstart", compositionStartListener)
        root.removeEventListener("compositionend", compositionEndListener)
        imeComposingIds.clear()
        installed = false
    }

    private fun handleClick(event: Event) {
        var current: Node? = event.target as? Node
        while (current != null) {
            if (current.nodeType == Node.ELEMENT_NODE) {
                val element = current as Element
                val id = element.getAttribute("data-cmp-id")
                if (!id.isNullOrEmpty()) {
                    val semanticsNode = nodesById[id]
                    val action = semanticsNode
                        ?.config
                        ?.getOrElseNullable(SemanticsActions.OnClick) { null }
                        ?.action
                    if (action != null) {
                        action.invoke()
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

    private fun handleCompositionStart(event: Event) {
        val element = event.target as? Element ?: return
        val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() } ?: return
        imeComposingIds.add(id)
    }

    private fun handleCompositionEnd(event: Event) {
        val element = event.target as? Element ?: return
        val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() } ?: return
        imeComposingIds.remove(id)
        dispatchSetText(id, element)
    }

    private fun handleInput(event: Event) {
        val element = event.target as? Element ?: return
        val id = element.getAttribute("data-cmp-id")?.takeIf { it.isNotEmpty() } ?: return
        if (id in imeComposingIds) return
        dispatchSetText(id, element)
    }

    private fun dispatchSetText(id: String, element: Element) {
        val value = when (element.tagName.lowercase()) {
            "input" -> (element as HTMLInputElement).value
            "textarea" -> (element as HTMLTextAreaElement).value
            else -> return
        }
        val setTextAction = nodesById[id]
            ?.config
            ?.getOrElseNullable(SemanticsActions.SetText) { null }
            ?.action
            ?: return
        setTextAction.invoke(AnnotatedString(value))
    }
}
