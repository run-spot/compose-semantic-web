@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.CanvasRenderingContext2D
import org.w3c.dom.HTMLCanvasElement
import run.thespot.semantic.dom.web.asHtmlCanvasElementOrNull
import run.thespot.semantic.dom.web.hydrateDomApp

/**
 * Browser entry point for the DOM-first Wasm sample application.
 *
 * Hydrates `#dom-root` in place without loading Skiko or Compose UI Canvas, keeps browser history
 * (`pushState` / `popstate`) synchronized with Compose state, and drives the interactive 2D
 * `CanvasIsland` sparkline directly when Compose state changes.
 */
fun main() {
    val container = document.getElementById("dom-root") ?: document.createElement("div").also {
        it.id = "dom-root"
        document.body?.appendChild(it)
    }

    var currentPath by mutableStateOf(SampleSiteLinks.routePath(window.location.pathname))
    window.addEventListener("popstate") {
        currentPath = SampleSiteLinks.routePath(window.location.pathname)
    }

    hydrateDomApp(container = container, document = document) {
        SampleApp(
            initialPath = currentPath,
            externalPath = currentPath,
            onRouteChanged = { route ->
                currentPath = route
                runCatching { window.history.pushState(null, "", SampleSiteLinks.href(route)) }
            },
            onCanvasRender = { mounted, clicks ->
                mounted.asHtmlCanvasElementOrNull()?.let { canvas ->
                    drawSparklineIsland(canvas, clicks)
                }
            },
        )
    }
}

private fun drawSparklineIsland(canvas: HTMLCanvasElement, clicks: Int) {
    val ctx = canvas.getContext("2d") as? CanvasRenderingContext2D ?: return
    val w = canvas.width.toDouble()
    val h = canvas.height.toDouble()

    ctx.clearRect(0.0, 0.0, w, h)
    ctx.fillStyle = "#F8FAFC".toJsString()
    ctx.fillRect(0.0, 0.0, w, h)

    // Subtle baseline grid.
    ctx.strokeStyle = "#E2E8F0".toJsString()
    ctx.lineWidth = 1.0
    ctx.beginPath()
    ctx.moveTo(16.0, h - 24.0)
    ctx.lineTo(w - 16.0, h - 24.0)
    ctx.stroke()

    // Reactive bars whose heights respond smoothly to Compose `clicks` state.
    val barCount = 12
    val gap = 8.0
    val usableW = w - 32.0
    val barW = (usableW - gap * (barCount - 1)) / barCount
    val maxBarH = h - 54.0

    for (i in 0 until barCount) {
        val level = ((i + clicks * 2) % 9 + 2) / 10.0
        val barH = maxBarH * level
        val x = 16.0 + i * (barW + gap)
        val y = (h - 24.0) - barH
        val isHighlighted = i == (clicks % barCount)
        ctx.fillStyle = (if (isHighlighted) "#2563EB" else "#93C5FD").toJsString()
        ctx.fillRect(x, y, barW, barH)
    }

    // Label in the top-left of the island.
    ctx.fillStyle = "#475569".toJsString()
    ctx.font = "600 12px system-ui, -apple-system, sans-serif"
    ctx.fillText("CanvasIsland (2D) • Clicks: $clicks", 16.0, 20.0)
}
