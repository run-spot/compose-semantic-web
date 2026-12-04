package run.thespot.semantic.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.dom.CanvasIsland
import run.thespot.semantic.dom.DomForm
import run.thespot.semantic.dom.DomRawText
import run.thespot.semantic.dom.ui.Alignment
import run.thespot.semantic.dom.ui.Arrangement
import run.thespot.semantic.dom.ui.Button
import run.thespot.semantic.dom.ui.CircleShape
import run.thespot.semantic.dom.ui.Column
import run.thespot.semantic.dom.ui.DataTable
import run.thespot.semantic.dom.ui.Grid
import run.thespot.semantic.dom.ui.Heading
import run.thespot.semantic.dom.ui.ModalDialog
import run.thespot.semantic.dom.ui.Modifier
import run.thespot.semantic.dom.ui.RoundedCornerShape
import run.thespot.semantic.dom.ui.Row
import run.thespot.semantic.dom.ui.Surface
import run.thespot.semantic.dom.ui.TableBody
import run.thespot.semantic.dom.ui.TableCell
import run.thespot.semantic.dom.ui.TableHead
import run.thespot.semantic.dom.ui.TableHeaderCell
import run.thespot.semantic.dom.ui.TableRow
import run.thespot.semantic.dom.ui.Text
import run.thespot.semantic.dom.ui.TextField
import run.thespot.semantic.dom.ui.alpha
import run.thespot.semantic.dom.ui.background
import run.thespot.semantic.dom.ui.border
import run.thespot.semantic.dom.ui.height
import run.thespot.semantic.dom.ui.padding
import run.thespot.semantic.dom.ui.semantics
import run.thespot.semantic.dom.ui.shadow
import run.thespot.semantic.dom.ui.weight
import run.thespot.semantic.dom.ui.widthIn

/** Deployment health status displayed in the DOM-first Operations Dashboard. */
enum class DeploymentStatus(
    val label: String,
    val badgeBg: Color,
    val badgeText: Color,
) {
    Healthy("Healthy", AppColors.GreenBg, AppColors.GreenText),
    Canary("Canary", AppColors.AmberBg, AppColors.AmberText),
    Degraded("Degraded", AppColors.RedBg, AppColors.RedText),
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
 * Real-world complex UI showcase authored 100% with standard Compose syntax (`Column`, `Row`,
 * `Grid`, `Surface`, `Text`, `Button`, `TextField`, `DataTable`, `ModalDialog`, `Modifier`) and
 * **zero hand-written CSS strings**:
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
    ) {
        // Top action bar + tab navigation
        Surface(
            tag = HtmlTag.Section,
            modifier = Modifier.semantics(contentDescription = "Dashboard controls"),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Arrangement.SpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
                wrap = true,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    wrap = true,
                    modifier = Modifier
                        .semantics(role = "tablist", contentDescription = "Dashboard sections")
                        .background(AppColors.SurfaceMuted, RoundedCornerShape(12.dp))
                        .padding(4.dp),
                ) {
                    for (tab in DashboardTab.entries) {
                        val isActive = activeTab == tab
                        val countSuffix = if (tab == DashboardTab.Deployments) " (${filteredAndSorted.size})" else ""
                        Button(
                            text = "${tab.label}$countSuffix",
                            onClick = { activeTab = tab },
                            containerColor = if (isActive) Color.White else Color.Transparent,
                            contentColor = if (isActive) AppColors.TextPrimary else AppColors.TextSecondary,
                            hoverContentColor = AppColors.TextPrimary,
                            shape = RoundedCornerShape(9.dp),
                            contentPaddingHorizontal = 14.dp,
                            contentPaddingVertical = 8.dp,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .semantics(key = "tab-${tab.id}", role = "tab")
                                .attribute("aria-selected", isActive.toString())
                                .let { if (isActive) it.shadow(2.dp) else it },
                        )
                    }
                }
                Button(
                    text = "+ New Deployment",
                    onClick = { showCreateModal = true },
                    hoverContainerColor = AppColors.PrimaryHover,
                    modifier = Modifier.semantics(key = "open-create-modal"),
                )
            }
            Text(
                text = "Pure Compose syntax + zero CSS strings: live KPIs, tabs, IME-safe search, sorting, validated modal form, and a reactive 2D CanvasIsland chart.",
                lineHeight = 22.sp,
            )
        }

        // Dismissible toast notification banner
        val currentToast = toastMessage
        if (currentToast != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Arrangement.SpaceBetween),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .semantics(key = "dash-toast", role = "status")
                    .background(AppColors.TextPrimary, RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = currentToast,
                    color = AppColors.PageBackground,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
                GhostButton(
                    text = "Dismiss",
                    onClick = { toastMessage = null },
                    modifier = Modifier.semantics(key = "dismiss-toast"),
                )
            }
        }

        // KPI Summary Grid (always visible across tabs, derived reactively)
        Grid(
            minColumnWidth = 190.dp,
            spacing = 14.dp,
            tag = HtmlTag.Section,
            modifier = Modifier.semantics(contentDescription = "Key metrics"),
        ) {
            KpiCard(
                key = "kpi-total",
                label = "Services",
                value = "${deployments.size}",
                detail = "${filteredAndSorted.size} matching filter",
                accentColor = AppColors.Primary,
            )
            KpiCard(
                key = "kpi-healthy",
                label = "Healthy",
                value = "$healthyCount",
                detail = "$canaryCount canary · $degradedCount degraded",
                accentColor = AppColors.Green,
            )
            KpiCard(
                key = "kpi-latency",
                label = "Avg Latency",
                value = "${avgLatencyMs}ms",
                detail = "Across visible services",
                accentColor = AppColors.Amber,
            )
            KpiCard(
                key = "kpi-rps",
                label = "Throughput",
                value = "$totalThroughput req/s",
                detail = "Live filtered sum",
                accentColor = AppColors.Purple,
            )
        }

        // Interactive CanvasIsland Analytics Chart (Overview & Analytics tabs)
        if (activeTab == DashboardTab.Overview || activeTab == DashboardTab.Analytics) {
            Surface(
                tag = HtmlTag.Section,
                modifier = Modifier.semantics(contentDescription = "Interactive performance chart"),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Arrangement.SpaceBetween),
                    verticalAlignment = Alignment.CenterVertically,
                    wrap = true,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Heading(level = 2, text = "Live Performance Chart (CanvasIsland)")
                        Text(
                            text = "Updates immediately when you search, filter, sort, cycle status, or create a deployment.",
                            lineHeight = 22.sp,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        for (metric in DashboardChartMetric.entries) {
                            FilterChip(
                                text = "${metric.label} (${metric.unit})",
                                selected = chartMetric == metric,
                                onClick = { chartMetric = metric },
                                key = "metric-${metric.key}",
                            )
                        }
                    }
                }
                CanvasIsland(
                    islandId = "dashboard-metrics-chart",
                    widthPx = 960,
                    heightPx = 220,
                    fallbackText = "Interactive ${chartMetric.label} chart for ${filteredAndSorted.size} services",
                    modifier = Modifier
                        .semantics(
                            key = "dashboard-chart-canvas",
                            contentDescription = "Live ${chartMetric.label} chart across filtered services",
                        )
                        .fillMaxWidth()
                        .height(220.dp)
                        .background(AppColors.PageBackground, RoundedCornerShape(12.dp))
                        .border(1.dp, AppColors.CardBorder, RoundedCornerShape(12.dp))
                        .style("display", "block"),
                    onMount = { canvas ->
                        mountedChartCanvas = canvas
                        onDashboardChartRender?.invoke(canvas, chartSnapshot)
                    },
                )
            }
        }

        // Filterable & Sortable Deployments Table (Overview & Deployments tabs)
        if (activeTab == DashboardTab.Overview || activeTab == DashboardTab.Deployments) {
            Surface(
                tag = HtmlTag.Section,
                modifier = Modifier.semantics(contentDescription = "Deployments table"),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Arrangement.SpaceBetween),
                    verticalAlignment = Alignment.CenterVertically,
                    wrap = true,
                ) {
                    Heading(level = 2, text = "Active Services (${filteredAndSorted.size})")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        wrap = true,
                    ) {
                        FilterChip(
                            text = "All (${deployments.size})",
                            selected = statusFilter == null,
                            onClick = { statusFilter = null },
                            key = "filter-all",
                        )
                        for (status in DeploymentStatus.entries) {
                            val active = statusFilter == status
                            val count = deployments.count { it.status == status }
                            FilterChip(
                                text = "${status.label} ($count)",
                                selected = active,
                                onClick = { statusFilter = if (active) null else status },
                                key = "filter-${status.name.lowercase()}",
                            )
                        }
                    }
                }

                // Search input + sort controls
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    wrap = true,
                ) {
                    TextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = "Filter by service, owner, region, or status (한글/English)...",
                        contentDescription = "Filter deployments",
                        modifier = Modifier
                            .semantics(key = "dash-search")
                            .weight(1f)
                            .widthIn(min = 240.dp),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        wrap = true,
                    ) {
                        for (key in DeploymentSortKey.entries) {
                            val active = sortKey == key
                            val arrow = if (!active) "" else if (sortAscending) " ↑" else " ↓"
                            Button(
                                text = "${key.label}$arrow",
                                onClick = {
                                    if (sortKey == key) {
                                        sortAscending = !sortAscending
                                    } else {
                                        sortKey = key
                                        sortAscending = key == DeploymentSortKey.Service
                                    }
                                },
                                containerColor = if (active) AppColors.PrimarySoft else Color.White,
                                contentColor = if (active) AppColors.PrimaryHover else AppColors.TextSecondary,
                                hoverContainerColor = AppColors.PrimarySoft,
                                borderWidth = 1.dp,
                                borderColor = if (active) Color(0xFF93C5FD) else AppColors.CardBorder,
                                shape = RoundedCornerShape(8.dp),
                                contentPaddingHorizontal = 11.dp,
                                contentPaddingVertical = 7.dp,
                                fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.semantics(key = "sort-${key.key}"),
                            )
                        }
                    }
                }

                if (filteredAndSorted.isEmpty()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .semantics(key = "empty-state")
                            .background(AppColors.PageBackground, RoundedCornerShape(12.dp))
                            .padding(horizontal = 16.dp, vertical = 32.dp),
                    ) {
                        Text(text = "No services match \"$searchQuery\".")
                        GhostButton(
                            text = "Reset filters",
                            onClick = {
                                searchQuery = ""
                                statusFilter = null
                            },
                            modifier = Modifier.semantics(key = "reset-filters"),
                        )
                    }
                } else {
                    DataTable {
                        TableHead {
                            TableRow {
                                TableHeaderCell("Service")
                                TableHeaderCell("Status")
                                TableHeaderCell("Region")
                                TableHeaderCell("Latency")
                                TableHeaderCell("Throughput")
                                TableHeaderCell("Actions")
                            }
                        }
                        TableBody {
                            for (item in filteredAndSorted) {
                                val isSelected = selectedId == item.id
                                TableRow(
                                    modifier = Modifier.semantics(key = item.id),
                                    selected = isSelected,
                                    onClick = { selectedId = if (isSelected) null else item.id },
                                ) {
                                    TableCell {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = item.service,
                                                color = AppColors.TextPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                tag = HtmlTag.Span,
                                                modifier = Modifier.semantics(key = "service-name"),
                                            )
                                            Text(
                                                text = "${item.owner} · ${item.updatedMinutesAgo}m ago",
                                                color = AppColors.TextMuted,
                                                fontSize = 12.sp,
                                                tag = HtmlTag.Span,
                                            )
                                        }
                                    }
                                    TableCell {
                                        Text(
                                            text = item.status.label,
                                            color = item.status.badgeText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            noWrap = true,
                                            tag = HtmlTag.Span,
                                            modifier = Modifier
                                                .background(item.status.badgeBg, CircleShape)
                                                .padding(horizontal = 10.dp, vertical = 3.dp),
                                        )
                                    }
                                    TableCell(monospace = true) { DomRawText(item.region) }
                                    TableCell(monospace = true) { DomRawText("${item.latencyMs} ms") }
                                    TableCell(monospace = true) { DomRawText("${item.requestsPerSec} req/s") }
                                    TableCell {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Button(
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
                                                containerColor = Color.White,
                                                contentColor = Color(0xFF334155),
                                                hoverContainerColor = AppColors.SurfaceMuted,
                                                borderWidth = 1.dp,
                                                borderColor = AppColors.CardBorder,
                                                shape = RoundedCornerShape(7.dp),
                                                contentPaddingHorizontal = 10.dp,
                                                contentPaddingVertical = 5.dp,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.semantics(key = "cycle-${item.id}"),
                                            )
                                            Button(
                                                text = "Remove",
                                                onClick = {
                                                    deployments = deployments.filterNot { it.id == item.id }
                                                    if (selectedId == item.id) selectedId = null
                                                    toastMessage = "Removed ${item.service} from dashboard."
                                                },
                                                containerColor = Color.White,
                                                contentColor = AppColors.Danger,
                                                hoverContainerColor = AppColors.DangerSoft,
                                                borderWidth = 1.dp,
                                                borderColor = AppColors.DangerBorder,
                                                shape = RoundedCornerShape(7.dp),
                                                contentPaddingHorizontal = 10.dp,
                                                contentPaddingVertical = 5.dp,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.semantics(key = "remove-${item.id}"),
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

        // Analytics regional breakdown card (Analytics tab)
        if (activeTab == DashboardTab.Analytics) {
            Surface(
                tag = HtmlTag.Section,
                modifier = Modifier.semantics(contentDescription = "Regional summary"),
            ) {
                Heading(level = 2, text = "Regional Distribution")
                Grid(minColumnWidth = 220.dp, spacing = 12.dp) {
                    for (region in AvailableRegions) {
                        val inRegion = deployments.filter { it.region == region }
                        val regionAvg = if (inRegion.isEmpty()) 0 else inRegion.sumOf { it.latencyMs } / inRegion.size
                        val regionRps = inRegion.sumOf { it.requestsPerSec }
                        Surface(
                            tag = HtmlTag.Article,
                            shape = RoundedCornerShape(12.dp),
                            color = AppColors.PageBackground,
                            contentPadding = 16.dp,
                            verticalSpacing = 4.dp,
                            modifier = Modifier.semantics(key = "region-$region"),
                        ) {
                            Text(
                                text = region,
                                color = AppColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${inRegion.size} services · avg ${regionAvg}ms · $regionRps req/s",
                                color = AppColors.TextMuted,
                                fontSize = 13.sp,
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
    accentColor: Color,
) {
    Surface(
        tag = HtmlTag.Article,
        shape = RoundedCornerShape(14.dp),
        borderTopWidth = 3.dp,
        borderTopColor = accentColor,
        contentPadding = 18.dp,
        verticalSpacing = 4.dp,
        modifier = Modifier.semantics(key = key),
    ) {
        Text(
            text = label,
            color = AppColors.TextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            uppercase = true,
            letterSpacingEm = 0.04f,
        )
        Text(
            text = value,
            color = AppColors.TextPrimary,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 32.sp,
        )
        Text(
            text = detail,
            color = AppColors.TextMuted,
            fontSize = 13.sp,
        )
    }
}

@Composable
private fun FilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    key: String,
) {
    Button(
        text = text,
        onClick = onClick,
        containerColor = if (selected) AppColors.Primary else AppColors.PageBackground,
        contentColor = if (selected) Color.White else AppColors.TextSecondary,
        hoverContainerColor = if (selected) AppColors.PrimaryHover else AppColors.PrimarySoft,
        hoverContentColor = if (selected) Color.White else AppColors.PrimaryHover,
        borderWidth = 1.dp,
        borderColor = if (selected) AppColors.Primary else AppColors.CardBorder,
        shape = CircleShape,
        contentPaddingHorizontal = 12.dp,
        contentPaddingVertical = 6.dp,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics(key = key),
    )
}

@Composable
private fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        text = text,
        onClick = onClick,
        containerColor = Color.White,
        contentColor = Color(0xFF334155),
        hoverContainerColor = AppColors.PageBackground,
        borderWidth = 1.dp,
        borderColor = Color(0xFFCBD5E1),
        shape = RoundedCornerShape(9.dp),
        contentPaddingHorizontal = 14.dp,
        contentPaddingVertical = 8.dp,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier,
    )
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

    ModalDialog(
        onDismissRequest = onDismiss,
        contentDescription = "Create new deployment",
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp, Arrangement.SpaceBetween),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Heading(level = 2, text = "New Deployment")
            GhostButton(
                text = "Close",
                onClick = onDismiss,
                modifier = Modifier.semantics(key = "modal-close-btn"),
            )
        }

        DomForm(
            onSubmit = handleSubmit,
            modifier = Modifier
                .style("display", "flex")
                .style("flex-direction", "column")
                .gapPx(14),
        ) {
            // Service Name
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Service name",
                    color = Color(0xFF334155),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    tag = HtmlTag.Label,
                )
                val showServiceError = (attemptedSubmit || serviceName.isNotEmpty()) && serviceError != null
                TextField(
                    value = serviceName,
                    onValueChange = { serviceName = it },
                    placeholder = "e.g. checkout-api",
                    contentDescription = "Service name",
                    isError = showServiceError,
                    modifier = Modifier.semantics(key = "field-service"),
                )
                if (showServiceError) {
                    Text(
                        text = serviceError,
                        color = AppColors.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.semantics(key = "error-service"),
                    )
                }
            }

            // Owner
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Owner (Korean/English IME supported)",
                    color = Color(0xFF334155),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    tag = HtmlTag.Label,
                )
                val showOwnerError = (attemptedSubmit || ownerName.isNotEmpty()) && ownerError != null
                TextField(
                    value = ownerName,
                    onValueChange = { ownerName = it },
                    placeholder = "e.g. 김지훈 or Jane Doe",
                    contentDescription = "Owner name",
                    isError = showOwnerError,
                    modifier = Modifier.semantics(key = "field-owner"),
                )
                if (showOwnerError) {
                    Text(
                        text = ownerError,
                        color = AppColors.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.semantics(key = "error-owner"),
                    )
                }
            }

            // Latency
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Initial P95 latency (ms)",
                    color = Color(0xFF334155),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    tag = HtmlTag.Label,
                )
                val showLatencyError = (attemptedSubmit || latencyInput.isNotEmpty()) && latencyError != null
                TextField(
                    value = latencyInput,
                    onValueChange = { latencyInput = it },
                    placeholder = "1 - 5000",
                    contentDescription = "Initial latency in milliseconds",
                    isError = showLatencyError,
                    modifier = Modifier.semantics(key = "field-latency"),
                )
                if (showLatencyError) {
                    Text(
                        text = latencyError,
                        color = AppColors.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.semantics(key = "error-latency"),
                    )
                }
            }

            // Region selector pills
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Region",
                    color = Color(0xFF334155),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    tag = HtmlTag.Label,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), wrap = true) {
                    for (candidate in AvailableRegions) {
                        FilterChip(
                            text = candidate,
                            selected = region == candidate,
                            onClick = { region = candidate },
                            key = "region-opt-$candidate",
                        )
                    }
                }
            }

            // Status selector pills
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Initial status",
                    color = Color(0xFF334155),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    tag = HtmlTag.Label,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), wrap = true) {
                    for (candidate in DeploymentStatus.entries) {
                        FilterChip(
                            text = candidate.label,
                            selected = status == candidate,
                            onClick = { status = candidate },
                            key = "status-opt-${candidate.name.lowercase()}",
                        )
                    }
                }
            }

            // Footer buttons
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.style("justify-content", "flex-end"),
            ) {
                GhostButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.semantics(key = "modal-cancel-btn"),
                )
                Button(
                    text = "Create Deployment",
                    onClick = handleSubmit,
                    hoverContainerColor = AppColors.PrimaryHover,
                    modifier = Modifier
                        .semantics(key = "modal-submit-btn")
                        .let { if (!isFormValid && attemptedSubmit) it.alpha(0.7f) else it },
                )
            }
        }
    }
}
