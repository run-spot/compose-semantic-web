@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.configureWebResources
import org.w3c.dom.HTMLElement
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.runtime.wasm.SemanticFoundationHost
import run.thespot.semantic.runtime.wasm.SemanticRuntimeOptions

/**
 * Browser entry point for the Montage KMP Wasm sample application.
 *
 * Mounts `ComposeViewport` onto `#ComposeTarget` (z-index 1) for full-fidelity Skia rendering of
 * unmodified Montage KMP components while attaching a zero-draw [attachSemanticFoundationMirror]
 * sharing the exact same [SampleAppState]. `#semantic-root` renders styled 0ms SSG HTML first and
 * stays continuously synchronized with live Foundation semantics after takeover without cloaking.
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

    // Position the Compose viewport over `#semantic-root` so 0ms SSG stays visible until Compose
    // paints its first opaque Montage frame, then Compose seamlessly takes over visuals.
    container.style.setProperty("position", "fixed")
    container.style.setProperty("left", "0")
    container.style.setProperty("top", "0")
    container.style.setProperty("width", "100vw")
    container.style.setProperty("height", "100vh")
    container.style.setProperty("z-index", "1")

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
        SemanticFoundationHost(
            document = document,
            options = SemanticRuntimeOptions(
                extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                deferVisualTakeover = true,
            ),
        ) {
            SampleApp(state = appState)
        }
    }
}
