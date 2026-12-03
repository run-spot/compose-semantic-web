package run.thespot.semantic.core

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ComposeNode
import androidx.compose.ui.Modifier

/**
 * Compose [AbstractApplier] that builds and mutates an [HtmlSemanticNode] tree top-down.
 *
 * Used by the headless static site generator and reused by future semantic runtimes.
 */
class SemanticApplier(root: HtmlSemanticNode) : AbstractApplier<HtmlSemanticNode>(root) {
    override fun insertTopDown(index: Int, instance: HtmlSemanticNode) {
        current.children.add(index, instance)
    }

    override fun insertBottomUp(index: Int, instance: HtmlSemanticNode) {
        // Tree is constructed top-down in insertTopDown.
    }

    override fun remove(index: Int, count: Int) {
        current.children.remove(index, count)
    }

    override fun move(from: Int, to: Int, count: Int) {
        current.children.move(from, to, count)
    }

    override fun onClear() {
        root.children.clear()
    }
}

/**
 * Emits an [HtmlSemanticNode] into the active [SemanticApplier], merging any [HtmlSemanticSpec]
 * carried by [modifier] over [spec].
 */
@Composable
internal fun SemanticNode(
    spec: HtmlSemanticSpec?,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)? = null,
) {
    val mergedSpec = mergeSemanticSpecs(spec, modifier.htmlSemanticSpecOrNull())
    ComposeNode<HtmlSemanticNode, SemanticApplier>(
        factory = { HtmlSemanticNode(mergedSpec) },
        update = {
            set(mergedSpec) { this.spec = it }
        },
        content = {
            if (content != null) {
                content()
            }
        },
    )
}

/**
 * Emits an untagged structural container node unless [modifier] supplies an [HtmlSemanticSpec].
 */
@Composable
fun Group(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = null, modifier = modifier, content = content)
}

/** Emits a semantic `<main>` landmark container. */
@Composable
fun Main(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Main), modifier = modifier, content = content)
}

/** Emits a semantic `<header>` container. */
@Composable
fun Header(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Header), modifier = modifier, content = content)
}

/** Emits a semantic `<nav>` navigation landmark container. */
@Composable
fun Nav(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Nav), modifier = modifier, content = content)
}

/** Emits a semantic `<section>` container. */
@Composable
fun Section(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Section), modifier = modifier, content = content)
}

/** Emits a semantic `<article>` container. */
@Composable
fun Article(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Article), modifier = modifier, content = content)
}

/** Emits a semantic `<footer>` container. */
@Composable
fun Footer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Footer), modifier = modifier, content = content)
}

/** Emits a semantic `<ul>` unordered list container. */
@Composable
fun Ul(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Ul), modifier = modifier, content = content)
}

/** Emits a semantic `<li>` list item container. */
@Composable
fun Li(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Li), modifier = modifier, content = content)
}

/** Emits a semantic `<li>` list item with plain text [text]. */
@Composable
fun Li(
    text: String,
    modifier: Modifier = Modifier,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Li, text = text), modifier = modifier)
}

/** Emits a semantic `<h1>` heading with [text]. */
@Composable
fun H1(
    text: String,
    modifier: Modifier = Modifier,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.H1, text = text), modifier = modifier)
}

/** Emits a semantic `<h2>` heading with [text]. */
@Composable
fun H2(
    text: String,
    modifier: Modifier = Modifier,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.H2, text = text), modifier = modifier)
}

/** Emits a semantic `<h3>` heading with [text]. */
@Composable
fun H3(
    text: String,
    modifier: Modifier = Modifier,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.H3, text = text), modifier = modifier)
}

/** Emits a semantic `<p>` paragraph with [text]. */
@Composable
fun P(
    text: String,
    modifier: Modifier = Modifier,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.P, text = text), modifier = modifier)
}

/** Emits a semantic `<span>` inline text node with [text]. */
@Composable
fun Span(
    text: String,
    modifier: Modifier = Modifier,
) {
    SemanticNode(spec = HtmlSemanticSpec(tag = HtmlTag.Span, text = text), modifier = modifier)
}

/**
 * Emits a semantic `<a>` hyperlink element pointing to [href].
 *
 * The [href] value is validated by [SafeUrl.sanitize] at HTML render time.
 */
@Composable
fun A(
    href: String,
    text: String? = null,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)? = null,
) {
    SemanticNode(
        spec = HtmlSemanticSpec(tag = HtmlTag.A, text = text, href = href),
        modifier = modifier,
        content = content,
    )
}

/**
 * Emits a semantic `<button>` element.
 *
 * [onClick] is intentionally never invoked during composition; interactive click wiring is
 * handled by the runtime hydration layer in a later milestone.
 */
@Composable
fun Button(
    @Suppress("UNUSED_PARAMETER") onClick: (() -> Unit)? = null,
    text: String? = null,
    modifier: Modifier = Modifier,
    content: (@Composable () -> Unit)? = null,
) {
    SemanticNode(
        spec = HtmlSemanticSpec(tag = HtmlTag.Button, text = text),
        modifier = modifier,
        content = content,
    )
}

/**
 * Emits a semantic void `<img>` element with [src] and alternative text [alt].
 *
 * The [src] URL is validated by [SafeUrl.sanitize] at HTML render time.
 */
@Composable
fun Img(
    src: String,
    alt: String,
    modifier: Modifier = Modifier,
) {
    SemanticNode(
        spec = HtmlSemanticSpec(
            tag = HtmlTag.Img,
            src = src,
            alt = alt,
        ),
        modifier = modifier,
    )
}

/**
 * Emits a semantic void `<input>` element.
 */
@Composable
fun Input(
    value: String? = null,
    type: String = "text",
    placeholder: String? = null,
    ariaLabel: String? = null,
    modifier: Modifier = Modifier,
) {
    val attrs = buildMap {
        put("type", type)
        if (placeholder != null) put("placeholder", placeholder)
        if (value != null) put("value", value)
    }
    SemanticNode(
        spec = HtmlSemanticSpec(
            tag = HtmlTag.Input,
            ariaLabel = ariaLabel,
            attributes = attrs,
        ),
        modifier = modifier,
    )
}
