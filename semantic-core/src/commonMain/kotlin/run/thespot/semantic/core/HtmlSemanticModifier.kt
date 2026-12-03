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
 * Attaches an [HtmlSemanticSpec] to this composable's node in Compose's semantics tree.
 *
 * The declaration lives in Compose's own semantics tree rather than a separate wrapper hierarchy,
 * so Android, iOS, desktop, and Wasm accessibility as well as headless extraction all inspect the
 * same node.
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
): Modifier = semantics(mergeDescendants = false) {
    htmlSemanticSpec = HtmlSemanticSpec(
        tag = tag,
        text = text,
        href = href,
        src = src,
        alt = alt,
        role = role,
        ariaLabel = ariaLabel,
        attributes = attributes,
    )
}
