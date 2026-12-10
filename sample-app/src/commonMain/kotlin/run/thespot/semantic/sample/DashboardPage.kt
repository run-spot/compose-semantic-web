package run.thespot.semantic.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.wanted.android.wanted.design.actions.button.WantedButton
import com.wanted.android.wanted.design.actions.chip.WantedChipContract.ChipSize
import com.wanted.android.wanted.design.actions.chip.WantedChipContract.ChipVariant
import com.wanted.android.wanted.design.actions.chip.WantedChipResource
import com.wanted.android.wanted.design.contents.contentbadge.ContentBadgeColor
import com.wanted.android.wanted.design.contents.contentbadge.ContentBadgeSize
import com.wanted.android.wanted.design.contents.contentbadge.ContentBadgeType
import com.wanted.android.wanted.design.contents.contentbadge.WantedContentBadge
import com.wanted.android.wanted.design.input.input.WantedInput
import com.wanted.android.wanted.design.input.input.WantedInputDefaults.WantedInputSize
import com.wanted.android.wanted.design.input.input.WantedInputDefaults.WantedInputVariant
import com.wanted.android.wanted.design.input.input.control.CheckBoxState
import com.wanted.android.wanted.design.input.textinput.textfield.WantedTextField
import com.wanted.android.wanted.design.input.textinput.textfield.WantedTextFieldDefaults
import com.wanted.android.wanted.design.navigations.tab.WantedTabRow
import com.wanted.android.wanted.design.theme.DesignSystemTheme
import com.wanted.android.wanted.design.util.ButtonSize
import com.wanted.android.wanted.design.util.ButtonType
import com.wanted.android.wanted.design.util.ButtonVariant
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.htmlFieldA11y
import run.thespot.semantic.core.htmlSemantic

/** DOM `id` of the create-deployment validation message referenced by `aria-describedby`. */
private const val FORM_ERROR_ID = "dash-form-error"

/**
 * Operations dashboard built with Wanted's Montage KMP design system.
 *
 * Page landmarks (`<section>`, `<h1>`) and the create-deployment form structure (`<form>`,
 * `role="dialog"`, the live-region validation message) carry `Modifier.htmlSemantic` because the
 * design system has no equivalent component for them. Every interactive control
 * (`WantedSearchField`, `WantedTabRow`, `WantedChipResource`, `WantedButton`, `WantedTextField`,
 * `WantedInput`) is still a stock Montage component inferred automatically by
 * `FoundationSemanticsMapper`; the only additions are state the component does not expose
 * (`selected` on chips, and `htmlFieldA11y` for the accessible name of its inner `<input>`).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardPage(state: SampleAppState) {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography
    val visibleItems = state.filteredDeployments()
    val healthyCount = visibleItems.count { it.status == DeploymentStatus.Healthy }
    val avgLatency = if (visibleItems.isEmpty()) 0 else visibleItems.sumOf { it.latencyMs } / visibleItems.size

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Header section
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .htmlSemantic(tag = HtmlTag.Section, key = "dashboard-hero"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WantedContentBadge(
                        text = "Montage KMP · Live Foundation Semantics",
                        type = ContentBadgeType.Solid,
                        size = ContentBadgeSize.Small,
                        color = ContentBadgeColor.Accent,
                    )
                    Text(
                        text = "Operations Dashboard",
                        style = typography.title2Bold,
                        color = colors.labelStrong,
                        modifier = Modifier.htmlSemantic(tag = HtmlTag.H1, key = "dashboard-h1"),
                    )
                }
                WantedButton(
                    text = if (state.showCreateForm) "Close Form" else "New Deployment",
                    type = ButtonType.PRIMARY,
                    variant = if (state.showCreateForm) ButtonVariant.OUTLINED else ButtonVariant.SOLID,
                    size = ButtonSize.MEDIUM,
                    modifier = Modifier.semantics { testTag = "dash-toggle-form" },
                    onClick = {
                        state.showCreateForm = !state.showCreateForm
                        state.formError = null
                    },
                )
            }
            Text(
                text = "Filter deployments, switch workspaces, and submit new services using unmodified Montage KMP components.",
                style = typography.body2Regular,
                color = colors.labelAlternative,
            )
        }

        // Toast confirmation banner
        state.toastMessage?.let { message ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.primaryNormal.copy(alpha = 0.08f))
                    .border(1.dp, colors.primaryNormal.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = message,
                    style = typography.label1Bold,
                    color = colors.primaryNormal,
                    modifier = Modifier.semantics { testTag = "dash-toast" },
                )
                WantedButton(
                    text = "Dismiss",
                    type = ButtonType.ASSISTIVE,
                    variant = ButtonVariant.TEXT,
                    size = ButtonSize.SMALL,
                    onClick = { state.toastMessage = null },
                )
            }
        }

        // Create deployment form: a named <form> landmark inside a role="dialog" card. The card is
        // inline (not a modal overlay), so it deliberately omits aria-modal: nothing outside it is
        // inert and no focus trap is installed.
        if (state.showCreateForm) {
            val serviceInvalid = state.formError != null && state.newServiceName.isBlank()
            val ownerInvalid = state.formError != null && state.newOwner.isBlank()
            val latencyInvalid = state.formError != null && !serviceInvalid && !ownerInvalid
            val errorId = if (state.formError != null) FORM_ERROR_ID else null

            MontageCard(
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.Div,
                    role = "dialog",
                    ariaLabel = "Register a new deployment",
                    key = "dash-create-dialog",
                ),
            ) {
                Text(
                    text = "Register New Deployment",
                    style = typography.heading2Bold,
                    color = colors.labelStrong,
                    modifier = Modifier.semantics { heading() },
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .htmlSemantic(
                            tag = HtmlTag.Form,
                            ariaLabel = "Register a new deployment",
                            key = "dash-create-form",
                        ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // Montage's WantedTextField paints its title but exposes no accessible name on
                    // the inner <input>; htmlFieldA11y supplies aria-label / aria-invalid /
                    // aria-describedby for the inferred field without touching the library.
                    WantedTextField(
                        text = state.newServiceName,
                        title = "Service Name",
                        placeholder = "e.g. checkout-api",
                        requiredBadge = true,
                        status = if (serviceInvalid) {
                            WantedTextFieldDefaults.Status.Negative
                        } else {
                            WantedTextFieldDefaults.Status.Normal
                        },
                        modifier = Modifier
                            .htmlFieldA11y(
                                label = "Service name (required)",
                                invalid = serviceInvalid,
                                describedBy = errorId,
                            )
                            .semantics { testTag = "dash-field-service" },
                        onValueChange = {
                            state.newServiceName = it
                            state.formError = null
                        },
                    )
                    WantedTextField(
                        text = state.newOwner,
                        title = "Owner",
                        placeholder = "e.g. Jihoon Kim",
                        requiredBadge = true,
                        status = if (ownerInvalid) {
                            WantedTextFieldDefaults.Status.Negative
                        } else {
                            WantedTextFieldDefaults.Status.Normal
                        },
                        modifier = Modifier
                            .htmlFieldA11y(
                                label = "Owner name (required)",
                                invalid = ownerInvalid,
                                describedBy = errorId,
                            )
                            .semantics { testTag = "dash-field-owner" },
                        onValueChange = {
                            state.newOwner = it
                            state.formError = null
                        },
                    )
                    WantedTextField(
                        text = state.newLatencyText,
                        title = "P95 Latency (ms)",
                        placeholder = "42",
                        status = if (latencyInvalid) {
                            WantedTextFieldDefaults.Status.Negative
                        } else {
                            WantedTextFieldDefaults.Status.Normal
                        },
                        modifier = Modifier
                            .htmlFieldA11y(
                                label = "P95 latency in milliseconds",
                                invalid = latencyInvalid,
                                describedBy = errorId,
                            )
                            .semantics { testTag = "dash-field-latency" },
                        onValueChange = {
                            state.newLatencyText = it
                            state.formError = null
                        },
                    )
                    // Validation message is a live region (`role="alert"`) that the invalid fields
                    // reference through aria-describedby="dash-form-error".
                    state.formError?.let { message ->
                        Text(
                            text = message,
                            style = typography.body2Regular,
                            color = colors.statusNegative,
                            modifier = Modifier
                                .fillMaxWidth()
                                .htmlSemantic(
                                    tag = HtmlTag.P,
                                    role = "alert",
                                    key = "dash-form-error",
                                    attributes = mapOf("id" to FORM_ERROR_ID, "aria-live" to "assertive"),
                                ),
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        WantedButton(
                            text = "Create Service",
                            type = ButtonType.PRIMARY,
                            variant = ButtonVariant.SOLID,
                            size = ButtonSize.MEDIUM,
                            modifier = Modifier.semantics { testTag = "dash-submit-btn" },
                            onClick = { state.submitDeployment() },
                        )
                        WantedButton(
                            text = "Cancel",
                            type = ButtonType.ASSISTIVE,
                            variant = ButtonVariant.OUTLINED,
                            size = ButtonSize.MEDIUM,
                            onClick = {
                                state.showCreateForm = false
                                state.formError = null
                            },
                        )
                    }
                }
            }
        }

        // KPI summary strip
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .htmlSemantic(tag = HtmlTag.Section, key = "dashboard-kpis"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KpiTile("Visible Services", "${visibleItems.size}", "of ${state.deployments.size} total")
            KpiTile("Healthy", "$healthyCount", "passing SLO")
            KpiTile("Avg P95 Latency", "${avgLatency}ms", "edge-to-origin")
        }

        // Montage Tabs + Search + Filter Chips
        MontageCard(
            modifier = Modifier.htmlSemantic(tag = HtmlTag.Section, key = "dashboard-workspace"),
        ) {
            val tabLabels = listOf("Deployments", "Regional Summary")
            WantedTabRow(
                itemSize = tabLabels.size,
                selectedTabIndex = state.dashboardTabIndex,
                modifier = Modifier.fillMaxWidth(),
                onClickItem = { state.dashboardTabIndex = it },
                content = { index -> tabLabels[index] },
            )

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    WantedTextField(
                        text = state.dashboardSearch,
                        placeholder = "Search service, owner, or region...",
                        rightButton = if (state.dashboardSearch.isNotEmpty()) "Clear" else null,
                        onClickRightButton = { state.dashboardSearch = "" },
                        modifier = Modifier
                            .fillMaxWidth()
                            // The placeholder-only field had no accessible name at all.
                            .htmlFieldA11y(label = "Search deployments")
                            .semantics { testTag = "dash-search" },
                        onValueChange = { state.dashboardSearch = it },
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WantedChipResource(
                    text = "All (${state.deployments.size})",
                    size = ChipSize.Medium,
                    variant = ChipVariant.Outlined,
                    isActive = state.dashboardStatusFilter == null,
                    modifier = Modifier.semantics {
                        testTag = "dash-filter-all"
                        selected = state.dashboardStatusFilter == null
                    },
                    onClick = { state.dashboardStatusFilter = null },
                )
                for (status in DeploymentStatus.entries) {
                    WantedChipResource(
                        text = status.label,
                        size = ChipSize.Medium,
                        variant = ChipVariant.Outlined,
                        isActive = state.dashboardStatusFilter == status,
                        modifier = Modifier.semantics {
                            testTag = "dash-filter-${status.name.lowercase()}"
                            selected = state.dashboardStatusFilter == status
                        },
                        onClick = { state.dashboardStatusFilter = status },
                    )
                }
            }

            WantedInput(
                label = "Auto-refresh telemetry feed",
                variant = WantedInputVariant.Switch,
                size = WantedInputSize.Small,
                checkBoxState = if (state.autoRefresh) CheckBoxState.Checked else CheckBoxState.Unchecked,
                modifier = Modifier.semantics {
                    testTag = "dash-autorefresh-switch"
                    role = Role.Switch
                    toggleableState = if (state.autoRefresh) ToggleableState.On else ToggleableState.Off
                },
                onCheckedChange = { state.autoRefresh = it },
            )

            HorizontalDivider(color = colors.lineNormalAlternative)

            if (state.dashboardTabIndex == 0) {
                if (visibleItems.isEmpty()) {
                    Text(
                        text = "No services match your current filter.",
                        style = typography.body2Regular,
                        color = colors.labelAlternative,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (item in visibleItems) {
                            DeploymentRow(item)
                        }
                    }
                }
            } else {
                val byRegion = visibleItems.groupBy { it.region }
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Regional Distribution",
                        style = typography.headline2Bold,
                        color = colors.labelStrong,
                        modifier = Modifier.semantics { heading() },
                    )
                    for ((region, items) in byRegion) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.backgroundNormalAlternative)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = region,
                                style = typography.body2Bold,
                                color = colors.labelStrong,
                            )
                            Text(
                                text = "${items.size} services · avg ${items.sumOf { it.latencyMs } / items.size}ms",
                                style = typography.label1Medium,
                                color = colors.labelAlternative,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KpiTile(label: String, value: String, caption: String) {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.backgroundNormalNormal)
            .border(1.dp, colors.lineNormalAlternative, RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = label,
            style = typography.caption1Medium,
            color = colors.labelAlternative,
            // KPI tiles give the flat overview an <h2> per metric (D7): the dashboard had one <h1>
            // and no second-level heading, so the metric strip read as anonymous paragraphs.
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = value,
            style = typography.title3Bold,
            color = colors.labelStrong,
        )
        Text(
            text = caption,
            style = typography.caption1Regular,
            color = colors.labelAssistive,
        )
    }
}

@Composable
private fun DeploymentRow(item: ServiceDeployment) {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(colors.backgroundNormalAlternative)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.service,
                style = typography.body2Bold,
                color = colors.labelStrong,
            )
            Text(
                text = "${item.owner} · ${item.region}",
                style = typography.caption1Regular,
                color = colors.labelAlternative,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${item.latencyMs}ms",
                style = typography.label1Medium,
                color = colors.labelNeutral,
            )
            WantedContentBadge(
                text = item.status.label,
                type = if (item.status == DeploymentStatus.Healthy) ContentBadgeType.Solid else ContentBadgeType.Outlined,
                size = ContentBadgeSize.Small,
                color = if (item.status == DeploymentStatus.Healthy) ContentBadgeColor.Accent else ContentBadgeColor.Neutral,
            )
        }
    }
}
