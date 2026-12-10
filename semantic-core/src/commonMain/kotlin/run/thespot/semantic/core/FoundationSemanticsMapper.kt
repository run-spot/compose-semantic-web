package run.thespot.semantic.core

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import kotlin.math.roundToInt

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
        val defaultOverlay = if (spec.tag.isSelectableTextTag()) SemanticOverlayMode.TransparentText else SemanticOverlayMode.Auto
        val baseTypography = extractTypographyHint(config)
        val inferredWithOverlay = if (defaultOverlay != SemanticOverlayMode.Auto) {
            (baseTypography ?: SemanticStyleHint()).copy(overlayMode = defaultOverlay)
        } else {
            baseTypography
        }
        val mergedStyle = mergeStyleHint(spec.style, inferredWithOverlay)
        return spec.copy(
            ariaLabel = effectiveAriaLabel,
            key = effectiveKey,
            attributes = mergedAttrs,
            style = mergedStyle,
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
            val headingStyle = (extractTypographyHint(config) ?: SemanticStyleHint())
                .copy(overlayMode = SemanticOverlayMode.TransparentText)
            return HtmlSemanticSpec(
                tag = HtmlTag.H2,
                text = text,
                ariaLabel = contentDesc,
                key = stableKey,
                style = headingStyle,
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
            val textStyle = (extractTypographyHint(config) ?: SemanticStyleHint())
                .copy(overlayMode = SemanticOverlayMode.TransparentText)
            return HtmlSemanticSpec(
                tag = HtmlTag.P,
                text = text,
                ariaLabel = contentDesc,
                key = stableKey,
                style = textStyle,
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
     * Applies [field] accessibility metadata to an inferred editable [spec].
     *
     * Only `<input>` / `<textarea>` specs are affected: the field label becomes `aria-label` when the
     * node carries none, `invalid = true` adds `aria-invalid="true"`, and [HtmlFieldA11y.describedBy]
     * adds `aria-describedby`. Explicitly authored values always win.
     */
    fun applyFieldAccessibility(spec: HtmlSemanticSpec, field: HtmlFieldA11y): HtmlSemanticSpec {
        if (spec.tag != HtmlTag.Input && spec.tag != HtmlTag.Textarea) return spec
        val label = spec.ariaLabel ?: field.label
        if (!field.invalid && field.describedBy == null) {
            return if (label == spec.ariaLabel) spec else spec.copy(ariaLabel = label)
        }
        val attributes = LinkedHashMap<String, String>(spec.attributes.size + 2)
        attributes.putAll(spec.attributes)
        if (field.invalid && "aria-invalid" !in attributes) {
            attributes["aria-invalid"] = "true"
        }
        if (field.describedBy != null && "aria-describedby" !in attributes) {
            attributes["aria-describedby"] = field.describedBy
        }
        return spec.copy(ariaLabel = label, attributes = attributes)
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

    /**
     * Extracts exact Compose typography (`fontSizePx`, `fontWeight`, `lineHeightPx`, `color`,
     * `textAlign`) directly from Compose Foundation's standard [SemanticsActions.GetTextLayoutResult].
     *
     * Works uniformly across Montage KMP, Material 3, Compose Foundation, and custom design systems
     * without requiring explicit `SemanticStyleHint` annotations.
     */
    fun extractTypographyHint(config: SemanticsConfiguration): SemanticStyleHint? {
        val getLayout = config.getOrElseNullable(SemanticsActions.GetTextLayoutResult) { null }?.action
            ?: return null
        val results = mutableListOf<TextLayoutResult>()
        val ok = runCatching { getLayout.invoke(results) }.getOrDefault(false)
        if (!ok || results.isEmpty()) return null

        val layout = results.first()
        val style = layout.layoutInput.style
        val fontSizePx = if (style.fontSize.isSp) style.fontSize.value.takeIf { it.isFinite() && it > 0f } else null
        val lineHeightPx = if (style.lineHeight.isSp) style.lineHeight.value.takeIf { it.isFinite() && it > 0f } else null
        val fontWeight = style.fontWeight?.weight?.takeIf { it in 1..1000 }
        val color = style.color.takeIf { it.isSpecified && it.alpha > 0f }?.let(::colorToCss)
        val textAlign = when (style.textAlign) {
            TextAlign.Left -> "left"
            TextAlign.Right -> "right"
            TextAlign.Center -> "center"
            TextAlign.Justify -> "justify"
            TextAlign.Start -> "start"
            TextAlign.End -> "end"
            else -> null
        }
        if (fontSizePx == null && lineHeightPx == null && fontWeight == null && color == null && textAlign == null) {
            return null
        }
        return SemanticStyleHint(
            fontSizePx = fontSizePx,
            fontWeight = fontWeight,
            lineHeightPx = lineHeightPx,
            color = color,
            textAlign = textAlign,
        )
    }

    /**
     * Merges [explicit] over [inferred] so explicit style hints always take precedence while
     * automatically filling in missing typography/surface values from Foundation inference.
     */
    fun mergeStyleHint(explicit: SemanticStyleHint?, inferred: SemanticStyleHint?): SemanticStyleHint? {
        if (inferred == null) return explicit
        if (explicit == null) return inferred
        return SemanticStyleHint(
            fontSizePx = explicit.fontSizePx ?: inferred.fontSizePx,
            fontWeight = explicit.fontWeight ?: inferred.fontWeight,
            lineHeightPx = explicit.lineHeightPx ?: inferred.lineHeightPx,
            color = explicit.color ?: inferred.color,
            backgroundColor = explicit.backgroundColor ?: inferred.backgroundColor,
            borderColor = explicit.borderColor ?: inferred.borderColor,
            bottomBorderColor = explicit.bottomBorderColor ?: inferred.bottomBorderColor,
            paddingPx = explicit.paddingPx ?: inferred.paddingPx,
            paddingHorizontalPx = explicit.paddingHorizontalPx ?: inferred.paddingHorizontalPx,
            paddingVerticalPx = explicit.paddingVerticalPx ?: inferred.paddingVerticalPx,
            borderRadiusPx = explicit.borderRadiusPx ?: inferred.borderRadiusPx,
            textAlign = explicit.textAlign ?: inferred.textAlign,
            display = explicit.display ?: inferred.display,
            flexDirection = explicit.flexDirection ?: inferred.flexDirection,
            gapPx = explicit.gapPx ?: inferred.gapPx,
            heightPx = explicit.heightPx ?: inferred.heightPx,
            fullWidth = explicit.fullWidth || inferred.fullWidth,
            overlayMode = if (explicit.overlayMode != SemanticOverlayMode.Auto) {
                explicit.overlayMode
            } else {
                inferred.overlayMode
            },
        )
    }

    private fun HtmlTag.isSelectableTextTag(): Boolean = when (this) {
        HtmlTag.H1,
        HtmlTag.H2,
        HtmlTag.H3,
        HtmlTag.H4,
        HtmlTag.H5,
        HtmlTag.H6,
        HtmlTag.P,
        -> true

        else -> false
    }

    private fun colorToCss(color: Color): String {
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        val a = color.alpha
        return if (a >= 0.995f) {
            "#" + hex2(r) + hex2(g) + hex2(b)
        } else {
            val alphaRounded = (a * 100f).roundToInt() / 100f
            "rgba($r, $g, $b, $alphaRounded)"
        }
    }

    private fun hex2(v: Int): String {
        val digits = "0123456789ABCDEF"
        return "${digits[(v ushr 4) and 0xF]}${digits[v and 0xF]}"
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
            style = extractTypographyHint(config),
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
            // `aria-selected` only exists on tab/option/row/gridcell-like roles; a plain <button>
            // toggle exposes its state through `aria-pressed`, and checkbox/switch/radio through
            // `aria-checked`. Anything else keeps the historical `aria-selected` mapping.
            val role = config.getOrElseNullable(SemanticsProperties.Role) { null }
            when {
                role == Role.RadioButton || role == Role.Checkbox || role == Role.Switch ->
                    attrs["aria-checked"] = selected.toString()

                tag == HtmlTag.Button && (role == null || role == Role.Button) ->
                    attrs["aria-pressed"] = selected.toString()

                else -> attrs["aria-selected"] = selected.toString()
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
