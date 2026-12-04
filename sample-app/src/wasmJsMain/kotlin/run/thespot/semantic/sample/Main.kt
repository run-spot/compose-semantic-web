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

    ComposeViewport(
        viewportContainerId = containerId,
        configure = {
            // `#semantic-root` is the sole semantic HTML5 document; disable Compose's duplicate
            // internal Shadow DOM accessibility tree to prevent non-semantic `<div>` soup and
            // double screen-reader announcements.
            isA11YEnabled = false
        },
    ) {
        SemanticWebHost(
            options = SemanticRuntimeOptions(
                syncOverlayCoordinates = true,
                deferVisualTakeover = true,
            ),
        ) {
            // `window.location.pathname` is `/compose-semantic-web/about/` on GitHub Pages, so strip
            // the site's base path before handing the path to the router.
            SampleApp(
                initialPath = SampleSiteLinks.routePath(window.location.pathname),
                onRouteChanged = { route ->
                    runCatching { window.history.pushState(null, "", SampleSiteLinks.href(route)) }
                },
            )
        }
    }
}
