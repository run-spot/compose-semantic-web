package run.thespot.semantic.dom.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.dom.DomButton
import run.thespot.semantic.dom.DomElement
import run.thespot.semantic.dom.DomLink
import run.thespot.semantic.dom.DomRawText
import run.thespot.semantic.dom.DomTextField

/**
 * Centered responsive page container matching standard Compose top-level layout scaffolding with
 * zero hand-written CSS.
 */
@Composable
fun PageContainer(
    modifier: Modifier = Modifier,
    maxWidth: Dp = 980.dp,
    horizontalPadding: Dp = 24.dp,
    verticalPadding: Dp = 32.dp,
    verticalSpacing: Dp = 24.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = maxWidth)
            .centerHorizontally()
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

/**
 * Vertical Flexbox container mirroring Compose's `Column`, with an optional semantic [tag] so
 * landmarks (`Header`, `Main`, `Section`, `Article`, `Footer`) never lose HTML5 semantics.
 */
@Composable
fun Column(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Stretch,
    tag: HtmlTag = HtmlTag.Div,
    content: @Composable () -> Unit,
) {
    val styles = buildMap {
        put("display", "flex")
        put("flex-direction", "column")
        verticalArrangement.justifyContent?.let { put("justify-content", it) }
        verticalArrangement.spacingPx?.let { put("gap", "${it}px") }
        put("align-items", horizontalAlignment.cssValue)
    }
    DomElement(
        tag = tag,
        modifier = modifier,
        defaultStyles = styles,
        content = content,
    )
}

/** Overload accepting `Arrangement.HorizontalOrVertical` (e.g., `Arrangement.spacedBy(12.dp)`). */
@Composable
fun Column(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.HorizontalOrVertical,
    horizontalAlignment: Alignment.Horizontal = Alignment.Stretch,
    tag: HtmlTag = HtmlTag.Div,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = verticalArrangement.toVertical(),
        horizontalAlignment = horizontalAlignment,
        tag = tag,
        content = content,
    )
}

/**
 * Horizontal Flexbox container mirroring Compose's `Row`, with optional [wrap] and semantic [tag].
 */
@Composable
fun Row(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    wrap: Boolean = false,
    tag: HtmlTag = HtmlTag.Div,
    content: @Composable () -> Unit,
) {
    val styles = buildMap {
        put("display", "flex")
        put("flex-direction", "row")
        horizontalArrangement.justifyContent?.let { put("justify-content", it) }
        horizontalArrangement.spacingPx?.let { put("gap", "${it}px") }
        put("align-items", verticalAlignment.cssValue)
        if (wrap) put("flex-wrap", "wrap")
    }
    DomElement(
        tag = tag,
        modifier = modifier,
        defaultStyles = styles,
        content = content,
    )
}

/** Overload accepting `Arrangement.HorizontalOrVertical` (e.g., `Arrangement.spacedBy(12.dp)`). */
@Composable
fun Row(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.HorizontalOrVertical,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    wrap: Boolean = false,
    tag: HtmlTag = HtmlTag.Div,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement.toHorizontal(),
        verticalAlignment = verticalAlignment,
        wrap = wrap,
        tag = tag,
        content = content,
    )
}

/**
 * Container mirroring Compose's `Box`.
 */
@Composable
fun Box(
    modifier: Modifier = Modifier,
    contentAlignment: Alignment.BoxAlignment = Alignment.TopStart,
    tag: HtmlTag = HtmlTag.Div,
    content: @Composable () -> Unit,
) {
    val styles = mapOf(
        "position" to "relative",
        "display" to "flex",
        "flex-direction" to "column",
        "align-items" to contentAlignment.alignItems,
        "justify-content" to contentAlignment.justifyContent,
    )
    DomElement(
        tag = tag,
        modifier = modifier,
        defaultStyles = styles,
        content = content,
    )
}

/**
 * Auto-fitting responsive CSS Grid container (`repeat(auto-fit, minmax(<minColumnWidth>, 1fr))`)
 * authored purely in Compose Kotlin without CSS strings.
 */
@Composable
fun Grid(
    minColumnWidth: Dp,
    spacing: Dp = 14.dp,
    modifier: Modifier = Modifier,
    tag: HtmlTag = HtmlTag.Div,
    content: @Composable () -> Unit,
) {
    val styles = mapOf(
        "display" to "grid",
        "grid-template-columns" to "repeat(auto-fit, minmax(${minColumnWidth.toRoundedPx().coerceAtLeast(1)}px, 1fr))",
        "gap" to "${spacing.toRoundedPx().coerceAtLeast(0)}px",
    )
    DomElement(
        tag = tag,
        modifier = modifier,
        defaultStyles = styles,
        content = content,
    )
}

/**
 * Elevated or bordered card container mirroring Material's `Surface`.
 */
@Composable
fun Surface(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(16.dp),
    color: Color = Color.White,
    borderWidth: Dp = 1.dp,
    borderColor: Color = Color(0xFFE2E8F0),
    borderTopWidth: Dp = 0.dp,
    borderTopColor: Color = Color.Transparent,
    shadowElevation: Dp = 0.dp,
    verticalSpacing: Dp = 12.dp,
    contentPadding: Dp = 24.dp,
    tag: HtmlTag = HtmlTag.Div,
    content: @Composable () -> Unit,
) {
    var effective = modifier
        .background(color, shape)
        .padding(contentPadding)
    if (borderWidth > 0.dp) {
        effective = effective.border(borderWidth, borderColor, shape)
    }
    if (borderTopWidth > 0.dp && borderTopColor != Color.Transparent) {
        effective = effective.borderTop(borderTopWidth, borderTopColor)
    }
    if (shadowElevation > 0.dp) {
        effective = effective.shadow(shadowElevation)
    }
    Column(
        modifier = effective,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        tag = tag,
        content = content,
    )
}

/**
 * Semantic text element mirroring Compose's `Text`, defaulting to `<p>`.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF475569),
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    lineHeight: TextUnit = TextUnit.Unspecified,
    monospace: Boolean = false,
    uppercase: Boolean = false,
    letterSpacingEm: Float? = null,
    noWrap: Boolean = false,
    tag: HtmlTag = HtmlTag.P,
) {
    val styles = buildMap {
        put("margin", "0")
        put("color", color.toCssColor())
        put("font-size", "${fontSize.toRoundedPx()}px")
        put("font-weight", fontWeight.weight.toString())
        if (lineHeight.isSpecified) {
            put("line-height", "${lineHeight.toRoundedPx()}px")
        }
        if (monospace) {
            put("font-family", "ui-monospace, SFMono-Regular, Menlo, monospace")
        }
        if (uppercase) {
            put("text-transform", "uppercase")
        }
        if (letterSpacingEm != null) {
            put("letter-spacing", "${letterSpacingEm}em")
        }
        if (noWrap) {
            put("white-space", "nowrap")
        }
    }
    DomElement(tag = tag, modifier = modifier, defaultStyles = styles) {
        DomRawText(text)
    }
}

/**
 * Semantic heading (`<h1>`..`<h6>`) with Compose typography parameters.
 */
@Composable
fun Heading(
    level: Int,
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF0F172A),
    fontSize: TextUnit = when (level) {
        1 -> 32.sp
        2 -> 22.sp
        3 -> 17.sp
        else -> 15.sp
    },
    fontWeight: FontWeight = when (level) {
        1 -> FontWeight.Bold
        else -> FontWeight.SemiBold
    },
    lineHeight: TextUnit = when (level) {
        1 -> 40.sp
        2 -> 28.sp
        3 -> 24.sp
        else -> 22.sp
    },
) {
    val tag = when (level) {
        1 -> HtmlTag.H1
        2 -> HtmlTag.H2
        3 -> HtmlTag.H3
        4 -> HtmlTag.H4
        5 -> HtmlTag.H5
        6 -> HtmlTag.H6
        else -> throw IllegalArgumentException("Heading level must be between 1 and 6, got $level")
    }
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        fontWeight = fontWeight,
        lineHeight = lineHeight,
        tag = tag,
    )
}

/**
 * Semantic interactive `<button>` styled purely with Compose parameters and automatic `:hover`
 * extraction.
 */
@Composable
fun Button(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xFF2563EB),
    contentColor: Color = Color.White,
    hoverContainerColor: Color? = null,
    hoverContentColor: Color? = null,
    borderWidth: Dp = 0.dp,
    borderColor: Color = Color.Transparent,
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
    contentPaddingHorizontal: Dp = 16.dp,
    contentPaddingVertical: Dp = 10.dp,
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.Bold,
    enabled: Boolean = true,
    type: String = "button",
) {
    var effective = Modifier
        .style("display", "inline-flex")
        .style("align-items", "center")
        .style("justify-content", "center")
        .style("font-family", "inherit")
        .style("line-height", "${(fontSize.toRoundedPx() + 5)}px")
        .style("white-space", "nowrap")
        .style("cursor", if (enabled) "pointer" else "not-allowed")
        .style("transition", "background-color 120ms ease, color 120ms ease, border-color 120ms ease")
        .padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical)
        .background(containerColor, shape)
        .color(contentColor.toCssColor())
        .fontSizePx(fontSize.toRoundedPx())
        .fontWeight(fontWeight.weight)

    effective = if (borderWidth > 0.dp) {
        effective.border(borderWidth, borderColor, shape)
    } else {
        effective.style("border", "none")
    }

    if (hoverContainerColor != null || hoverContentColor != null) {
        effective = effective.hover {
            var h = this
            if (hoverContainerColor != null) h = h.background(hoverContainerColor)
            if (hoverContentColor != null) h = h.color(hoverContentColor.toCssColor())
            h
        }
    }

    DomButton(
        text = text,
        onClick = onClick,
        modifier = effective then modifier,
        type = type,
        disabled = !enabled,
    )
}

/**
 * Semantic navigation link (`<a>`) styled purely with Compose parameters and automatic `:hover`.
 */
@Composable
fun Link(
    href: String,
    text: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    containerColor: Color = Color(0xFFEFF6FF),
    contentColor: Color = Color(0xFF2563EB),
    hoverContainerColor: Color? = Color(0xFFDBEAFE),
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
    contentPaddingHorizontal: Dp = 16.dp,
    contentPaddingVertical: Dp = 8.dp,
    fontSize: TextUnit = 15.sp,
    fontWeight: FontWeight = FontWeight.Medium,
    isCurrent: Boolean = false,
) {
    var effective = Modifier
        .style("display", "inline-flex")
        .style("align-items", "center")
        .style("justify-content", "center")
        .style("text-decoration", "none")
        .style("line-height", "20px")
        .style("white-space", "nowrap")
        .style("transition", "background-color 120ms ease, color 120ms ease")
        .padding(horizontal = contentPaddingHorizontal, vertical = contentPaddingVertical)
        .background(containerColor, shape)
        .color(contentColor.toCssColor())
        .fontSizePx(fontSize.toRoundedPx())
        .fontWeight(fontWeight.weight)

    if (hoverContainerColor != null) {
        effective = effective.hover { background(hoverContainerColor) }
    }
    if (isCurrent) {
        effective = effective.attribute("aria-current", "page")
    }

    DomLink(
        href = href,
        text = text,
        modifier = effective then modifier,
        onClick = onClick,
    )
}

/**
 * Native IME-safe text input (`<input>` or `<textarea>`) styled purely with Compose parameters and
 * automatic `:focus` ring extraction.
 */
@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    contentDescription: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    height: Dp = 44.dp,
    containerColor: Color = if (isError) Color(0xFFFEF2F2) else Color(0xFFF8FAFC),
    textColor: Color = Color(0xFF0F172A),
    borderColor: Color = if (isError) Color(0xFFDC2626) else Color(0xFFE2E8F0),
    focusBorderColor: Color = if (isError) Color(0xFFDC2626) else Color(0xFF2563EB),
    shape: RoundedCornerShape = RoundedCornerShape(10.dp),
) {
    val effective = Modifier
        .fillMaxWidth()
        .height(height)
        .padding(horizontal = 12.dp)
        .background(containerColor, shape)
        .border(1.dp, borderColor, shape)
        .color(textColor.toCssColor())
        .fontSizePx(15)
        .style("font-family", "inherit")
        .style("outline", "none")
        .focus {
            border(1.dp, focusBorderColor, shape)
                .style("box-shadow", "0 0 0 3px rgba(37, 99, 235, 0.15)")
        } then modifier

    DomTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = effective,
        placeholder = placeholder,
        isMultiline = !singleLine,
        ariaLabel = contentDescription,
    )
}

// ---------------------------------------------------------------------------
// Semantic HTML5 landmark containers (standard Compose API, zero lost semantics)
// ---------------------------------------------------------------------------

/** Semantic `<header>` landmark styled as a vertical `Column`. */
@Composable
fun Header(
    modifier: Modifier = Modifier,
    verticalSpacing: Dp = 16.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        tag = HtmlTag.Header,
        content = content,
    )
}

/** Semantic `<nav>` landmark styled as a wrapping horizontal `Row`. */
@Composable
fun Nav(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    horizontalSpacing: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = modifier.semantics(contentDescription = contentDescription),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing),
        wrap = true,
        tag = HtmlTag.Nav,
        content = content,
    )
}

/** Semantic `<main>` primary content landmark. */
@Composable
fun Main(
    modifier: Modifier = Modifier,
    verticalSpacing: Dp = 20.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        tag = HtmlTag.Main,
        content = content,
    )
}

/** Semantic `<section>` landmark card or region. */
@Composable
fun Section(
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    verticalSpacing: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.semantics(contentDescription = contentDescription),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        tag = HtmlTag.Section,
        content = content,
    )
}

/** Semantic `<article>` landmark. */
@Composable
fun Article(
    modifier: Modifier = Modifier,
    verticalSpacing: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        tag = HtmlTag.Article,
        content = content,
    )
}

/** Semantic `<footer>` landmark. */
@Composable
fun Footer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier.padding(top = 4.dp),
        tag = HtmlTag.Footer,
        content = content,
    )
}

/** Semantic `<ul>` list without default browser bullets/indentation. */
@Composable
fun UnorderedList(
    modifier: Modifier = Modifier,
    verticalSpacing: Dp = 8.dp,
    content: @Composable () -> Unit,
) {
    val reset = Modifier
        .style("margin", "0")
        .style("padding", "0")
        .style("list-style", "none")
    Column(
        modifier = reset then modifier,
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        tag = HtmlTag.Ul,
        content = content,
    )
}

/** Semantic `<li>` list item. */
@Composable
fun ListItem(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFF475569),
    fontSize: TextUnit = 15.sp,
    lineHeight: TextUnit = 22.sp,
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        tag = HtmlTag.Li,
    )
}

// ---------------------------------------------------------------------------
// Semantic Data Table primitives (zero hand-written CSS)
// ---------------------------------------------------------------------------

/** Horizontally scrollable wrapper + semantic `<table>`. */
@Composable
fun DataTable(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    DomElement(
        tag = HtmlTag.Div,
        modifier = Modifier.fillMaxWidth().style("overflow-x", "auto"),
    ) {
        DomElement(
            tag = HtmlTag.Table,
            modifier = Modifier
                .fillMaxWidth()
                .style("border-collapse", "collapse")
                .style("text-align", "left")
                .fontSizePx(14) then modifier,
            content = content,
        )
    }
}

/** Semantic `<thead>`. */
@Composable
fun TableHead(content: @Composable () -> Unit) {
    DomElement(tag = HtmlTag.Thead, content = content)
}

/** Semantic `<tbody>`. */
@Composable
fun TableBody(content: @Composable () -> Unit) {
    DomElement(tag = HtmlTag.Tbody, content = content)
}

/** Semantic `<tr>` with optional selection highlight and hover feedback. */
@Composable
fun TableRow(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var effective = Modifier.style("transition", "background-color 100ms ease")
    if (selected) {
        effective = effective.background(Color(0xFFEFF6FF))
    }
    if (onClick != null) {
        effective = effective
            .cursor("pointer")
            .clickable(onClick)
        if (!selected) {
            effective = effective.hover { background(Color(0xFFF8FAFC)) }
        }
    }
    DomElement(tag = HtmlTag.Tr, modifier = effective then modifier, content = content)
}

/** Semantic `<th>` column header cell. */
@Composable
fun TableHeaderCell(text: String, modifier: Modifier = Modifier) {
    DomElement(
        tag = HtmlTag.Th,
        modifier = Modifier
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .borderBottom(1.dp, Color(0xFFE2E8F0))
            .color("#64748B")
            .fontSizePx(12)
            .fontWeight(700)
            .style("letter-spacing", "0.03em")
            .style("text-transform", "uppercase")
            .style("white-space", "nowrap") then modifier,
    ) {
        DomRawText(text)
    }
}

/** Semantic `<td>` data cell. */
@Composable
fun TableCell(
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
    content: @Composable () -> Unit,
) {
    var effective = Modifier
        .padding(12.dp)
        .borderBottom(1.dp, Color(0xFFF1F5F9))
        .style("vertical-align", "middle")
    if (monospace) {
        effective = effective
            .color("#334155")
            .fontSizePx(13)
            .style("font-family", "ui-monospace, SFMono-Regular, Menlo, monospace")
            .style("white-space", "nowrap")
    }
    DomElement(tag = HtmlTag.Td, modifier = effective then modifier, content = content)
}

// ---------------------------------------------------------------------------
// Accessible Modal Dialog (backdrop + centered card + click isolation)
// ---------------------------------------------------------------------------

/**
 * Accessible centered modal dialog (`role="dialog"`, `aria-modal="true"`) with dimmed backdrop
 * click-to-dismiss and zero hand-written CSS.
 */
@Composable
fun ModalDialog(
    onDismissRequest: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 480.dp,
    content: @Composable () -> Unit,
) {
    DomElement(
        tag = HtmlTag.Div,
        modifier = Modifier
            .semantics(key = "modal-backdrop")
            .style("position", "fixed")
            .style("inset", "0")
            .style("z-index", "50")
            .style("display", "flex")
            .style("align-items", "center")
            .style("justify-content", "center")
            .padding(20.dp)
            .background(Color(0x8C0F172A))
            .clickable(onDismissRequest),
    ) {
        Surface(
            modifier = Modifier
                .semantics(key = "modal-dialog", role = "dialog", contentDescription = contentDescription)
                .attribute("aria-modal", "true")
                .fillMaxWidth()
                .widthIn(max = maxWidth)
                .clickable { /* Absorb clicks inside the dialog so backdrop click does not fire. */ } then modifier,
            shape = RoundedCornerShape(18.dp),
            color = Color.White,
            borderWidth = 0.dp,
            shadowElevation = 24.dp,
            verticalSpacing = 16.dp,
            contentPadding = 24.dp,
            content = content,
        )
    }
}
