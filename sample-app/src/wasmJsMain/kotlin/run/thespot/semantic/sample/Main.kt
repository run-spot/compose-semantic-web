@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.browser.window
import run.thespot.semantic.runtime.wasm.SemanticRuntimeOptions
import run.thespot.semantic.runtime.wasm.SemanticWebHost

/**
 * Browser entry point for the Wasm sample application.
 *
 * The static HTML document emitted by `:semantic-ssg` contains a `<canvas id="ComposeTarget">`
 * placeholder alongside `#semantic-root`. Because `ComposeViewport(viewportContainerId = ...)`
 * mounts its own canvas inside a container element rather than reusing a `<canvas>` node directly,
 * this entry point swaps the placeholder `<canvas id="ComposeTarget">` for a `<div id="ComposeTarget">`
 * before calling `ComposeViewport`.
 *
 * Wrapping [SampleApp] in [SemanticWebHost] installs the push-based `SemanticRegistry` inside
 * `ComposeViewport`, hydrating `#semantic-root` in place with zero idle polling, syncing live
 * `translate3d` overlay bounds, and bridging clicks and IME-safe inputs directly to Compose.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val containerId = "ComposeTarget"
    val existing = document.getElementById(containerId)
    if (existing != null && existing.tagName.equals("CANVAS", ignoreCase = true)) {
        val container = document.createElement("div")
        container.id = containerId
        existing.parentNode?.replaceChild(container, existing)
    } else if (existing == null) {
        val container = document.createElement("div")
        container.id = containerId
        document.body?.appendChild(container)
    }

    val initialPathname = window.location.pathname
    val basePathPrefix = if (initialPathname == "/compose-semantic-web" ||
        initialPathname.startsWith("/compose-semantic-web/")
    ) {
        "/compose-semantic-web"
    } else {
        ""
    }

    ComposeViewport(viewportContainerId = containerId) {
        SemanticWebHost(
            options = SemanticRuntimeOptions(
                syncOverlayCoordinates = true,
            ),
        ) {
            SampleApp(
                initialPath = initialPathname,
                onRouteChanged = { route ->
                    val targetUrl = if (route == "/") {
                        if (basePathPrefix.isEmpty()) "/" else "$basePathPrefix/"
                    } else {
                        "$basePathPrefix$route/"
                    }
                    runCatching { window.history.pushState(null, "", targetUrl) }
                },
            )
        }
    }
}
