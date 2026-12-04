package run.thespot.semantic.runtime.wasm

import org.w3c.dom.Element
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import run.thespot.semantic.core.HtmlAttributePolicy
import run.thespot.semantic.core.SemanticInputBinding

/**
 * Manages bidirectional synchronization between Compose [SemanticInputBinding] state and live
 * native HTML `<input>` / `<textarea>` elements inside `#semantic-root`.
 *
 * Tracks per-element IME composition state (`compositionstart` / `compositionend`) so Korean/CJK
 * and other dead-key IME compositions are never overwritten by Compose recompositions while
 * composition is in progress. `onValueChange` is dispatched on `input` events only when not
 * composing, and once on `compositionend` with the committed string.
 */
class SemanticInputOverlay {
    private val activeBindings = LinkedHashMap<String, BoundInputState>()

    /** Number of live `<input>` / `<textarea>` elements currently bound. */
    val boundCount: Int
        get() = activeBindings.size

    /** Returns `true` if the bound input element for [id] is actively in an IME composition. */
    fun isComposing(id: String): Boolean = activeBindings[id]?.isComposing == true

    /**
     * Reconciles active native input bindings against [bindingsById] and the current DOM element
     * index [elementsById].
     *
     * Stale or replaced elements have their listeners detached immediately. Existing elements keep
     * their composition state intact and only synchronize `.value` when `isComposing == false`.
     */
    fun sync(
        bindingsById: Map<String, SemanticInputBinding>,
        elementsById: Map<String, Element>,
    ) {
        val staleIds = mutableListOf<String>()
        for ((id, state) in activeBindings) {
            val currentElement = elementsById[id]
            val stillBound = id in bindingsById &&
                currentElement === state.element &&
                isSupportedInputElement(currentElement)
            if (!stillBound) {
                staleIds.add(id)
            }
        }
        for (id in staleIds) {
            activeBindings.remove(id)?.detach()
        }

        for ((id, binding) in bindingsById) {
            val element = elementsById[id] ?: continue
            if (!isSupportedInputElement(element)) continue

            val existing = activeBindings[id]
            if (existing != null) {
                existing.binding = binding
                syncElementProperties(existing)
            } else {
                val created = createBoundState(element, binding)
                created.attach()
                activeBindings[id] = created
                syncElementProperties(created)
            }
        }
    }

    /** Detaches all DOM event listeners and clears tracked input bindings. */
    fun close() {
        for (state in activeBindings.values) {
            state.detach()
        }
        activeBindings.clear()
    }

    private fun createBoundState(
        element: Element,
        binding: SemanticInputBinding,
    ): BoundInputState {
        lateinit var state: BoundInputState
        val onInput: (Event) -> Unit = {
            if (!state.isComposing) {
                state.binding.onValueChange(readValue(state.element))
            }
        }
        val onCompositionStart: (Event) -> Unit = {
            state.isComposing = true
        }
        val onCompositionEnd: (Event) -> Unit = {
            state.isComposing = false
            state.binding.onValueChange(readValue(state.element))
        }
        state = BoundInputState(
            element = element,
            binding = binding,
            onInput = onInput,
            onCompositionStart = onCompositionStart,
            onCompositionEnd = onCompositionEnd,
        )
        return state
    }

    private fun syncElementProperties(state: BoundInputState) {
        val binding = state.binding
        when (val element = state.element) {
            is HTMLInputElement -> {
                val nextType = binding.inputType.trim().ifEmpty { "text" }
                if (!element.type.equals(nextType, ignoreCase = true)) {
                    element.type = nextType
                }
                if (!state.isComposing && element.value != binding.value) {
                    element.value = binding.value
                }
                val nextPlaceholder = binding.placeholder.orEmpty()
                if (element.placeholder != nextPlaceholder) {
                    element.placeholder = nextPlaceholder
                }
                if (binding.placeholder.isNullOrEmpty()) {
                    element.removeAttribute("placeholder")
                }
                if (element.readOnly != binding.isReadOnly) {
                    element.readOnly = binding.isReadOnly
                }
            }

            is HTMLTextAreaElement -> {
                if (!state.isComposing && element.value != binding.value) {
                    element.value = binding.value
                }
                val nextPlaceholder = binding.placeholder.orEmpty()
                if (element.placeholder != nextPlaceholder) {
                    element.placeholder = nextPlaceholder
                }
                if (binding.placeholder.isNullOrEmpty()) {
                    element.removeAttribute("placeholder")
                }
                if (element.readOnly != binding.isReadOnly) {
                    element.readOnly = binding.isReadOnly
                }
            }
        }

        val nextAutocomplete = binding.autocomplete
            ?.takeIf { it.isNotEmpty() }
            ?.let { HtmlAttributePolicy.sanitizeValue("autocomplete", it) }
        if (nextAutocomplete != null) {
            if (state.element.getAttribute("autocomplete") != nextAutocomplete) {
                state.element.setAttribute("autocomplete", nextAutocomplete)
            }
        } else {
            state.element.removeAttribute("autocomplete")
        }
    }

    private fun isSupportedInputElement(element: Element?): Boolean =
        element is HTMLInputElement || element is HTMLTextAreaElement

    private fun readValue(element: Element): String = when (element) {
        is HTMLInputElement -> element.value
        is HTMLTextAreaElement -> element.value
        else -> ""
    }

    private class BoundInputState(
        val element: Element,
        var binding: SemanticInputBinding,
        val onInput: (Event) -> Unit,
        val onCompositionStart: (Event) -> Unit,
        val onCompositionEnd: (Event) -> Unit,
        var isComposing: Boolean = false,
    ) {
        fun attach() {
            element.addEventListener("input", onInput)
            element.addEventListener("compositionstart", onCompositionStart)
            element.addEventListener("compositionend", onCompositionEnd)
        }

        fun detach() {
            element.removeEventListener("input", onInput)
            element.removeEventListener("compositionstart", onCompositionStart)
            element.removeEventListener("compositionend", onCompositionEnd)
        }
    }
}
