package run.thespot.semantic.core

import androidx.compose.ui.Modifier

/**
 * A [Modifier.Element] carrying an [HtmlSemanticSpec].
 *
 * On UI targets (Android, iOS, JVM UI, Wasm canvas), this element is inert data with no visual or
 * layout behaviour. Headless SSG and semantic runtimes inspect it to collect HTML semantics.
 */
interface HtmlSemanticElement : Modifier.Element {
    /** The semantic specification attached to this modifier element. */
    val spec: HtmlSemanticSpec
}

private data class HtmlSemanticElementImpl(
    override val spec: HtmlSemanticSpec,
) : HtmlSemanticElement

/**
 * Attaches an [HtmlSemanticSpec] to this [Modifier] chain.
 *
 * This is a multiplatform-safe declaration contract: it produces no behavioural change on
 * non-semantic Compose UI targets.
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
): Modifier = this then HtmlSemanticElementImpl(
    HtmlSemanticSpec(
        tag = tag,
        text = text,
        href = href,
        src = src,
        alt = alt,
        role = role,
        ariaLabel = ariaLabel,
        attributes = attributes,
    ),
)

/**
 * Folds this [Modifier] chain in order and returns the last [HtmlSemanticSpec] found so the
 * nearest declaration wins, or `null` if no [HtmlSemanticElement] is present.
 */
fun Modifier.htmlSemanticSpecOrNull(): HtmlSemanticSpec? =
    foldIn<HtmlSemanticSpec?>(null) { acc, element ->
        if (element is HtmlSemanticElement) element.spec else acc
    }

/**
 * Returns a [Modifier] chain with all [HtmlSemanticElement]s removed.
 *
 * Used by headless and semantic appliers to separate semantic declarations from Compose UI
 * modifiers.
 */
fun Modifier.withoutHtmlSemantic(): Modifier =
    foldIn<Modifier>(Modifier) { acc, element ->
        if (element is HtmlSemanticElement) acc else acc then element
    }
