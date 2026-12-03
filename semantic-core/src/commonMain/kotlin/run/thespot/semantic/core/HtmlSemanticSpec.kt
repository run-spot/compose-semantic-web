package run.thespot.semantic.core

import androidx.compose.runtime.Immutable

/**
 * Immutable semantic metadata describing how a node serializes to HTML.
 *
 * Node identity (`data-cmp-id`) is intentionally excluded from this spec and is derived
 * deterministically from the composition tree structure by [SemanticId].
 *
 * @property tag HTML element tag to serialize.
 * @property text Optional text content of the element.
 * @property href Optional hyperlink destination (sanitized at render time via [SafeUrl]).
 * @property src Optional resource source for media elements such as [HtmlTag.Img] (sanitized at
 *   render time via [SafeUrl]).
 * @property alt Optional alternative text, primarily used for [HtmlTag.Img].
 * @property role Optional ARIA role attribute value.
 * @property ariaLabel Optional `aria-label` attribute value.
 * @property attributes Additional HTML attributes keyed by attribute name.
 */
@Immutable
data class HtmlSemanticSpec(
    val tag: HtmlTag,
    val text: String? = null,
    val href: String? = null,
    val src: String? = null,
    val alt: String? = null,
    val role: String? = null,
    val ariaLabel: String? = null,
    val attributes: Map<String, String> = emptyMap(),
    val key: String? = null,
    val style: SemanticStyleHint? = null,
)
