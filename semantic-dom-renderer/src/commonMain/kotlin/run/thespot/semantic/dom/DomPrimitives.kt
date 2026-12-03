package run.thespot.semantic.dom

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ComposeNode
import run.thespot.semantic.core.HtmlTag

/**
 * Low-level DOM element composable backed directly by [DomNodeApplier] without Compose UI or Skiko.
 */
@Composable
fun DomElement(
    tag: HtmlTag,
    modifier: DomModifier = DomModifier,
    defaultStyles: Map<String, String> = emptyMap(),
    defaultClasses: List<String> = emptyList(),
    extraAttributes: Map<String, String> = emptyMap(),
    content: @Composable () -> Unit = {},
) {
    ComposeNode<DomElementNode, DomNodeApplier>(
        factory = { DomElementNode(tag) },
        update = {
            set(tag) { this.tag = it }
            set(modifier) { this.modifier = it }
            set(defaultStyles) { this.defaultStyles = it }
            set(defaultClasses) { this.defaultClasses = it }
            set(extraAttributes) { this.extraAttributes = it }
        },
        content = content,
    )
}

/**
 * Emits a raw DOM text node inside the enclosing [DomElement].
 */
@Composable
fun DomRawText(text: String) {
    ComposeNode<DomTextNode, DomNodeApplier>(
        factory = { DomTextNode(text) },
        update = {
            set(text) { this.text = it }
        },
    )
}

/**
 * Vertical CSS Flexbox container (`display: flex; flex-direction: column`).
 */
@Composable
fun DomColumn(
    modifier: DomModifier = DomModifier,
    gapPx: Int? = null,
    alignItems: String? = null,
    justifyContent: String? = null,
    content: @Composable () -> Unit,
) {
    val styles = buildMap {
        put("display", "flex")
        put("flex-direction", "column")
        if (gapPx != null) put("gap", "${gapPx.coerceAtLeast(0)}px")
        if (alignItems != null) put("align-items", alignItems)
        if (justifyContent != null) put("justify-content", justifyContent)
    }
    DomElement(
        tag = HtmlTag.Div,
        modifier = modifier,
        defaultStyles = styles,
        defaultClasses = DOM_COL_CLASSES,
        content = content,
    )
}

/**
 * Horizontal CSS Flexbox container (`display: flex; flex-direction: row`).
 */
@Composable
fun DomRow(
    modifier: DomModifier = DomModifier,
    gapPx: Int? = null,
    alignItems: String? = null,
    justifyContent: String? = null,
    wrap: Boolean = false,
    content: @Composable () -> Unit,
) {
    val styles = buildMap {
        put("display", "flex")
        put("flex-direction", "row")
        if (gapPx != null) put("gap", "${gapPx.coerceAtLeast(0)}px")
        if (alignItems != null) put("align-items", alignItems)
        if (justifyContent != null) put("justify-content", justifyContent)
        if (wrap) put("flex-wrap", "wrap")
    }
    DomElement(
        tag = HtmlTag.Div,
        modifier = modifier,
        defaultStyles = styles,
        defaultClasses = DOM_ROW_CLASSES,
        content = content,
    )
}

/**
 * Relative-positioned CSS Flexbox container (`position: relative; display: flex; flex-direction: column`).
 */
@Composable
fun DomBox(
    modifier: DomModifier = DomModifier,
    content: @Composable () -> Unit,
) {
    DomElement(
        tag = HtmlTag.Div,
        modifier = modifier,
        defaultStyles = DOM_BOX_STYLES,
        defaultClasses = DOM_BOX_CLASSES,
        content = content,
    )
}

/** Semantic `<header>` landmark container. */
@Composable
fun DomHeader(
    modifier: DomModifier = DomModifier,
    content: @Composable () -> Unit,
) {
    DomElement(tag = HtmlTag.Header, modifier = modifier, content = content)
}

/** Semantic `<nav>` navigation landmark container. */
@Composable
fun DomNav(
    modifier: DomModifier = DomModifier,
    ariaLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val effective = if (ariaLabel != null) modifier.ariaLabel(ariaLabel) else modifier
    DomElement(tag = HtmlTag.Nav, modifier = effective, content = content)
}

/** Semantic `<main>` primary content landmark container. */
@Composable
fun DomMain(
    modifier: DomModifier = DomModifier,
    content: @Composable () -> Unit,
) {
    DomElement(tag = HtmlTag.Main, modifier = modifier, content = content)
}

/** Semantic `<section>` landmark container. */
@Composable
fun DomSection(
    modifier: DomModifier = DomModifier,
    ariaLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val effective = if (ariaLabel != null) modifier.ariaLabel(ariaLabel) else modifier
    DomElement(tag = HtmlTag.Section, modifier = effective, content = content)
}

/** Semantic `<article>` landmark container. */
@Composable
fun DomArticle(
    modifier: DomModifier = DomModifier,
    content: @Composable () -> Unit,
) {
    DomElement(tag = HtmlTag.Article, modifier = modifier, content = content)
}

/** Semantic `<aside>` complementary landmark container. */
@Composable
fun DomAside(
    modifier: DomModifier = DomModifier,
    ariaLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val effective = if (ariaLabel != null) modifier.ariaLabel(ariaLabel) else modifier
    DomElement(tag = HtmlTag.Aside, modifier = effective, content = content)
}

/** Semantic `<footer>` landmark container. */
@Composable
fun DomFooter(
    modifier: DomModifier = DomModifier,
    content: @Composable () -> Unit,
) {
    DomElement(tag = HtmlTag.Footer, modifier = modifier, content = content)
}

/**
 * Semantic heading (`<h1>` through `<h6>`).
 *
 * @throws IllegalArgumentException if [level] is outside `1..6`.
 */
@Composable
fun DomHeading(
    level: Int,
    text: String,
    modifier: DomModifier = DomModifier,
) {
    val tag = when (level) {
        1 -> HtmlTag.H1
        2 -> HtmlTag.H2
        3 -> HtmlTag.H3
        4 -> HtmlTag.H4
        5 -> HtmlTag.H5
        6 -> HtmlTag.H6
        else -> throw IllegalArgumentException("DomHeading level must be between 1 and 6, got $level")
    }
    DomElement(tag = tag, modifier = modifier) {
        DomRawText(text)
    }
}

/**
 * Semantic text element, defaulting to `<p>` (override [tag] with `HtmlTag.Span` for inline text).
 */
@Composable
fun DomText(
    text: String,
    modifier: DomModifier = DomModifier,
    tag: HtmlTag = HtmlTag.P,
) {
    DomElement(tag = tag, modifier = modifier) {
        DomRawText(text)
    }
}

/**
 * Semantic anchor (`<a>`) with URL sanitization via `SafeUrl`.
 */
@Composable
fun DomLink(
    href: String,
    text: String,
    modifier: DomModifier = DomModifier,
    target: String? = null,
    rel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    DomLink(
        href = href,
        modifier = modifier,
        target = target,
        rel = rel,
        onClick = onClick,
    ) {
        DomRawText(text)
    }
}

/**
 * Semantic anchor (`<a>`) accepting nested composable children.
 */
@Composable
fun DomLink(
    href: String,
    modifier: DomModifier = DomModifier,
    target: String? = null,
    rel: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var effective = modifier.href(href)
    if (onClick != null) {
        effective = effective.clickable(onClick)
    }
    val extra = buildMap {
        if (!target.isNullOrBlank()) put("target", target)
        if (!rel.isNullOrBlank()) put("rel", rel)
    }
    DomElement(
        tag = HtmlTag.A,
        modifier = effective,
        extraAttributes = extra,
        content = content,
    )
}

/**
 * Semantic interactive `<button>` element.
 */
@Composable
fun DomButton(
    text: String,
    onClick: () -> Unit,
    modifier: DomModifier = DomModifier,
    type: String = "button",
    disabled: Boolean = false,
) {
    DomButton(
        onClick = onClick,
        modifier = modifier,
        type = type,
        disabled = disabled,
    ) {
        DomRawText(text)
    }
}

/**
 * Semantic interactive `<button>` element accepting nested composable children.
 */
@Composable
fun DomButton(
    onClick: () -> Unit,
    modifier: DomModifier = DomModifier,
    type: String = "button",
    disabled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val effective = if (disabled) modifier else modifier.clickable(onClick)
    val extra = buildMap {
        put("type", type)
        if (disabled) put("disabled", "")
    }
    DomElement(
        tag = HtmlTag.Button,
        modifier = effective,
        extraAttributes = extra,
        content = content,
    )
}

/**
 * Semantic `<img>` element with URL sanitization via `SafeUrl`.
 */
@Composable
fun DomImage(
    src: String,
    alt: String,
    modifier: DomModifier = DomModifier,
    widthPx: Int? = null,
    heightPx: Int? = null,
    loading: String? = null,
) {
    val effective = modifier.src(src).alt(alt)
    val extra = buildMap {
        if (widthPx != null) put("width", widthPx.coerceAtLeast(0).toString())
        if (heightPx != null) put("height", heightPx.coerceAtLeast(0).toString())
        if (!loading.isNullOrBlank()) put("loading", loading)
    }
    DomElement(
        tag = HtmlTag.Img,
        modifier = effective,
        extraAttributes = extra,
    )
}

/**
 * Semantic unordered (`<ul>`) or ordered (`<ol>`) list container.
 */
@Composable
fun DomList(
    ordered: Boolean = false,
    modifier: DomModifier = DomModifier,
    content: @Composable () -> Unit,
) {
    DomElement(
        tag = if (ordered) HtmlTag.Ol else HtmlTag.Ul,
        modifier = modifier,
        content = content,
    )
}

/**
 * Semantic list item (`<li>`) container.
 */
@Composable
fun DomListItem(
    modifier: DomModifier = DomModifier,
    content: @Composable () -> Unit,
) {
    DomElement(tag = HtmlTag.Li, modifier = modifier, content = content)
}

/**
 * Convenience semantic list item (`<li>`) containing plain text.
 */
@Composable
fun DomListItem(
    text: String,
    modifier: DomModifier = DomModifier,
) {
    DomListItem(modifier = modifier) {
        DomRawText(text)
    }
}

/**
 * Semantic `<form>` container with optional submit handler.
 */
@Composable
fun DomForm(
    modifier: DomModifier = DomModifier,
    action: String? = null,
    method: String? = null,
    onSubmit: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var effective = modifier
    if (onSubmit != null) {
        effective = effective.onSubmit(onSubmit)
    }
    val extra = buildMap {
        if (!action.isNullOrBlank()) put("action", action)
        if (!method.isNullOrBlank()) put("method", method)
    }
    DomElement(
        tag = HtmlTag.Form,
        modifier = effective,
        extraAttributes = extra,
        content = content,
    )
}

/**
 * Native browser IME-safe text input (`<input>` or `<textarea>` when [isMultiline] is true).
 *
 * Supports Korean/Japanese/Chinese IME composition cleanly in WasmJS by deferring programmatic
 * value reconciliation while `compositionstart`..`compositionend` is active.
 */
@Composable
fun DomTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: DomModifier = DomModifier,
    placeholder: String? = null,
    inputType: String = "text",
    isMultiline: Boolean = false,
    autocomplete: String? = null,
    ariaLabel: String? = null,
    disabled: Boolean = false,
    readOnly: Boolean = false,
) {
    var effective = modifier.onInput(onValueChange)
    if (ariaLabel != null) {
        effective = effective.ariaLabel(ariaLabel)
    }
    val extra = buildMap {
        if (!isMultiline) {
            put("type", inputType)
            put("value", value)
        }
        if (placeholder != null) put("placeholder", placeholder)
        if (!autocomplete.isNullOrBlank()) put("autocomplete", autocomplete)
        if (disabled) put("disabled", "")
        if (readOnly) put("readonly", "")
    }
    if (isMultiline) {
        DomElement(
            tag = HtmlTag.Textarea,
            modifier = effective,
            extraAttributes = extra,
        ) {
            DomRawText(value)
        }
    } else {
        DomElement(
            tag = HtmlTag.Input,
            modifier = effective,
            extraAttributes = extra,
        )
    }
}

/**
 * Hybrid escape hatch mounting an optional `<canvas>` island inside a DOM-first page (for example,
 * for charts, WebGL scenes, or an isolated Skia Compose island).
 *
 * Emits `<canvas data-cmp-id="..." data-cmp-island="..." width="..." height="...">`.
 * On WasmJS, [onMount] is invoked once per mounted `<canvas>` element with a
 * `BrowserCanvasElement` (subclass of [DomMountedCanvas]) exposing the live `HTMLCanvasElement`.
 */
@Composable
fun CanvasIsland(
    islandId: String,
    widthPx: Int,
    heightPx: Int,
    modifier: DomModifier = DomModifier,
    fallbackText: String? = null,
    onMount: ((Any) -> Unit)? = null,
) {
    require(islandId.isNotBlank()) { "CanvasIsland islandId must not be blank" }
    val safeWidth = widthPx.coerceAtLeast(0)
    val safeHeight = heightPx.coerceAtLeast(0)
    ComposeNode<DomCanvasIslandNode, DomNodeApplier>(
        factory = {
            DomCanvasIslandNode(
                islandId = islandId,
                widthPx = safeWidth,
                heightPx = safeHeight,
                modifier = modifier,
                fallbackText = fallbackText,
                onMount = onMount,
            )
        },
        update = {
            set(islandId) { this.islandId = it }
            set(safeWidth) { this.widthPx = it }
            set(safeHeight) { this.heightPx = it }
            set(modifier) { this.modifier = it }
            set(fallbackText) { this.fallbackText = it }
            set(onMount) { this.onMount = it }
        },
    )
}

private val DOM_COL_CLASSES = listOf("dom-col")
private val DOM_ROW_CLASSES = listOf("dom-row")
private val DOM_BOX_CLASSES = listOf("dom-box")
private val DOM_BOX_STYLES = mapOf(
    "display" to "flex",
    "flex-direction" to "column",
    "position" to "relative",
)
