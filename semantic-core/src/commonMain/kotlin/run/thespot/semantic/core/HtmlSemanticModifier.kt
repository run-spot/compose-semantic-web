package run.thespot.semantic.core

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics

/**
 * Compose semantics property key carrying an [HtmlSemanticSpec] inside Compose's own semantics
 * tree.
 */
val HtmlSemanticPropertyKey: SemanticsPropertyKey<HtmlSemanticSpec> =
    SemanticsPropertyKey(name = "HtmlSemanticSpec")

/**
 * Sets the [HtmlSemanticSpec] on a [SemanticsPropertyReceiver].
 */
var SemanticsPropertyReceiver.htmlSemanticSpec: HtmlSemanticSpec by HtmlSemanticPropertyKey

/**
 * Attaches an [HtmlSemanticSpec] to this composable's node in Compose's semantics tree and, when
 * running inside a [SemanticRegistryProvider] (such as a live `ComposeViewport` host), pushes
 * attach/detach/spec/bounds updates directly into [LocalSemanticRegistry] without requiring
 * external `SemanticsOwner` polling.
 *
 * This modifier sets `mergeDescendants = false` so element boundaries stay visible to
 * [SemanticsTreeExtractor]. Compose stores a single semantics configuration per layout node, so a
 * later [htmlSemantic] call in the same modifier chain replaces the earlier value on that node.
 */
fun Modifier.htmlSemantic(
    tag: HtmlTag,
    text: String? = null,
    href: String? = null,
    src: String? = null,
    alt: String? = null,
    role: String? = null,
    ariaLabel: String? = null,
    attributes: Map<String, String> = emptyMap(),
    key: String? = null,
    style: SemanticStyleHint? = null,
    onClick: (() -> Unit)? = null,
    inputBinding: SemanticInputBinding? = null,
): Modifier {
    val spec = HtmlSemanticSpec(
        tag = tag,
        text = text,
        href = href,
        src = src,
        alt = alt,
        role = role,
        ariaLabel = ariaLabel,
        attributes = attributes,
        key = key,
        style = style,
    )
    return this
        .semantics(mergeDescendants = false) {
            htmlSemanticSpec = spec
        }
        .then(
            HtmlSemanticPushElement(
                spec = spec,
                onClick = onClick,
                inputBinding = inputBinding,
            ),
        )
}

/**
 * Convenience modifier for text input fields that binds Compose text state directly to a native
 * HTML `<input>` or `<textarea>` overlay element, enabling native IME (Korean/CJK), browser
 * autofill, password managers, and mobile keyboards.
 */
fun Modifier.htmlSemanticInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String? = null,
    inputType: String = "text",
    isMultiline: Boolean = false,
    isReadOnly: Boolean = false,
    autocomplete: String? = null,
    ariaLabel: String? = null,
    key: String? = null,
    style: SemanticStyleHint? = null,
    attributes: Map<String, String> = emptyMap(),
): Modifier {
    val binding = SemanticInputBinding(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        inputType = inputType,
        isMultiline = isMultiline,
        isReadOnly = isReadOnly,
        autocomplete = autocomplete,
    )
    val effectiveStyle = (style ?: SemanticStyleHint()).copy(
        overlayMode = SemanticOverlayMode.InteractiveInput,
    )
    val mergedAttributes = LinkedHashMap<String, String>(attributes).apply {
        if (!isMultiline && "type" !in this) put("type", inputType)
        if (!placeholder.isNullOrEmpty() && "placeholder" !in this) put("placeholder", placeholder)
        if (!isMultiline && value.isNotEmpty() && "value" !in this) put("value", value)
        if (isReadOnly) put("readonly", "readonly")
        if (!autocomplete.isNullOrEmpty() && "autocomplete" !in this) put("autocomplete", autocomplete)
    }
    return htmlSemantic(
        tag = if (isMultiline) HtmlTag.Textarea else HtmlTag.Input,
        ariaLabel = ariaLabel,
        attributes = mergedAttributes,
        key = key,
        style = effectiveStyle,
        inputBinding = binding,
    )
}

/**
 * Compiler-plugin entry point injected by `:semantic-compiler-plugin` at call sites of standard
 * Compose UI or `@AutoHtmlSemantic`-annotated composables.
 */
fun Modifier.htmlSemanticAuto(
    tag: HtmlTag,
    stableKey: String,
    text: String? = null,
    role: String? = null,
): Modifier = htmlSemantic(
    tag = tag,
    text = text,
    role = role?.takeIf { it.isNotEmpty() },
    key = stableKey,
)
