package run.thespot.semantic.core

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState

/**
 * Controls how [SemanticsTreeExtractor] maps a Compose UI semantics tree into HTML5 elements.
 */
enum class SemanticExtractionPolicy {
    /**
     * Emits HTML elements only for nodes explicitly tagged with `Modifier.htmlSemantic` (or
     * `htmlSemanticAuto` / `htmlSemanticInput`), preserving bare text nodes for untagged text.
     */
    ExplicitOnly,

    /**
     * Design-system-agnostic universal mode: explicit `Modifier.htmlSemantic` tags always win and
     * are enriched with standard ARIA state, while untagged Compose UI / Foundation semantics nodes
     * emitted by **any** design system (Material 3, Montage KMP, Foundation, or custom kits) are
     * automatically inferred into semantic HTML5 + ARIA elements (`<button>`, `<input>`, `<h2>`,
     * `<ul>`/`<li>`, `role="tab"`, `role="checkbox"`, `role="switch"`, `role="radio"`,
     * `role="progressbar"`, `<span role="img">`, `<p>`).
     */
    FoundationInferred,
}

/**
 * Pure, design-system-agnostic mapper that infers semantic HTML5 + ARIA [HtmlSemanticSpec] from
 * standard Compose Foundation / UI `SemanticsProperties` and `SemanticsActions`.
 *
 * Because Material 3, Montage KMP, Compose Foundation, and custom component libraries all emit
 * standard Compose semantics (`Role`, `Heading`, `EditableText`, `SetText`, `OnClick`,
 * `ToggleableState`, `Selected`, `Disabled`, `Error`, `LiveRegion`, `CollectionInfo`,
 * `ProgressBarRangeInfo`, `TestTag`, `ContentDescription`, `Text`), this mapper works uniformly
 * across any third-party design system without modifying its source code.
 */
object FoundationSemanticsMapper {
    /**
     * Returns `true` when [config] marks the node as hidden from accessibility or invisible to the
     * user, meaning it should be excluded from the inferred semantic HTML tree.
     */
    @Suppress("DEPRECATION")
    fun isHidden(config: SemanticsConfiguration): Boolean =
        config.contains(SemanticsProperties.HideFromAccessibility) ||
            config.contains(SemanticsProperties.InvisibleToUser)

    /**
     * Enriches an explicitly authored [spec] with standard Compose Foundation ARIA state (such as
     * `aria-selected`, `aria-checked`, `disabled`/`aria-disabled`, `aria-invalid`, `aria-live`,
     * `aria-label`, and `TestTag` fallback key) without overwriting explicitly supplied values.
     */
    fun enrichExplicit(spec: HtmlSemanticSpec, config: SemanticsConfiguration): HtmlSemanticSpec {
        val inferredAttrs = collectAriaAttributes(
            config = config,
            tag = spec.tag,
            includeInputValue = false,
            includeType = false,
        )
        val mergedAttrs = if (inferredAttrs.isEmpty()) {
            spec.attributes
        } else {
            LinkedHashMap<String, String>(inferredAttrs.size + spec.attributes.size).apply {
                putAll(inferredAttrs)
                putAll(spec.attributes)
            }
        }
        val effectiveAriaLabel = spec.ariaLabel ?: extractContentDescription(config)
        val effectiveKey = spec.key ?: extractTestTagKey(config)
        return spec.copy(
            ariaLabel = effectiveAriaLabel,
            key = effectiveKey,
            attributes = mergedAttrs,
        )
    }

    /**
     * Attempts to infer an [HtmlSemanticSpec] from a standard Compose [node] that carries no
     * explicit `Modifier.htmlSemantic` tag.
     *
     * @param node Source Compose [SemanticsNode].
     * @param insideInlineContainer `true` when an ancestor already emitted an inline/text-bearing
     *   semantic element (`<button>`, `<h1>`..`<h6>`, `<a>`), preventing invalid nesting like
     *   `<p>` inside `<button>`.
     */
    fun inferSpec(
        node: SemanticsNode,
        insideInlineContainer: Boolean,
    ): HtmlSemanticSpec? = inferSpec(node.config, insideInlineContainer)

    /**
     * Attempts to infer an [HtmlSemanticSpec] directly from a Compose [SemanticsConfiguration]
     * that carries no explicit `Modifier.htmlSemantic` tag.
     */
    fun inferSpec(
        config: SemanticsConfiguration,
        insideInlineContainer: Boolean,
    ): HtmlSemanticSpec? {
        if (isHidden(config)) return null

        val role = config.getOrElseNullable(SemanticsProperties.Role) { null }
        val isEditable = config.contains(SemanticsProperties.EditableText) ||
            config.contains(SemanticsActions.SetText)
        val isHeading = config.contains(SemanticsProperties.Heading)
        val hasOnClick = config.contains(SemanticsActions.OnClick)
        val hasProgress = config.contains(SemanticsProperties.ProgressBarRangeInfo)
        val collectionInfo = config.getOrElseNullable(SemanticsProperties.CollectionInfo) { null }
        val collectionItemInfo = config.getOrElseNullable(SemanticsProperties.CollectionItemInfo) { null }
        val contentDesc = extractContentDescription(config)
        val text = extractPlainText(config)
        val stableKey = extractTestTagKey(config)

        // 1. Editable text fields (Material 3 TextField, Montage WantedTextField, BasicTextField)
        if (isEditable) {
            val attrs = collectAriaAttributes(
                config = config,
                tag = HtmlTag.Input,
                includeInputValue = true,
                includeType = true,
            )
            return HtmlSemanticSpec(
                tag = HtmlTag.Input,
                ariaLabel = contentDesc,
                key = stableKey,
                attributes = attrs,
            )
        }

        // 2. Explicit Compose Foundation/UI Role (Button, Tab, Checkbox, Switch, RadioButton, DropdownList, Image)
        if (role != null) {
            return when (role) {
                Role.Button -> buildInteractiveSpec(
                    tag = HtmlTag.Button,
                    ariaRole = null,
                    config = config,
                    contentDesc = contentDesc,
                    stableKey = stableKey,
                    includeButtonType = true,
                )

                Role.Tab -> buildInteractiveSpec(
                    tag = HtmlTag.Button,
                    ariaRole = "tab",
                    config = config,
                    contentDesc = contentDesc,
                    stableKey = stableKey,
                    includeButtonType = true,
                )

                Role.Checkbox -> buildInteractiveSpec(
                    tag = HtmlTag.Button,
                    ariaRole = "checkbox",
                    config = config,
                    contentDesc = contentDesc,
                    stableKey = stableKey,
                    includeButtonType = true,
                )

                Role.Switch -> buildInteractiveSpec(
                    tag = HtmlTag.Button,
                    ariaRole = "switch",
                    config = config,
                    contentDesc = contentDesc,
                    stableKey = stableKey,
                    includeButtonType = true,
                )

                Role.RadioButton -> buildInteractiveSpec(
                    tag = HtmlTag.Button,
                    ariaRole = "radio",
                    config = config,
                    contentDesc = contentDesc,
                    stableKey = stableKey,
                    includeButtonType = true,
                )

                Role.DropdownList -> buildInteractiveSpec(
                    tag = HtmlTag.Button,
                    ariaRole = "combobox",
                    config = config,
                    contentDesc = contentDesc,
                    stableKey = stableKey,
                    includeButtonType = true,
                )

                Role.Image -> {
                    if (contentDesc == null) return null
                    HtmlSemanticSpec(
                        tag = HtmlTag.Span,
                        role = "img",
                        ariaLabel = contentDesc,
                        key = stableKey,
                        attributes = collectAriaAttributes(
                            config = config,
                            tag = HtmlTag.Span,
                            includeInputValue = false,
                            includeType = false,
                        ),
                    )
                }

                else -> null
            }
        }

        // 3. Semantic heading (`Modifier.semantics { heading() }`)
        if (isHeading) {
            return HtmlSemanticSpec(
                tag = HtmlTag.H2,
                text = text,
                ariaLabel = contentDesc,
                key = stableKey,
                attributes = collectAriaAttributes(
                    config = config,
                    tag = HtmlTag.H2,
                    includeInputValue = false,
                    includeType = false,
                ),
            )
        }

        // 4. Progress bar (`ProgressBarRangeInfo`)
        if (hasProgress) {
            val attrs = collectAriaAttributes(
                config = config,
                tag = HtmlTag.Div,
                includeInputValue = false,
                includeType = false,
            )
            return HtmlSemanticSpec(
                tag = HtmlTag.Div,
                role = "progressbar",
                ariaLabel = contentDesc,
                key = stableKey,
                attributes = attrs,
            )
        }

        // 5. List collection containers & items (`LazyColumn` / `CollectionInfo` / `CollectionItemInfo`)
        if (collectionInfo != null && (collectionInfo.rowCount > 1 || collectionInfo.columnCount > 1)) {
            return HtmlSemanticSpec(
                tag = HtmlTag.Ul,
                ariaLabel = contentDesc,
                key = stableKey,
                attributes = collectAriaAttributes(
                    config = config,
                    tag = HtmlTag.Ul,
                    includeInputValue = false,
                    includeType = false,
                ),
            )
        }

        if (collectionItemInfo != null && !insideInlineContainer) {
            return HtmlSemanticSpec(
                tag = HtmlTag.Li,
                text = text,
                ariaLabel = contentDesc,
                key = stableKey,
                attributes = collectAriaAttributes(
                    config = config,
                    tag = HtmlTag.Li,
                    includeInputValue = false,
                    includeType = false,
                ),
            )
        }

        // 6. Generic clickable container/control without an explicit Role (`Modifier.clickable { ... }`)
        if (hasOnClick && !insideInlineContainer) {
            return buildInteractiveSpec(
                tag = HtmlTag.Button,
                ariaRole = null,
                config = config,
                contentDesc = contentDesc,
                stableKey = stableKey,
                includeButtonType = true,
            )
        }

        // 7. Standalone visible text (promoted to `<p>` at block level; kept bare inside `<button>`/`<h2>`/`<a>`)
        if (text != null && !insideInlineContainer) {
            return HtmlSemanticSpec(
                tag = HtmlTag.P,
                text = text,
                ariaLabel = contentDesc,
                key = stableKey,
                attributes = collectAriaAttributes(
                    config = config,
                    tag = HtmlTag.P,
                    includeInputValue = false,
                    includeType = false,
                ),
            )
        }

        return null
    }

    /**
     * Returns `true` when [tag] should absorb untagged descendant text inline instead of promoting
     * descendant text nodes to nested `<p>` elements.
     */
    fun isInlineTextContainer(tag: HtmlTag): Boolean = when (tag) {
        HtmlTag.Button,
        HtmlTag.A,
        HtmlTag.H1,
        HtmlTag.H2,
        HtmlTag.H3,
        HtmlTag.H4,
        HtmlTag.H5,
        HtmlTag.H6,
        HtmlTag.P,
        HtmlTag.Span,
        HtmlTag.Label,
        HtmlTag.Li,
        -> true

        else -> false
    }

    private fun buildInteractiveSpec(
        tag: HtmlTag,
        ariaRole: String?,
        config: SemanticsConfiguration,
        contentDesc: String?,
        stableKey: String?,
        includeButtonType: Boolean,
    ): HtmlSemanticSpec {
        val attrs = collectAriaAttributes(
            config = config,
            tag = tag,
            includeInputValue = false,
            includeType = includeButtonType,
        )
        return HtmlSemanticSpec(
            tag = tag,
            text = extractPlainText(config),
            role = ariaRole,
            ariaLabel = contentDesc,
            key = stableKey,
            attributes = attrs,
        )
    }

    private fun collectAriaAttributes(
        config: SemanticsConfiguration,
        tag: HtmlTag,
        includeInputValue: Boolean,
        includeType: Boolean,
    ): Map<String, String> {
        val attrs = LinkedHashMap<String, String>()

        if (includeType) {
            when (tag) {
                HtmlTag.Input -> {
                    attrs["type"] = if (config.contains(SemanticsProperties.Password)) "password" else "text"
                }

                HtmlTag.Button -> {
                    attrs["type"] = "button"
                }

                else -> {}
            }
        }

        if (includeInputValue && tag == HtmlTag.Input) {
            val editableText = config.getOrElseNullable(SemanticsProperties.EditableText) { null }?.text
            if (editableText != null) {
                attrs["value"] = editableText
            }
            val isEditable = config.getOrElseNullable(SemanticsProperties.IsEditable) { null }
            if (isEditable == false) {
                attrs["readonly"] = "readonly"
            }
        }

        val toggleState = config.getOrElseNullable(SemanticsProperties.ToggleableState) { null }
        if (toggleState != null) {
            attrs["aria-checked"] = when (toggleState) {
                ToggleableState.On -> "true"
                ToggleableState.Off -> "false"
                ToggleableState.Indeterminate -> "mixed"
            }
        }

        val selected = config.getOrElseNullable(SemanticsProperties.Selected) { null }
        if (selected != null) {
            val role = config.getOrElseNullable(SemanticsProperties.Role) { null }
            if (role == Role.RadioButton) {
                attrs["aria-checked"] = selected.toString()
            } else {
                attrs["aria-selected"] = selected.toString()
            }
        }

        if (config.contains(SemanticsProperties.Disabled)) {
            if (tag == HtmlTag.Button || tag == HtmlTag.Input || tag == HtmlTag.Textarea || tag == HtmlTag.Select) {
                attrs["disabled"] = "disabled"
            }
            attrs["aria-disabled"] = "true"
        }

        val errorMsg = config.getOrElseNullable(SemanticsProperties.Error) { null }
        if (errorMsg != null) {
            attrs["aria-invalid"] = "true"
        }

        val liveRegion = config.getOrElseNullable(SemanticsProperties.LiveRegion) { null }
        if (liveRegion != null) {
            attrs["aria-live"] = when (liveRegion) {
                LiveRegionMode.Assertive -> "assertive"
                else -> "polite"
            }
        }

        val stateDesc = config.getOrElseNullable(SemanticsProperties.StateDescription) { null }
            ?.takeIf { it.isNotBlank() }
        if (stateDesc != null) {
            attrs["aria-description"] = stateDesc
        }

        val progress = config.getOrElseNullable(SemanticsProperties.ProgressBarRangeInfo) { null }
        if (progress != null) {
            attrs["aria-valuenow"] = formatNumber(progress.current)
            attrs["aria-valuemin"] = formatNumber(progress.range.start)
            attrs["aria-valuemax"] = formatNumber(progress.range.endInclusive)
        }

        return attrs
    }

    private fun extractPlainText(config: SemanticsConfiguration): String? =
        config.getOrElseNullable(SemanticsProperties.Text) { null }
            ?.joinToString(separator = " ") { it.text }
            ?.takeIf { it.isNotBlank() }

    private fun extractContentDescription(config: SemanticsConfiguration): String? =
        config.getOrElseNullable(SemanticsProperties.ContentDescription) { null }
            ?.joinToString(separator = " ")
            ?.takeIf { it.isNotBlank() }

    private fun extractTestTagKey(config: SemanticsConfiguration): String? =
        config.getOrElseNullable(SemanticsProperties.TestTag) { null }
            ?.takeIf { it.isNotBlank() }

    private fun formatNumber(value: Float): String {
        if (!value.isFinite()) return "0"
        val intVal = value.toInt()
        return if (value == intVal.toFloat()) intVal.toString() else value.toString()
    }
}
