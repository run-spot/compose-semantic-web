package run.thespot.semantic.sample

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.browser.window

/**
 * Browser entry point for the Wasm sample application.
 *
 * The static HTML document emitted by `:semantic-ssg` contains a `<canvas id="ComposeTarget">`
 * placeholder alongside `#semantic-root`. Because `ComposeViewport(viewportContainerId = ...)`
 * mounts its own canvas inside a container element rather than reusing a `<canvas>` node directly,
 * this entry point swaps the placeholder `<canvas id="ComposeTarget">` for a `<div id="ComposeTarget">`
 * before calling `ComposeViewport`.
 *
 * As documented in `docs/architecture.md` §6, Compose Multiplatform 1.12.1 does not expose a
 * `SemanticsOwner` from `ComposeViewport`, so this entry point does not attach
 * `:semantic-runtime-wasm` to the viewport. Full hydration of the generated static markup is
 * verified in `SampleHydrationBrowserTest` and `:semantic-runtime-wasm` via `ImageComposeScene`.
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

    ComposeViewport(viewportContainerId = containerId) {
        // `window.location.pathname` is `/compose-semantic-web/about/` on GitHub Pages, so strip the
        // site's base path before handing the path to the router.
        SampleApp(initialPath = SampleSiteLinks.routePath(window.location.pathname))
    }
}
