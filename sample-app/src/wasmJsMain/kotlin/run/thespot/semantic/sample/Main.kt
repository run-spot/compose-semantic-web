@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.configureWebResources
import org.w3c.dom.HTMLElement
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.runtime.wasm.SemanticRuntimeOptions
import run.thespot.semantic.runtime.wasm.attachSemanticFoundationMirror

/**
 * Browser entry point for the Montage KMP Wasm sample application.
 *
 * Mounts `ComposeViewport` onto `#ComposeTarget` (`z-index: 0`) underneath `#semantic-root`
 * (`z-index: 1`) while attaching a zero-draw [attachSemanticFoundationMirror] sharing the exact
 * same [SampleAppState]. After two animation frames once Skia renders Montage KMP underneath,
 * `SemanticOverlayController` switches `#semantic-root` to transparent coordinate-aligned HTML5
 * overlays so DevTools inspection, native text selection, pointer hover, clicks, and Korean/CJK
 * IME all hit real semantic HTML elements on top of the canvas with zero FOUC and zero cloaking.
 */
@OptIn(ExperimentalComposeUiApi::class, ExperimentalResourceApi::class)
fun main() {
    // Resolve Compose Multiplatform resources (Montage KMP Pretendard fonts & vector icons)
    // relative to the site root so nested routes (`/dashboard/`, `/about/`, `/guides/`) never 404.
    configureWebResources {
        resourcePathMapping { path ->
            val trimmed = path.removePrefix("./").removePrefix("/")
            "${SampleSiteConfig.BASE_PATH}/$trimmed"
        }
    }

    val containerId = "ComposeTarget"
    val existing = document.getElementById(containerId)
    val container: HTMLElement = if (existing != null && existing.tagName.equals("CANVAS", ignoreCase = true)) {
        val div = document.createElement("div") as HTMLElement
        div.id = containerId
        existing.parentNode?.replaceChild(div, existing)
        div
    } else if (existing is HTMLElement) {
        existing
    } else {
        val div = document.createElement("div") as HTMLElement
        div.id = containerId
        document.body?.appendChild(div)
        div
    }

    // Keep `#ComposeTarget` at z-index: 0 underneath `#semantic-root` (z-index: 1) so real
    // semantic HTML5 elements remain inspectable, selectable, and interactive on top of the canvas.
    container.style.setProperty("position", "fixed")
    container.style.setProperty("left", "0")
    container.style.setProperty("top", "0")
    container.style.setProperty("width", "100vw")
    container.style.setProperty("height", "100vh")
    container.style.setProperty("z-index", "0")

    val appState = SampleAppState(
        initialPath = SampleSiteLinks.routePath(window.location.pathname),
        onRouteChanged = { route ->
            runCatching { window.history.pushState(null, "", SampleSiteLinks.href(route)) }
        },
    )

    window.addEventListener("popstate") {
        appState.navigate(
            route = SampleSiteLinks.routePath(window.location.pathname),
            notifyHost = false,
        )
    }

    ComposeViewport(
        viewportContainerId = containerId,
        configure = {
            // `#semantic-root` is the sole semantic HTML5 document; disable Compose's duplicate
            // internal Shadow DOM accessibility tree to prevent non-semantic div soup.
            isA11YEnabled = false
        },
    ) {
        SampleApp(state = appState, isMirror = false)
        DisposableEffect(appState) {
            val handle = attachSemanticFoundationMirror(
                document = document,
                options = SemanticRuntimeOptions(
                    extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                    syncOverlayCoordinates = true,
                    deferVisualTakeover = true,
                ),
                canvasContainerId = containerId,
            ) {
                SampleApp(state = appState, isMirror = true)
            }
            onDispose { handle.close() }
        }
    }
}
