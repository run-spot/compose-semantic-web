package run.thespot.semantic.runtime.wasm

import androidx.compose.ui.semantics.SemanticsOwner
import kotlinx.browser.window
import org.w3c.dom.Document
import org.w3c.dom.Element
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticsTreeExtractor

/**
 * Active handle returned by [attachSemanticRuntime], exposing the underlying [runtime], an
 * explicit [syncNow] trigger, and [close] to cancel the frame loop and detach listeners.
 */
interface SemanticRuntimeHandle {
    /** The hydrated [SemanticWebRuntime] instance managing `#semantic-root`. */
    val runtime: SemanticWebRuntime

    /** Re-extracts from the host's [SemanticsOwner] immediately and patches any DOM changes. */
    fun syncNow(): SemanticPatchResult

    /** Cancels the `requestAnimationFrame` sync loop and detaches the activation bridge. */
    fun close()
}

/**
 * Attaches the semantic web runtime to [document]'s semantic root element, hydrates existing SSG
 * markup from [owner], installs the activation bridge, and starts a `requestAnimationFrame` sync
 * loop.
 *
 * Compose Multiplatform 1.12.1's `ComposeViewport` does not expose its internal `SemanticsOwner`,
 * and `SemanticsOwner.listeners` is internal on `wasmJs`. Because of this verified platform
 * boundary, the host must supply a [SemanticsOwner] it owns (for example from
 * `ImageComposeScene(...).semanticsOwners` or another scene exposing its owners).
 *
 * Enforces the zero-cloaking invariant: throws [IllegalStateException] if the root element is
 * missing or if the root or any ancestor is hidden with `display: none`, `visibility: hidden`, or
 * `aria-hidden="true"`.
 */
fun attachSemanticRuntime(
    owner: SemanticsOwner,
    document: Document = kotlinx.browser.document,
    options: SemanticRuntimeOptions = SemanticRuntimeOptions(),
): SemanticRuntimeHandle {
    val root = document.getElementById(options.rootElementId)
        ?: throw IllegalStateException(
            "Semantic root element '#${options.rootElementId}' was not found in the document.",
        )

    enforceZeroCloaking(root)

    val runtime = SemanticWebRuntime(
        root = root,
        document = document,
        enableActivationBridge = options.enableActivationBridge,
    )
    runtime.hydrate(SemanticsTreeExtractor.extractWithIndex(owner, options.extractionPolicy))

    return BrowserSemanticRuntimeHandle(
        owner = owner,
        runtime = runtime,
        extractionPolicy = options.extractionPolicy,
    )
}

internal fun enforceZeroCloaking(root: Element) {
    var current: Element? = root
    while (current != null) {
        if (current.getAttribute("aria-hidden").equals("true", ignoreCase = true)) {
            throw IllegalStateException(
                "Zero-cloaking violation: semantic root '#${root.id}' or an ancestor has aria-hidden=\"true\".",
            )
        }
        val style = runCatching { window.getComputedStyle(current) }.getOrNull()
        if (style != null) {
            if (style.display.equals("none", ignoreCase = true)) {
                throw IllegalStateException(
                    "Zero-cloaking violation: semantic root '#${root.id}' or an ancestor is hidden with display: none.",
                )
            }
            if (style.visibility.equals("hidden", ignoreCase = true)) {
                throw IllegalStateException(
                    "Zero-cloaking violation: semantic root '#${root.id}' or an ancestor is hidden with visibility: hidden.",
                )
            }
        }
        current = current.parentNode as? Element
    }
}

private class BrowserSemanticRuntimeHandle(
    private val owner: SemanticsOwner,
    override val runtime: SemanticWebRuntime,
    private val extractionPolicy: SemanticExtractionPolicy,
) : SemanticRuntimeHandle {
    private var closed = false
    private var pendingFrameId: Int? = null

    init {
        scheduleNextFrame()
    }

    override fun syncNow(): SemanticPatchResult {
        if (closed) {
            return SemanticPatchResult(
                operations = emptyList(),
                reusedIds = emptyList(),
                createdIds = emptyList(),
                replacedIds = emptyList(),
                removedIds = emptyList(),
            )
        }
        return runtime.update(SemanticsTreeExtractor.extractWithIndex(owner, extractionPolicy))
    }

    override fun close() {
        if (closed) return
        closed = true
        val frameId = pendingFrameId
        pendingFrameId = null
        if (frameId != null) {
            window.cancelAnimationFrame(frameId)
        }
        runtime.close()
    }

    private fun scheduleNextFrame() {
        if (closed) return
        pendingFrameId = window.requestAnimationFrame {
            pendingFrameId = null
            if (!closed) {
                syncNow()
                scheduleNextFrame()
            }
        }
    }
}
