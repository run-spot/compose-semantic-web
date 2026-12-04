package run.thespot.semantic.sample

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class DeploymentStatus(val label: String) {
    Healthy("Healthy"),
    Degraded("Degraded"),
    Maintenance("Maintenance"),
}

data class ServiceDeployment(
    val id: String,
    val service: String,
    val owner: String,
    val region: String,
    val latencyMs: Int,
    val status: DeploymentStatus,
)

/**
 * Hoisted Compose state container for the Montage KMP sample application.
 *
 * Keeping state in a single snapshot-backed holder allows `ComposeViewport` (live Skia canvas) and
 * `attachSemanticFoundationMirror` (zero-draw live Foundation semantics tree) to stay continuously
 * synchronized in both directions.
 */
class SampleAppState(
    initialPath: String = "/",
    private val onRouteChanged: (String) -> Unit = {},
) {
    var currentRoute: String by mutableStateOf(normalizeRoute(initialPath))
        private set

    // Shared vertical scroll position (in CSS pixels) synchronized between ComposeViewport and the
    // headless semantic overlay mirror so overlaid HTML elements track scrolling smoothly.
    var scrollOffsetPx: Int by mutableIntStateOf(0)

    // Home showcase state
    var darkTheme: Boolean by mutableStateOf(false)
    var clickCount: Int by mutableIntStateOf(0)
    var greetingName: String by mutableStateOf("")
    var notificationsEnabled: Boolean by mutableStateOf(true)
    var selectedCategory: String by mutableStateOf("All")
    var homeTabIndex: Int by mutableIntStateOf(0)

    // Dashboard state
    var dashboardSearch: String by mutableStateOf("")
    var dashboardStatusFilter: DeploymentStatus? by mutableStateOf(null)
    var dashboardTabIndex: Int by mutableIntStateOf(0)
    var autoRefresh: Boolean by mutableStateOf(true)
    var showCreateForm: Boolean by mutableStateOf(false)
    var newServiceName: String by mutableStateOf("")
    var newOwner: String by mutableStateOf("")
    var newLatencyText: String by mutableStateOf("42")
    var formError: String? by mutableStateOf(null)
    var toastMessage: String? by mutableStateOf(null)

    val deployments = mutableStateListOf(
        ServiceDeployment("dep-1", "edge-gateway", "Mina Park", "ap-northeast-2", 24, DeploymentStatus.Healthy),
        ServiceDeployment("dep-2", "search-indexer", "Joonho Kim", "us-east-1", 61, DeploymentStatus.Healthy),
        ServiceDeployment("dep-3", "billing-ledger", "Sora Lee", "eu-central-1", 118, DeploymentStatus.Degraded),
        ServiceDeployment("dep-4", "auth-token-hub", "David Chen", "ap-northeast-2", 19, DeploymentStatus.Healthy),
        ServiceDeployment("dep-5", "media-transcoder", "Hana Choi", "us-west-2", 89, DeploymentStatus.Maintenance),
        ServiceDeployment("dep-6", "realtime-metrics", "Alex Rivera", "eu-west-1", 37, DeploymentStatus.Healthy),
    )

    fun navigate(route: String, notifyHost: Boolean = true) {
        val normalized = normalizeRoute(route)
        if (currentRoute != normalized) {
            currentRoute = normalized
            if (notifyHost) {
                onRouteChanged(normalized)
            }
        }
    }

    fun filteredDeployments(): List<ServiceDeployment> {
        val q = dashboardSearch.trim().lowercase()
        val filter = dashboardStatusFilter
        return deployments.filter { item ->
            val matchesStatus = filter == null || item.status == filter
            val matchesQuery = q.isEmpty() ||
                item.service.lowercase().contains(q) ||
                item.owner.lowercase().contains(q) ||
                item.region.lowercase().contains(q)
            matchesStatus && matchesQuery
        }
    }

    fun submitDeployment() {
        val service = newServiceName.trim()
        val owner = newOwner.trim()
        val latency = newLatencyText.trim().toIntOrNull()
        when {
            service.isEmpty() -> {
                formError = "Service name is required."
                return
            }

            owner.isEmpty() -> {
                formError = "Owner name is required."
                return
            }

            latency == null || latency <= 0 -> {
                formError = "Latency must be a positive integer (ms)."
                return
            }
        }

        deployments.add(
            0,
            ServiceDeployment(
                id = "dep-${deployments.size + 1}",
                service = service,
                owner = owner,
                region = "ap-northeast-2",
                latencyMs = latency,
                status = DeploymentStatus.Healthy,
            ),
        )
        newServiceName = ""
        newOwner = ""
        newLatencyText = "42"
        formError = null
        showCreateForm = false
        toastMessage = "Deployed $service ($owner)"
    }

    private companion object {
        val KNOWN_ROUTES = setOf("/", "/dashboard", "/about", "/guides")

        fun normalizeRoute(raw: String): String {
            val trimmed = raw.trimEnd('/')
            val path = if (trimmed.isEmpty()) "/" else trimmed
            return if (path in KNOWN_ROUTES) path else "/"
        }
    }
}
