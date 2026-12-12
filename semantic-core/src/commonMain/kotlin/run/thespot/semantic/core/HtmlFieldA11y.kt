package run.thespot.semantic.core

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics

/**
 * Accessibility metadata for the nearest descendant editable field.
 *
 * Design-system text fields (Montage KMP `WantedTextField`, Material 3 `OutlinedTextField`, ...)
 * render their visible title outside the editable node and expose no accessible name, invalid
 * state, or error reference on it. [HtmlFieldA11y] lets an application declare that metadata on the
 * component's own `Modifier`; `SemanticsTreeExtractor` passes it down and applies it to the inferred
 * `<input>` / `<textarea>` inside that subtree (a text field has exactly one), which then serializes
 * as `aria-label`, `aria-invalid="true"`, and `aria-describedby`.
 *
 * The annotated wrapper itself emits no element: it is spliced transparently so the visual and
 * semantic tree is unchanged.
 *
 * @property label Accessible name for the field (`aria-label`), when the component has none.
 * @property invalid Whether the field currently fails validation (`aria-invalid="true"`).
 * @property describedBy DOM `id` of the element describing the error (`aria-describedby`).
 */
data class HtmlFieldA11y(
    val label: String? = null,
    val invalid: Boolean = false,
    val describedBy: String? = null,
)

/**
 * Compose semantics property key carrying [HtmlFieldA11y] down to an inferred editable field.
 */
val HtmlFieldA11yPropertyKey: SemanticsPropertyKey<HtmlFieldA11y> =
    SemanticsPropertyKey(name = "HtmlFieldA11y")

/**
 * Sets the [HtmlFieldA11y] value on a [SemanticsPropertyReceiver].
 */
var SemanticsPropertyReceiver.htmlFieldA11ySpec: HtmlFieldA11y by HtmlFieldA11yPropertyKey

/**
 * Declares accessibility metadata for the nearest descendant `editable` Compose node.
 *
 * Apply it to a third-party text field's `Modifier` together with `Modifier.semantics { ... }`:
 *
 * ```kotlin
 * WantedTextField(
 *     text = state.name,
 *     title = "Service Name",
 *     modifier = Modifier.htmlFieldA11y(
 *         label = "Service name",
 *         invalid = state.name.isBlank(),
 *         describedBy = "service-name-error",
 *     ),
 *     onValueChange = { state.name = it },
 * )
 * ```
 *
 * Blank [label] and [describedBy] values are dropped so the annotation can be composed from
 * conditional state without emitting empty attributes.
 */
fun Modifier.htmlFieldA11y(
    label: String? = null,
    invalid: Boolean = false,
    describedBy: String? = null,
): Modifier = this.semantics(mergeDescendants = false) {
    htmlFieldA11ySpec = HtmlFieldA11y(
        label = label?.takeIf { it.isNotBlank() },
        invalid = invalid,
        describedBy = describedBy?.takeIf { it.isNotBlank() },
    )
}
