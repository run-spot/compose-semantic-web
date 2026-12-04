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
 * `CanvasIsland` visualizations directly when Compose state changes.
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
            onDashboardChartRender = { mounted, snapshot ->
                mounted.asHtmlCanvasElementOrNull()?.let { canvas ->
                    drawDashboardChart(canvas, snapshot)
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

    ctx.strokeStyle = "#E2E8F0".toJsString()
    ctx.lineWidth = 1.0
    ctx.beginPath()
    ctx.moveTo(16.0, h - 24.0)
    ctx.lineTo(w - 16.0, h - 24.0)
    ctx.stroke()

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

    ctx.fillStyle = "#475569".toJsString()
    ctx.font = "600 12px system-ui, -apple-system, sans-serif"
    ctx.fillText("CanvasIsland (2D) • Clicks: $clicks", 16.0, 20.0)
}

private fun drawDashboardChart(canvas: HTMLCanvasElement, snapshot: DashboardChartSnapshot) {
    val ctx = canvas.getContext("2d") as? CanvasRenderingContext2D ?: return
    val w = canvas.width.toDouble()
    val h = canvas.height.toDouble()

    ctx.clearRect(0.0, 0.0, w, h)
    ctx.fillStyle = "#F8FAFC".toJsString()
    ctx.fillRect(0.0, 0.0, w, h)

    val padLeft = 56.0
    val padRight = 24.0
    val padTop = 48.0
    val padBottom = 38.0
    val plotW = w - padLeft - padRight
    val plotH = h - padTop - padBottom

    // Header legend
    ctx.fillStyle = "#0F172A".toJsString()
    ctx.font = "600 13px system-ui, -apple-system, sans-serif"
    ctx.fillText(
        "${snapshot.metric.label} (${snapshot.metric.unit}) — ${snapshot.items.size} visible services",
        padLeft,
        22.0,
    )

    if (snapshot.items.isEmpty()) {
        ctx.fillStyle = "#64748B".toJsString()
        ctx.font = "500 14px system-ui, -apple-system, sans-serif"
        ctx.fillText("No matching services to plot. Clear filters to view live metrics.", padLeft, padTop + plotH / 2.0)
        return
    }

    val values = snapshot.items.map { item ->
        when (snapshot.metric) {
            DashboardChartMetric.Latency -> item.latencyMs
            DashboardChartMetric.Throughput -> item.requestsPerSec
        }
    }
    val maxVal = (values.maxOrNull() ?: 1).coerceAtLeast(1).toDouble()

    // Horizontal gridlines & Y axis labels
    val gridLines = 4
    ctx.font = "500 11px ui-monospace, SFMono-Regular, Menlo, monospace"
    for (g in 0..gridLines) {
        val ratio = g.toDouble() / gridLines
        val y = padTop + plotH * (1.0 - ratio)
        ctx.strokeStyle = "#E2E8F0".toJsString()
        ctx.lineWidth = 1.0
        ctx.beginPath()
        ctx.moveTo(padLeft, y)
        ctx.lineTo(w - padRight, y)
        ctx.stroke()

        val tickVal = (maxVal * ratio).toInt()
        ctx.fillStyle = "#64748B".toJsString()
        ctx.fillText("$tickVal", 10.0, y + 4.0)
    }

    val count = snapshot.items.size
    val slotW = plotW / count
    val barW = (slotW * 0.56).coerceIn(18.0, 76.0)
    val centers = ArrayList<Pair<Double, Double>>(count)

    for (i in snapshot.items.indices) {
        val item = snapshot.items[i]
        val value = values[i]
        val normalized = (value.toDouble() / maxVal).coerceIn(0.05, 1.0)
        val barH = plotH * normalized
        val cx = padLeft + slotW * (i + 0.5)
        val x = cx - barW / 2.0
        val y = padTop + plotH - barH
        centers.add(cx to y)

        val baseColor = when (item.status) {
            DeploymentStatus.Healthy -> "#10B981"
            DeploymentStatus.Canary -> "#F59E0B"
            DeploymentStatus.Degraded -> "#EF4444"
        }
        val isSelected = item.id == snapshot.selectedServiceId
        ctx.fillStyle = (if (isSelected) "#2563EB" else baseColor).toJsString()
        ctx.fillRect(x, y, barW, barH)

        if (isSelected) {
            ctx.strokeStyle = "#1E3A8A".toJsString()
            ctx.lineWidth = 2.0
            ctx.strokeRect(x - 1.0, y - 1.0, barW + 2.0, barH + 2.0)
        }

        // Value label above bar
        ctx.fillStyle = "#0F172A".toJsString()
        ctx.font = "600 11px ui-monospace, SFMono-Regular, Menlo, monospace"
        val valLabel = "$value"
        ctx.fillText(valLabel, cx - valLabel.length * 3.3, (y - 6.0).coerceAtLeast(padTop - 2.0))

        // Service name on X axis
        ctx.fillStyle = (if (isSelected) "#1D4ED8" else "#475569").toJsString()
        ctx.font = "500 11px system-ui, -apple-system, sans-serif"
        val shortName = if (item.service.length > 13) item.service.take(12) + "…" else item.service
        ctx.fillText(shortName, cx - shortName.length * 3.0, h - 14.0)
    }

    // Trend polyline connecting bar tops
    if (centers.size >= 2) {
        ctx.strokeStyle = "rgba(37, 99, 235, 0.55)".toJsString()
        ctx.lineWidth = 2.0
        ctx.beginPath()
        ctx.moveTo(centers[0].first, centers[0].second)
        for (i in 1 until centers.size) {
            ctx.lineTo(centers[i].first, centers[i].second)
        }
        ctx.stroke()

        for ((cx, cy) in centers) {
            ctx.fillStyle = "#2563EB".toJsString()
            ctx.beginPath()
            ctx.arc(cx, cy, 3.5, 0.0, 6.283185307179586)
            ctx.fill()
        }
    }
}
