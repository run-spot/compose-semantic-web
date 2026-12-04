@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import kotlinx.browser.document
import kotlinx.browser.window
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.configureWebResources
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.runtime.wasm.SemanticDomRenderOptions
import run.thespot.semantic.runtime.wasm.attachSemanticFoundationDomRenderer
import kotlin.js.JsAny
import kotlin.js.JsModule
import kotlin.js.Promise

@JsModule("./skiko.mjs")
private external object SkikoRuntimeModule {
    val awaitSkiko: Promise<JsAny?>
}

/**
 * Browser entry point for the DOM-First Montage KMP Wasm sample application.
 *
 * Mounts **zero `<canvas>`** and **zero Shadow Root** in the page DOM. Instead, once the headless
 * Skiko runtime initializes, [attachSemanticFoundationDomRenderer] executes unmodified Montage KMP
 * components headlessly in memory and renders live, DevTools-editable semantic HTML5 + CSS directly
 * into `#semantic-root` and `<style id="semantic-critical-css">`.
 */
@OptIn(ExperimentalResourceApi::class)
fun main() {
    // Resolve Compose Multiplatform resources (Montage KMP Pretendard fonts & icons) relative to
    // the site root so nested routes (`/dashboard/`, `/about/`, `/guides/`) never 404.
    configureWebResources {
        resourcePathMapping { path ->
            val trimmed = path.removePrefix("./").removePrefix("/")
            "${SampleSiteConfig.BASE_PATH}/$trimmed"
        }
    }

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

    SkikoRuntimeModule.awaitSkiko.then {
        if (document.getElementById("semantic-root") == null) {
            val rootDiv = document.createElement("div")
            rootDiv.id = "semantic-root"
            document.body?.appendChild(rootDiv)
        }

        attachSemanticFoundationDomRenderer(
            document = document,
            options = SemanticDomRenderOptions(
                rootElementId = "semantic-root",
                styleElementId = "semantic-critical-css",
                extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                fontFamily = SampleSite.FONT_FAMILY,
                fontFaces = SampleSite.FONT_FACES,
            ),
        ) {
            SampleApp(state = appState)
        }
        null
    }
}
