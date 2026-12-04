package run.thespot.semantic.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.dom.CanvasIsland
import run.thespot.semantic.dom.DomButton
import run.thespot.semantic.dom.DomColumn
import run.thespot.semantic.dom.DomElement
import run.thespot.semantic.dom.DomForm
import run.thespot.semantic.dom.DomHeading
import run.thespot.semantic.dom.DomModifier
import run.thespot.semantic.dom.DomRawText
import run.thespot.semantic.dom.DomRow
import run.thespot.semantic.dom.DomSection
import run.thespot.semantic.dom.DomText
import run.thespot.semantic.dom.DomTextField

/** Deployment health status displayed in the DOM-first Operations Dashboard. */
enum class DeploymentStatus(val label: String, val badgeClass: String) {
    Healthy("Healthy", "badge-healthy"),
    Canary("Canary", "badge-canary"),
    Degraded("Degraded", "badge-degraded"),
    ;

    fun next(): DeploymentStatus = when (this) {
        Healthy -> Canary
        Canary -> Degraded
        Degraded -> Healthy
    }
}

/** Active workspace tab on `/dashboard`. */
enum class DashboardTab(val id: String, val label: String) {
    Overview("overview", "Overview"),
    Deployments("deployments", "Deployments"),
    Analytics("analytics", "Analytics"),
}

/** Sortable column key on the deployments table. */
enum class DeploymentSortKey(val key: String, val label: String) {
    Service("service", "Service"),
    Latency("latency", "Latency"),
    Requests("requests", "Req/s"),
    Updated("updated", "Updated"),
}

/** Metric plotted by the interactive `CanvasIsland` chart on `/dashboard`. */
enum class DashboardChartMetric(val key: String, val label: String, val unit: String) {
    Latency("latency", "P95 Latency", "ms"),
    Throughput("throughput", "Throughput", "req/s"),
}

/** Immutable deployment record rendered in the reactive dashboard table and chart. */
data class DeploymentItem(
    val id: String,
    val service: String,
    val owner: String,
    val region: String,
    val status: DeploymentStatus,
    val latencyMs: Int,
    val requestsPerSec: Int,
    val updatedMinutesAgo: Int,
)

/** Snapshot handed to the platform 2D `<canvas>` chart renderer on `/dashboard`. */
data class DashboardChartSnapshot(
    val items: List<DeploymentItem>,
    val metric: DashboardChartMetric,
    val selectedServiceId: String?,
)

internal val InitialDeployments: List<DeploymentItem> = listOf(
    DeploymentItem(
        id = "dep-gateway",
        service = "edge-gateway",
        owner = "Mina Park",
        region = "ap-northeast-2",
        status = DeploymentStatus.Healthy,
        latencyMs = 24,
        requestsPerSec = 1840,
        updatedMinutesAgo = 3,
    ),
    DeploymentItem(
        id = "dep-search",
        service = "search-indexer",
        owner = "Joon Kim",
        region = "ap-northeast-2",
        status = DeploymentStatus.Canary,
        latencyMs = 68,
        requestsPerSec = 920,
        updatedMinutesAgo = 9,
    ),
    DeploymentItem(
        id = "dep-billing",
        service = "billing-ledger",
        owner = "Alex Chen",
        region = "us-east-1",
        status = DeploymentStatus.Healthy,
        latencyMs = 41,
        requestsPerSec = 610,
        updatedMinutesAgo = 18,
    ),
    DeploymentItem(
        id = "dep-media",
        service = "media-transcoder",
        owner = "Sara Lin",
        region = "eu-west-1",
        status = DeploymentStatus.Degraded,
        latencyMs = 195,
        requestsPerSec = 310,
        updatedMinutesAgo = 2,
    ),
    DeploymentItem(
        id = "dep-auth",
        service = "identity-sso",
        owner = "Hyun Lee",
        region = "ap-northeast-2",
        status = DeploymentStatus.Healthy,
        latencyMs = 19,
        requestsPerSec = 2250,
        updatedMinutesAgo = 27,
    ),
    DeploymentItem(
        id = "dep-notify",
        service = "realtime-push",
        owner = "Chris Patel",
        region = "us-east-1",
        status = DeploymentStatus.Canary,
        latencyMs = 54,
        requestsPerSec = 1380,
        updatedMinutesAgo = 12,
    ),
)

private val AvailableRegions = listOf("ap-northeast-2", "us-east-1", "eu-west-1")

/**
 * Real-world complex UI showcase built purely with Compose Runtime + `:semantic-dom-renderer`:
 * - Derived KPI cards (`derivedStateOf`)
 * - Accessible multi-tab workspace (`Overview` / `Deployments` / `Analytics`)
 * - Real-time search (native Korean/English IME), status filter chips, and multi-column sorting
 * - Interactive `CanvasIsland` live chart synced to filtered/sorted deployments
 * - Accessible modal dialog with real-time multi-field form validation and toast feedback
 */
@Composable
fun DashboardPage(
    onNavigate: (String) -> Unit = {},
    onDashboardChartRender: ((canvas: Any, snapshot: DashboardChartSnapshot) -> Unit)? = null,
) {
    var deployments by remember { mutableStateOf(InitialDeployments) }
    var activeTab by remember { mutableStateOf(DashboardTab.Overview) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<DeploymentStatus?>(null) }
    var sortKey by remember { mutableStateOf(DeploymentSortKey.Latency) }
    var sortAscending by remember { mutableStateOf(false) }
    var chartMetric by remember { mutableStateOf(DashboardChartMetric.Latency) }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var showCreateModal by remember { mutableStateOf(false) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var nextIdCounter by remember { mutableStateOf(100) }
    var mountedChartCanvas by remember { mutableStateOf<Any?>(null) }

    val filteredAndSorted by remember {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            val filtered = deployments.filter { item ->
                val matchesStatus = statusFilter == null || item.status == statusFilter
                val matchesQuery = q.isEmpty() ||
                    item.service.lowercase().contains(q) ||
                    item.owner.lowercase().contains(q) ||
                    item.region.lowercase().contains(q) ||
                    item.status.label.lowercase().contains(q)
                matchesStatus && matchesQuery
            }
            val comparator = when (sortKey) {
                DeploymentSortKey.Service -> compareBy<DeploymentItem> { it.service.lowercase() }
                DeploymentSortKey.Latency -> compareBy<DeploymentItem> { it.latencyMs }
                DeploymentSortKey.Requests -> compareBy<DeploymentItem> { it.requestsPerSec }
                DeploymentSortKey.Updated -> compareBy<DeploymentItem> { it.updatedMinutesAgo }
            }
            if (sortAscending) filtered.sortedWith(comparator) else filtered.sortedWith(comparator.reversed())
        }
    }

    val healthyCount by remember { derivedStateOf { deployments.count { it.status == DeploymentStatus.Healthy } } }
    val canaryCount by remember { derivedStateOf { deployments.count { it.status == DeploymentStatus.Canary } } }
    val degradedCount by remember { derivedStateOf { deployments.count { it.status == DeploymentStatus.Degraded } } }
    val avgLatencyMs by remember {
        derivedStateOf {
            if (filteredAndSorted.isEmpty()) 0 else filteredAndSorted.sumOf { it.latencyMs } / filteredAndSorted.size
        }
    }
    val totalThroughput by remember {
        derivedStateOf { filteredAndSorted.sumOf { it.requestsPerSec } }
    }

    val chartSnapshot = DashboardChartSnapshot(
        items = filteredAndSorted,
        metric = chartMetric,
        selectedServiceId = selectedId,
    )
    val activeChartCanvas = mountedChartCanvas
    SideEffect {
        if (activeChartCanvas != null && onDashboardChartRender != null) {
            onDashboardChartRender(activeChartCanvas, chartSnapshot)
        }
    }

    SiteChrome(
        currentPath = "/dashboard",
        heading = "Release Operations Dashboard",
        onNavigate = onNavigate,
        wideLayout = true,
    ) {
        // Top action bar + tab navigation
        DomSection(
            ariaLabel = "Dashboard controls",
            modifier = DomModifier.cssClass("site-card", "dash-toolbar-card"),
        ) {
            DomRow(
                gapPx = 12,
                alignItems = "center",
                justifyContent = "space-between",
                wrap = true,
            ) {
                DomElement(
                    tag = HtmlTag.Div,
                    modifier = DomModifier.cssClass("tab-bar").role("tablist").ariaLabel("Dashboard sections"),
                ) {
                    for (tab in DashboardTab.entries) {
                        val isActive = activeTab == tab
                        val countSuffix = if (tab == DashboardTab.Deployments) " (${filteredAndSorted.size})" else ""
                        DomButton(
                            text = "${tab.label}$countSuffix",
                            onClick = { activeTab = tab },
                            modifier = DomModifier
                                .key("tab-${tab.id}")
                                .role("tab")
                                .attribute("aria-selected", isActive.toString())
                                .cssClass(if (isActive) "tab-btn" else "tab-btn")
                                .let { if (isActive) it.cssClass("tab-btn-active") else it },
                        )
                    }
                }
                DomButton(
                    text = "+ New Deployment",
                    onClick = { showCreateModal = true },
                    modifier = DomModifier.key("open-create-modal").cssClass("primary-btn"),
                )
            }
            DomText(
                text = "Pure DOM-first Compose Runtime showcase: live KPIs, tabs, IME-safe search, sorting, validated modal form, and a reactive 2D CanvasIsland chart — zero Skiko Wasm.",
                modifier = DomModifier.cssClass("body-text"),
            )
        }

        // Dismissible toast notification banner
        val currentToast = toastMessage
        if (currentToast != null) {
            DomElement(
                tag = HtmlTag.Div,
                modifier = DomModifier.key("dash-toast").cssClass("toast-banner").role("status"),
            ) {
                DomText(text = currentToast, modifier = DomModifier.cssClass("toast-text"))
                DomButton(
                    text = "Dismiss",
                    onClick = { toastMessage = null },
                    modifier = DomModifier.key("dismiss-toast").cssClass("ghost-btn"),
                )
            }
        }

        // KPI Summary Grid (always visible across tabs, derived reactively)
        DomSection(
            ariaLabel = "Key metrics",
            modifier = DomModifier.cssClass("kpi-grid"),
        ) {
            KpiCard(
                key = "kpi-total",
                label = "Services",
                value = "${deployments.size}",
                detail = "${filteredAndSorted.size} matching filter",
                accentClass = "kpi-accent-blue",
            )
            KpiCard(
                key = "kpi-healthy",
                label = "Healthy",
                value = "$healthyCount",
                detail = "$canaryCount canary · $degradedCount degraded",
                accentClass = "kpi-accent-green",
            )
            KpiCard(
                key = "kpi-latency",
                label = "Avg Latency",
                value = "${avgLatencyMs}ms",
                detail = "Across visible services",
                accentClass = "kpi-accent-amber",
            )
            KpiCard(
                key = "kpi-rps",
                label = "Throughput",
                value = "${totalThroughput} req/s",
                detail = "Live filtered sum",
                accentClass = "kpi-accent-purple",
            )
        }

        // Interactive CanvasIsland Analytics Chart (shown on Overview and Analytics tabs)
        if (activeTab == DashboardTab.Overview || activeTab == DashboardTab.Analytics) {
            DomSection(
                ariaLabel = "Interactive performance chart",
                modifier = DomModifier.cssClass("site-card"),
            ) {
                DomRow(
                    gapPx = 12,
                    alignItems = "center",
                    justifyContent = "space-between",
                    wrap = true,
                ) {
                    DomColumn(gapPx = 4) {
                        DomHeading(
                            2,
                            "Live Performance Chart (CanvasIsland)",
                            modifier = DomModifier.cssClass("section-title"),
                        )
                        DomText(
                            text = "Updates immediately when you search, filter, sort, cycle status, or create a deployment.",
                            modifier = DomModifier.cssClass("body-text"),
                        )
                    }
                    DomRow(gapPx = 8, alignItems = "center") {
                        for (metric in DashboardChartMetric.entries) {
                            val active = chartMetric == metric
                            DomButton(
                                text = "${metric.label} (${metric.unit})",
                                onClick = { chartMetric = metric },
                                modifier = DomModifier
                                    .key("metric-${metric.key}")
                                    .cssClass("chip-btn")
                                    .let { if (active) it.cssClass("chip-btn-active") else it },
                            )
                        }
                    }
                }
                CanvasIsland(
                    islandId = "dashboard-metrics-chart",
                    widthPx = 960,
                    heightPx = 220,
                    fallbackText = "Interactive ${chartMetric.label} chart for ${filteredAndSorted.size} services",
                    modifier = DomModifier
                        .key("dashboard-chart-canvas")
                        .cssClass("dash-chart-canvas")
                        .ariaLabel("Live ${chartMetric.label} chart across filtered services"),
                    onMount = { canvas ->
                        mountedChartCanvas = canvas
                        onDashboardChartRender?.invoke(canvas, chartSnapshot)
                    },
                )
            }
        }

        // Filterable & Sortable Deployments Table (shown on Overview and Deployments tabs)
        if (activeTab == DashboardTab.Overview || activeTab == DashboardTab.Deployments) {
            DomSection(
                ariaLabel = "Deployments table",
                modifier = DomModifier.cssClass("site-card"),
            ) {
                DomRow(
                    gapPx = 12,
                    alignItems = "center",
                    justifyContent = "space-between",
                    wrap = true,
                ) {
                    DomHeading(
                        2,
                        "Active Services (${filteredAndSorted.size})",
                        modifier = DomModifier.cssClass("section-title"),
                    )
                    DomRow(gapPx = 8, alignItems = "center", wrap = true) {
                        DomButton(
                            text = "All (${deployments.size})",
                            onClick = { statusFilter = null },
                            modifier = DomModifier
                                .key("filter-all")
                                .cssClass("chip-btn")
                                .let { if (statusFilter == null) it.cssClass("chip-btn-active") else it },
                        )
                        for (status in DeploymentStatus.entries) {
                            val active = statusFilter == status
                            val count = deployments.count { it.status == status }
                            DomButton(
                                text = "${status.label} ($count)",
                                onClick = { statusFilter = if (active) null else status },
                                modifier = DomModifier
                                    .key("filter-${status.name.lowercase()}")
                                    .cssClass("chip-btn")
                                    .let { if (active) it.cssClass("chip-btn-active") else it },
                            )
                        }
                    }
                }

                // Search input + sort controls
                DomRow(gapPx = 12, alignItems = "center", wrap = true) {
                    DomTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Filter by service, owner, region, or status (한글/English)...",
                        ariaLabel = "Filter deployments",
                        modifier = DomModifier.key("dash-search").cssClass("demo-input", "dash-search-input"),
                    )
                    DomRow(gapPx = 6, alignItems = "center", wrap = true) {
                        for (key in DeploymentSortKey.entries) {
                            val active = sortKey == key
                            val arrow = if (!active) "" else if (sortAscending) " ↑" else " ↓"
                            DomButton(
                                text = "${key.label}$arrow",
                                onClick = {
                                    if (sortKey == key) {
                                        sortAscending = !sortAscending
                                    } else {
                                        sortKey = key
                                        sortAscending = key == DeploymentSortKey.Service
                                    }
                                },
                                modifier = DomModifier
                                    .key("sort-${key.key}")
                                    .cssClass("sort-btn")
                                    .let { if (active) it.cssClass("sort-btn-active") else it },
                            )
                        }
                    }
                }

                if (filteredAndSorted.isEmpty()) {
                    DomElement(
                        tag = HtmlTag.Div,
                        modifier = DomModifier.key("empty-state").cssClass("empty-state"),
                    ) {
                        DomText(
                            text = "No services match \"$searchQuery\".",
                            modifier = DomModifier.cssClass("body-text"),
                        )
                        DomButton(
                            text = "Reset filters",
                            onClick = {
                                searchQuery = ""
                                statusFilter = null
                            },
                            modifier = DomModifier.key("reset-filters").cssClass("ghost-btn"),
                        )
                    }
                } else {
                    DomElement(tag = HtmlTag.Div, modifier = DomModifier.cssClass("table-scroll")) {
                        DomElement(tag = HtmlTag.Table, modifier = DomModifier.cssClass("data-table")) {
                            DomElement(tag = HtmlTag.Thead) {
                                DomElement(tag = HtmlTag.Tr) {
                                    TableHeaderCell("Service")
                                    TableHeaderCell("Status")
                                    TableHeaderCell("Region")
                                    TableHeaderCell("Latency")
                                    TableHeaderCell("Throughput")
                                    TableHeaderCell("Actions")
                                }
                            }
                            DomElement(tag = HtmlTag.Tbody) {
                                for (item in filteredAndSorted) {
                                    val isSelected = selectedId == item.id
                                    DomElement(
                                        tag = HtmlTag.Tr,
                                        modifier = DomModifier
                                            .key(item.id)
                                            .cssClass("table-row")
                                            .let { if (isSelected) it.cssClass("table-row-selected") else it }
                                            .clickable { selectedId = if (isSelected) null else item.id },
                                    ) {
                                        DomElement(tag = HtmlTag.Td, modifier = DomModifier.cssClass("cell-primary")) {
                                            DomColumn(gapPx = 2) {
                                                DomText(
                                                    text = item.service,
                                                    tag = HtmlTag.Span,
                                                    modifier = DomModifier.cssClass("service-name"),
                                                )
                                                DomText(
                                                    text = "${item.owner} · ${item.updatedMinutesAgo}m ago",
                                                    tag = HtmlTag.Span,
                                                    modifier = DomModifier.cssClass("service-meta"),
                                                )
                                            }
                                        }
                                        DomElement(tag = HtmlTag.Td) {
                                            DomText(
                                                text = item.status.label,
                                                tag = HtmlTag.Span,
                                                modifier = DomModifier.cssClass("status-badge", item.status.badgeClass),
                                            )
                                        }
                                        DomElement(tag = HtmlTag.Td, modifier = DomModifier.cssClass("cell-mono")) {
                                            DomRawText(item.region)
                                        }
                                        DomElement(tag = HtmlTag.Td, modifier = DomModifier.cssClass("cell-mono")) {
                                            DomRawText("${item.latencyMs} ms")
                                        }
                                        DomElement(tag = HtmlTag.Td, modifier = DomModifier.cssClass("cell-mono")) {
                                            DomRawText("${item.requestsPerSec} req/s")
                                        }
                                        DomElement(tag = HtmlTag.Td) {
                                            DomRow(gapPx = 6, alignItems = "center") {
                                                DomButton(
                                                    text = "Cycle",
                                                    onClick = {
                                                        val nextStatus = item.status.next()
                                                        deployments = deployments.map {
                                                            if (it.id == item.id) {
                                                                it.copy(status = nextStatus, updatedMinutesAgo = 0)
                                                            } else {
                                                                it
                                                            }
                                                        }
                                                        toastMessage = "${item.service} moved to ${nextStatus.label}."
                                                    },
                                                    modifier = DomModifier
                                                        .key("cycle-${item.id}")
                                                        .cssClass("row-action-btn"),
                                                )
                                                DomButton(
                                                    text = "Remove",
                                                    onClick = {
                                                        deployments = deployments.filterNot { it.id == item.id }
                                                        if (selectedId == item.id) selectedId = null
                                                        toastMessage = "Removed ${item.service} from dashboard."
                                                    },
                                                    modifier = DomModifier
                                                        .key("remove-${item.id}")
                                                        .cssClass("row-action-btn", "row-action-danger"),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Analytics regional breakdown card (shown on Analytics tab)
        if (activeTab == DashboardTab.Analytics) {
            DomSection(
                ariaLabel = "Regional summary",
                modifier = DomModifier.cssClass("site-card"),
            ) {
                DomHeading(2, "Regional Distribution", modifier = DomModifier.cssClass("section-title"))
                DomElement(tag = HtmlTag.Div, modifier = DomModifier.cssClass("region-grid")) {
                    for (region in AvailableRegions) {
                        val inRegion = deployments.filter { it.region == region }
                        val regionAvg = if (inRegion.isEmpty()) 0 else inRegion.sumOf { it.latencyMs } / inRegion.size
                        val regionRps = inRegion.sumOf { it.requestsPerSec }
                        DomElement(
                            tag = HtmlTag.Article,
                            modifier = DomModifier.key("region-$region").cssClass("region-card"),
                        ) {
                            DomText(text = region, modifier = DomModifier.cssClass("service-name"))
                            DomText(
                                text = "${inRegion.size} services · avg ${regionAvg}ms · $regionRps req/s",
                                modifier = DomModifier.cssClass("service-meta"),
                            )
                        }
                    }
                }
            }
        }

        // Modal dialog with real-time multi-field validation
        if (showCreateModal) {
            CreateDeploymentModal(
                existingServices = deployments.map { it.service.lowercase() }.toSet(),
                onDismiss = { showCreateModal = false },
                onCreate = { service, owner, region, latencyMs, status ->
                    val newId = "dep-custom-${nextIdCounter++}"
                    val created = DeploymentItem(
                        id = newId,
                        service = service,
                        owner = owner,
                        region = region,
                        status = status,
                        latencyMs = latencyMs,
                        requestsPerSec = 500 + (nextIdCounter * 37) % 1200,
                        updatedMinutesAgo = 0,
                    )
                    deployments = listOf(created) + deployments
                    selectedId = newId
                    showCreateModal = false
                    toastMessage = "Created deployment '$service' in $region (${status.label})."
                },
            )
        }
    }
}

@Composable
private fun KpiCard(
    key: String,
    label: String,
    value: String,
    detail: String,
    accentClass: String,
) {
    DomElement(
        tag = HtmlTag.Article,
        modifier = DomModifier.key(key).cssClass("kpi-card", accentClass),
    ) {
        DomText(text = label, modifier = DomModifier.cssClass("kpi-label"))
        DomText(text = value, modifier = DomModifier.cssClass("kpi-value"))
        DomText(text = detail, modifier = DomModifier.cssClass("kpi-detail"))
    }
}

@Composable
private fun TableHeaderCell(text: String) {
    DomElement(tag = HtmlTag.Th) {
        DomRawText(text)
    }
}

@Composable
private fun CreateDeploymentModal(
    existingServices: Set<String>,
    onDismiss: () -> Unit,
    onCreate: (service: String, owner: String, region: String, latencyMs: Int, status: DeploymentStatus) -> Unit,
) {
    var serviceName by remember { mutableStateOf("") }
    var ownerName by remember { mutableStateOf("") }
    var region by remember { mutableStateOf(AvailableRegions.first()) }
    var latencyInput by remember { mutableStateOf("42") }
    var status by remember { mutableStateOf(DeploymentStatus.Healthy) }
    var attemptedSubmit by remember { mutableStateOf(false) }

    val trimmedService = serviceName.trim()
    val serviceError = when {
        trimmedService.isEmpty() -> "Service name is required."
        trimmedService.length < 3 -> "Service name must be at least 3 characters."
        !trimmedService.all { it.isLetterOrDigit() || it == '-' || it == '_' } ->
            "Use letters, digits, hyphens, or underscores only."
        trimmedService.lowercase() in existingServices -> "A service with this name already exists."
        else -> null
    }

    val trimmedOwner = ownerName.trim()
    val ownerError = when {
        trimmedOwner.isEmpty() -> "Owner name is required."
        trimmedOwner.length < 2 -> "Owner name must be at least 2 characters."
        else -> null
    }

    val parsedLatency = latencyInput.trim().toIntOrNull()
    val latencyError = when {
        latencyInput.trim().isEmpty() -> "Latency is required."
        parsedLatency == null -> "Enter a whole number in milliseconds."
        parsedLatency !in 1..5000 -> "Latency must be between 1 and 5000 ms."
        else -> null
    }

    val isFormValid = serviceError == null && ownerError == null && latencyError == null

    val handleSubmit: () -> Unit = {
        attemptedSubmit = true
        if (isFormValid && parsedLatency != null) {
            onCreate(trimmedService, trimmedOwner, region, parsedLatency, status)
        }
    }

    DomElement(
        tag = HtmlTag.Div,
        modifier = DomModifier
            .key("modal-backdrop")
            .cssClass("modal-backdrop")
            .clickable(onDismiss),
    ) {
        DomElement(
            tag = HtmlTag.Div,
            modifier = DomModifier
                .key("modal-dialog")
                .cssClass("modal-card")
                .role("dialog")
                .attribute("aria-modal", "true")
                .ariaLabel("Create new deployment")
                .clickable { /* Absorb clicks inside the dialog card so the backdrop does not dismiss it. */ },
        ) {
            DomRow(gapPx = 12, alignItems = "center", justifyContent = "space-between") {
                DomHeading(2, "New Deployment", modifier = DomModifier.cssClass("section-title"))
                DomButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = DomModifier.key("modal-close-btn").cssClass("ghost-btn"),
                )
            }

            DomForm(
                onSubmit = handleSubmit,
                modifier = DomModifier.cssClass("modal-form"),
            ) {
                // Service Name
                DomColumn(gapPx = 4) {
                    DomElement(tag = HtmlTag.Label, modifier = DomModifier.cssClass("field-label")) {
                        DomRawText("Service name")
                    }
                    DomTextField(
                        value = serviceName,
                        onValueChange = { serviceName = it },
                        placeholder = "e.g. checkout-api",
                        ariaLabel = "Service name",
                        modifier = DomModifier
                            .key("field-service")
                            .cssClass("demo-input")
                            .let {
                                if ((attemptedSubmit || serviceName.isNotEmpty()) && serviceError != null) {
                                    it.cssClass("input-error")
                                } else {
                                    it
                                }
                            },
                    )
                    if ((attemptedSubmit || serviceName.isNotEmpty()) && serviceError != null) {
                        DomText(
                            text = serviceError,
                            modifier = DomModifier.key("error-service").cssClass("field-error"),
                        )
                    }
                }

                // Owner
                DomColumn(gapPx = 4) {
                    DomElement(tag = HtmlTag.Label, modifier = DomModifier.cssClass("field-label")) {
                        DomRawText("Owner (Korean/English IME supported)")
                    }
                    DomTextField(
                        value = ownerName,
                        onValueChange = { ownerName = it },
                        placeholder = "e.g. 김지훈 or Jane Doe",
                        ariaLabel = "Owner name",
                        modifier = DomModifier
                            .key("field-owner")
                            .cssClass("demo-input")
                            .let {
                                if ((attemptedSubmit || ownerName.isNotEmpty()) && ownerError != null) {
                                    it.cssClass("input-error")
                                } else {
                                    it
                                }
                            },
                    )
                    if ((attemptedSubmit || ownerName.isNotEmpty()) && ownerError != null) {
                        DomText(
                            text = ownerError,
                            modifier = DomModifier.key("error-owner").cssClass("field-error"),
                        )
                    }
                }

                // Latency
                DomColumn(gapPx = 4) {
                    DomElement(tag = HtmlTag.Label, modifier = DomModifier.cssClass("field-label")) {
                        DomRawText("Initial P95 latency (ms)")
                    }
                    DomTextField(
                        value = latencyInput,
                        onValueChange = { latencyInput = it },
                        placeholder = "1 - 5000",
                        ariaLabel = "Initial latency in milliseconds",
                        modifier = DomModifier
                            .key("field-latency")
                            .cssClass("demo-input")
                            .let {
                                if ((attemptedSubmit || latencyInput.isNotEmpty()) && latencyError != null) {
                                    it.cssClass("input-error")
                                } else {
                                    it
                                }
                            },
                    )
                    if ((attemptedSubmit || latencyInput.isNotEmpty()) && latencyError != null) {
                        DomText(
                            text = latencyError,
                            modifier = DomModifier.key("error-latency").cssClass("field-error"),
                        )
                    }
                }

                // Region selector pills
                DomColumn(gapPx = 6) {
                    DomElement(tag = HtmlTag.Label, modifier = DomModifier.cssClass("field-label")) {
                        DomRawText("Region")
                    }
                    DomRow(gapPx = 8, wrap = true) {
                        for (candidate in AvailableRegions) {
                            val active = region == candidate
                            DomButton(
                                text = candidate,
                                onClick = { region = candidate },
                                modifier = DomModifier
                                    .key("region-opt-$candidate")
                                    .cssClass("chip-btn")
                                    .let { if (active) it.cssClass("chip-btn-active") else it },
                            )
                        }
                    }
                }

                // Status selector pills
                DomColumn(gapPx = 6) {
                    DomElement(tag = HtmlTag.Label, modifier = DomModifier.cssClass("field-label")) {
                        DomRawText("Initial status")
                    }
                    DomRow(gapPx = 8, wrap = true) {
                        for (candidate in DeploymentStatus.entries) {
                            val active = status == candidate
                            DomButton(
                                text = candidate.label,
                                onClick = { status = candidate },
                                modifier = DomModifier
                                    .key("status-opt-${candidate.name.lowercase()}")
                                    .cssClass("chip-btn")
                                    .let { if (active) it.cssClass("chip-btn-active") else it },
                            )
                        }
                    }
                }

                // Footer buttons
                DomRow(gapPx = 10, justifyContent = "flex-end", alignItems = "center") {
                    DomButton(
                        text = "Cancel",
                        onClick = onDismiss,
                        modifier = DomModifier.key("modal-cancel-btn").cssClass("ghost-btn"),
                    )
                    DomButton(
                        text = "Create Deployment",
                        onClick = handleSubmit,
                        type = "button",
                        modifier = DomModifier
                            .key("modal-submit-btn")
                            .cssClass("primary-btn")
                            .let { if (!isFormValid && attemptedSubmit) it.cssClass("btn-muted") else it },
                    )
                }
            }
        }
    }
}
