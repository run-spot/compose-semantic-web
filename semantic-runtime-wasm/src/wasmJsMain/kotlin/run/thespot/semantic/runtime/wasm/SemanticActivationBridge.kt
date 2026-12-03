package run.thespot.semantic.runtime.wasm

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import org.w3c.dom.Element
import org.w3c.dom.Node
import org.w3c.dom.events.Event

/**
 * Bridges browser activation events on hydrated semantic elements inside [root] back to Compose's
 * [SemanticsActions.OnClick] callbacks.
 *
 * A single delegated `click` listener is installed on [root]. Keyboard activation requires no
 * separate handler because native `<button>` and `<a href>` elements dispatch a `click` event on
 * Enter and Space. When a semantic node has no `OnClick` action (for example a plain `<a href>`
 * link), the event is left untouched so native browser navigation continues to work.
 */
class SemanticActivationBridge(
    private val root: Element,
    private var nodesById: Map<String, SemanticsNode>,
) {
    private var installed = false
    private val clickListener: (Event) -> Unit = { event -> handleClick(event) }

    /** Installs the delegated `click` listener on [root] if not already installed. */
    fun install() {
        if (installed) return
        root.addEventListener("click", clickListener)
        installed = true
    }

    /** Replaces the live `data-cmp-id` to [SemanticsNode] lookup map after a semantics sync. */
    fun updateNodes(nodesById: Map<String, SemanticsNode>) {
        this.nodesById = nodesById
    }

    /** Detaches the delegated `click` listener from [root]. */
    fun close() {
        if (!installed) return
        root.removeEventListener("click", clickListener)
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
}
