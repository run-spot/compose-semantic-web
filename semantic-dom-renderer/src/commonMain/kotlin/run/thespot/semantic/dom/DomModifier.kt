package run.thespot.semantic.dom

import androidx.compose.runtime.Immutable
import run.thespot.semantic.core.HtmlAttributePolicy
import kotlin.math.abs
import kotlin.math.round

/**
 * Pure-Kotlin CSS declaration and rule sanitizer shared by SSR serialization and Wasm browser
 * patching.
 *
 * Rejects CSS injection vectors including braces (`{`, `}`), declaration terminators (`;`), HTML
 * angle brackets (`<`, `>`), escape sequences (`\`), comment tokens, control characters, and
 * dangerous functional or at-rule constructs (`url(`, `expression(`, `@import`, `@charset`,
 * `javascript:`, `vbscript:`, `behavior:`, `-moz-binding`).
 */
object CssSanitizer {
    private val FORBIDDEN_NORMALIZED_TOKENS = listOf(
        "url(",
        "expression(",
        "@import",
        "@charset",
        "javascript:",
        "vbscript:",
        "behavior:",
        "-moz-binding",
    )

    /**
     * Returns true when [property] is a valid standard CSS property name (`[a-z][a-z0-9-]*`) or a
     * CSS custom property (`--[A-Za-z0-9_-]+`).
     */
    fun isSafePropertyName(property: String): Boolean {
        if (property.isEmpty()) return false
        if (property.startsWith("--")) {
            if (property.length <= 2) return false
            for (i in 2 until property.length) {
                val ch = property[i]
                if (!(ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_')) {
                    return false
                }
            }
            return true
        }
        val first = property[0]
        if (first !in 'a'..'z') return false
        for (i in 1 until property.length) {
            val ch = property[i]
            if (!(ch in 'a'..'z' || ch in '0'..'9' || ch == '-')) {
                return false
            }
        }
        return true
    }

    /**
     * Validates [raw] and returns the trimmed CSS property value if safe, or `null` when it
     * contains disallowed characters or CSS injection constructs.
     */
    fun sanitizeValue(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        for (ch in trimmed) {
            if (ch.code < 0x20 || ch.code == 0x7F) return null
            if (ch == '{' || ch == '}' || ch == ';' || ch == '<' || ch == '>' || ch == '\\') {
                return null
            }
        }

        if ("/*" in trimmed || "*/" in trimmed) return null

        val normalized = buildString(trimmed.length) {
            for (ch in trimmed) {
                if (!ch.isWhitespace()) {
                    append(ch.lowercaseChar())
                }
            }
        }
        for (token in FORBIDDEN_NORMALIZED_TOKENS) {
            if (token in normalized) return null
        }

        return trimmed
    }

    /**
     * Validates a single CSS declaration pair and returns normalized `(property, value)`, or `null`
     * if either the property name or value is unsafe.
     */
    fun sanitizeDeclaration(property: String, value: String): Pair<String, String>? {
        val normalizedProperty = property.trim().let { prop ->
            if (prop.startsWith("--")) prop else prop.lowercase()
        }
        if (!isSafePropertyName(normalizedProperty)) return null
        val safeValue = sanitizeValue(value) ?: return null
        return normalizedProperty to safeValue
    }

    /**
     * Sanitizes a single CSS class token to `[A-Za-z0-9_-]+`, returning `null` if invalid.
     */
    fun sanitizeClassName(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        for (ch in trimmed) {
            if (!(ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '-' || ch == '_')) {
                return null
            }
        }
        return trimmed
    }

    /**
     * Validates a CSS selector for [serializeRule], rejecting braces, semicolons, angle brackets,
     * backslashes, at-rules, comments, and control characters.
     */
    fun sanitizeSelector(raw: String?): String? {
        if (raw == null) return null
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        for (ch in trimmed) {
            if (ch.code < 0x20 || ch.code == 0x7F) return null
            if (ch == '{' || ch == '}' || ch == ';' || ch == '<' || ch == '>' || ch == '\\' || ch == '@') {
                return null
            }
        }
        if ("/*" in trimmed || "*/" in trimmed) return null
        return trimmed
    }

    /**
     * Deterministically serializes [styles] into an inline `style` attribute value with properties
     * sorted lexicographically by name. Unsafe entries are omitted.
     */
    fun serializeInlineStyle(styles: Map<String, String>): String {
        if (styles.isEmpty()) return ""
        val sanitized = ArrayList<Pair<String, String>>(styles.size)
        for ((prop, value) in styles) {
            val clean = sanitizeDeclaration(prop, value) ?: continue
            sanitized.add(clean)
        }
        if (sanitized.isEmpty()) return ""
        sanitized.sortBy { it.first }
        return buildString {
            for (i in sanitized.indices) {
                if (i > 0) append("; ")
                append(sanitized[i].first)
                append(": ")
                append(sanitized[i].second)
            }
        }
    }

    /**
     * Deterministically serializes [styles] into a CSS rule block (`selector { prop: val; }`), or
     * `null` if [selector] is unsafe or no safe declarations remain.
     */
    fun serializeRule(selector: String, styles: Map<String, String>): String? {
        val safeSelector = sanitizeSelector(selector) ?: return null
        val body = serializeInlineStyle(styles)
        if (body.isEmpty()) return null
        return "$safeSelector { $body; }"
    }
}

/**
 * Immutable modifier chain for DOM-first composables (`DomColumn`, `DomRow`, `DomText`, etc.).
 *
 * Mirrors Compose's `Modifier` builder idiom while targeting native HTML attributes, sanitized CSS
 * styles, deterministic semantic keys, and browser event callbacks without depending on Compose UI
 * or Skiko.
 */
@Immutable
open class DomModifier internal constructor(
    val styles: Map<String, String> = emptyMap(),
    val hoverStyles: Map<String, String> = emptyMap(),
    val focusStyles: Map<String, String> = emptyMap(),
    val classes: List<String> = emptyList(),
    val attributes: Map<String, String> = emptyMap(),
    val htmlId: String? = null,
    val key: String? = null,
    val role: String? = null,
    val ariaLabel: String? = null,
    val href: String? = null,
    val src: String? = null,
    val alt: String? = null,
    val onClick: (() -> Unit)? = null,
    val onInput: ((String) -> Unit)? = null,
    val onSubmit: (() -> Unit)? = null,
) {
    /** Empty root modifier, allowing `DomModifier.padding(16).fillMaxWidth()` chains. */
    companion object : DomModifier()

    /** Combines this modifier with [other]; [other]'s properties take precedence on conflict. */
    infix fun then(other: DomModifier): DomModifier {
        if (other === Companion) return this
        if (this === Companion) return other
        val mergedStyles = mergeStyleMaps(styles, other.styles)
        val mergedHoverStyles = mergeStyleMaps(hoverStyles, other.hoverStyles)
        val mergedFocusStyles = mergeStyleMaps(focusStyles, other.focusStyles)
        val mergedClasses = if (classes.isEmpty()) {
            other.classes
        } else if (other.classes.isEmpty()) {
            classes
        } else {
            val result = ArrayList<String>(classes.size + other.classes.size)
            for (c in classes) {
                if (c !in result) result.add(c)
            }
            for (c in other.classes) {
                if (c !in result) result.add(c)
            }
            result
        }
        val mergedAttributes = if (attributes.isEmpty()) {
            other.attributes
        } else if (other.attributes.isEmpty()) {
            attributes
        } else {
            LinkedHashMap(attributes).apply { putAll(other.attributes) }
        }
        return DomModifier(
            styles = mergedStyles,
            hoverStyles = mergedHoverStyles,
            focusStyles = mergedFocusStyles,
            classes = mergedClasses,
            attributes = mergedAttributes,
            htmlId = other.htmlId ?: htmlId,
            key = other.key ?: key,
            role = other.role ?: role,
            ariaLabel = other.ariaLabel ?: ariaLabel,
            href = other.href ?: href,
            src = other.src ?: src,
            alt = other.alt ?: alt,
            onClick = other.onClick ?: onClick,
            onInput = other.onInput ?: onInput,
            onSubmit = other.onSubmit ?: onSubmit,
        )
    }

    /** Sets uniform CSS padding in pixels. */
    fun padding(allPx: Int): DomModifier = style("padding", "${allPx.coerceAtLeast(0)}px")

    /** Sets vertical and horizontal CSS padding in pixels. */
    fun padding(verticalPx: Int = 0, horizontalPx: Int = 0): DomModifier =
        style("padding", "${verticalPx.coerceAtLeast(0)}px ${horizontalPx.coerceAtLeast(0)}px")

    /** Sets top, right, bottom, and left CSS padding in pixels. */
    fun padding(topPx: Int, rightPx: Int, bottomPx: Int, leftPx: Int): DomModifier = style(
        "padding",
        "${topPx.coerceAtLeast(0)}px ${rightPx.coerceAtLeast(0)}px ${bottomPx.coerceAtLeast(0)}px ${leftPx.coerceAtLeast(0)}px",
    )

    /** Sets `padding-left` and `padding-right` in pixels. */
    fun paddingHorizontal(px: Int): DomModifier {
        val value = "${px.coerceAtLeast(0)}px"
        return withStyles("padding-left" to value, "padding-right" to value)
    }

    /** Sets `padding-top` and `padding-bottom` in pixels. */
    fun paddingVertical(px: Int): DomModifier {
        val value = "${px.coerceAtLeast(0)}px"
        return withStyles("padding-top" to value, "padding-bottom" to value)
    }

    /** Sets uniform CSS margin in pixels. */
    fun margin(allPx: Int): DomModifier = style("margin", "${allPx}px")

    /** Sets vertical and horizontal CSS margin in pixels. */
    fun margin(verticalPx: Int, horizontalPx: Int): DomModifier =
        style("margin", "${verticalPx}px ${horizontalPx}px")

    /** Sets top, right, bottom, and left CSS margin in pixels. */
    fun margin(topPx: Int, rightPx: Int, bottomPx: Int, leftPx: Int): DomModifier =
        style("margin", "${topPx}px ${rightPx}px ${bottomPx}px ${leftPx}px")

    /** Sets CSS `background-color` (validated by [CssSanitizer]). */
    fun background(cssColor: String): DomModifier = style("background-color", cssColor)

    /** Sets CSS `color` (validated by [CssSanitizer]). */
    fun color(cssColor: String): DomModifier = style("color", cssColor)

    /** Sets CSS `font-size` in pixels. */
    fun fontSizePx(px: Int): DomModifier = style("font-size", "${px.coerceAtLeast(0)}px")

    /** Sets numeric CSS `font-weight` (for example, `400`, `600`, `700`). */
    fun fontWeight(weight: Int): DomModifier = style("font-weight", weight.coerceIn(1, 1000).toString())

    /** Sets keyword CSS `font-weight` (for example, `"bold"`, `"normal"`). */
    fun fontWeight(weight: String): DomModifier = style("font-weight", weight)

    /** Sets CSS `line-height` in pixels. */
    fun lineHeightPx(px: Int): DomModifier = style("line-height", "${px.coerceAtLeast(0)}px")

    /** Sets CSS `text-align` (for example, `"left"`, `"center"`, `"right"`). */
    fun textAlign(alignment: String): DomModifier = style("text-align", alignment)

    /** Sets CSS `width` in pixels. */
    fun widthPx(px: Int): DomModifier = style("width", "${px.coerceAtLeast(0)}px")

    /** Sets CSS `height` in pixels. */
    fun heightPx(px: Int): DomModifier = style("height", "${px.coerceAtLeast(0)}px")

    /** Sets CSS `width: 100%`. */
    fun fillMaxWidth(): DomModifier = style("width", "100%")

    /** Sets CSS `height: 100%`. */
    fun fillMaxHeight(): DomModifier = style("height", "100%")

    /** Sets CSS `width: 100%; height: 100%`. */
    fun fillMaxSize(): DomModifier = withStyles("width" to "100%", "height" to "100%")

    /** Sets Flexbox/Grid `gap` in pixels. */
    fun gapPx(px: Int): DomModifier = style("gap", "${px.coerceAtLeast(0)}px")

    /** Sets CSS `border` shorthand (for example, `"1px solid #e2e8f0"`). */
    fun border(spec: String): DomModifier = style("border", spec)

    /** Sets CSS `border` from pixel width, color, and line style. */
    fun border(widthPx: Int, color: String, style: String = "solid"): DomModifier =
        style("border", "${widthPx.coerceAtLeast(0)}px $style $color")

    /** Sets CSS `border-radius` in pixels. */
    fun cornerRadiusPx(px: Int): DomModifier = style("border-radius", "${px.coerceAtLeast(0)}px")

    /** Sets Flexbox `align-items` (for example, `"center"`, `"stretch"`, `"flex-start"`). */
    fun alignItems(value: String): DomModifier = style("align-items", value)

    /** Sets Flexbox `justify-content` (for example, `"space-between"`, `"center"`). */
    fun justifyContent(value: String): DomModifier = style("justify-content", value)

    /** Sets Flexbox `flex-grow` with deterministic cross-platform numeric formatting. */
    fun flexGrow(weight: Float): DomModifier =
        style("flex-grow", formatCssNumber(weight.coerceAtLeast(0f)))

    /** Sets CSS `cursor` (for example, `"pointer"`, `"default"`). */
    fun cursor(value: String): DomModifier = style("cursor", value)

    /**
     * Adds styles applied automatically on `:hover` via deterministic CSS-in-Kotlin class
     * extraction (no hand-written CSS required).
     */
    fun hover(block: DomModifier.() -> DomModifier): DomModifier {
        val scoped = Companion.block()
        if (scoped.styles.isEmpty()) return this
        return copyModifier(hoverStyles = mergeStyleMaps(hoverStyles, scoped.styles))
    }

    /**
     * Adds styles applied automatically on `:focus` via deterministic CSS-in-Kotlin class
     * extraction (no hand-written CSS required).
     */
    fun focus(block: DomModifier.() -> DomModifier): DomModifier {
        val scoped = Companion.block()
        if (scoped.styles.isEmpty()) return this
        return copyModifier(focusStyles = mergeStyleMaps(focusStyles, scoped.styles))
    }

    /**
     * Adds a sanitized CSS declaration (`property: value`). Unsafe property names or injection
     * payloads are silently dropped.
     */
    fun style(property: String, value: String): DomModifier {
        val clean = CssSanitizer.sanitizeDeclaration(property, value) ?: return this
        val nextStyles = LinkedHashMap(styles)
        nextStyles[clean.first] = clean.second
        return copyModifier(styles = nextStyles)
    }

    /** Sets the HTML `id` attribute. */
    fun id(value: String): DomModifier = copyModifier(htmlId = value.takeIf { it.isNotBlank() })

    /**
     * Sets a stable semantic key used by [DomRootNode.assignIds] to emit a keyed `data-cmp-id`
     * segment (`<parent>-k_<sanitizedKey>`), matching `SemanticId`.
     */
    fun key(value: String): DomModifier = copyModifier(key = value.takeIf { it.isNotBlank() })

    /** Appends one or more sanitized CSS class names. */
    fun cssClass(vararg names: String): DomModifier {
        val next = ArrayList(classes)
        for (raw in names) {
            val clean = CssSanitizer.sanitizeClassName(raw) ?: continue
            if (clean !in next) {
                next.add(clean)
            }
        }
        return copyModifier(classes = next)
    }

    /** Sets the ARIA `role` attribute. */
    fun role(value: String): DomModifier = copyModifier(role = value.takeIf { it.isNotBlank() })

    /** Sets the `aria-label` attribute. */
    fun ariaLabel(value: String): DomModifier = copyModifier(ariaLabel = value.takeIf { it.isNotBlank() })

    /** Sets the `href` URL attribute (validated through `SafeUrl` during attribute projection). */
    fun href(url: String): DomModifier = copyModifier(href = url)

    /** Sets the `src` URL attribute (validated through `SafeUrl` during attribute projection). */
    fun src(url: String): DomModifier = copyModifier(src = url)

    /** Sets the `alt` attribute for images. */
    fun alt(text: String): DomModifier = copyModifier(alt = text)

    /**
     * Adds a custom HTML attribute filtered by [HtmlAttributePolicy]. Unsafe attribute names
     * (`on*`, `srcdoc`, malformed names) and unsafe URL values are dropped.
     */
    fun attribute(name: String, value: String): DomModifier {
        val safeValue = HtmlAttributePolicy.sanitizeValue(name, value) ?: return this
        val next = LinkedHashMap(attributes)
        next[name] = safeValue
        return copyModifier(attributes = next)
    }

    /** Attaches a click handler invoked on browser activation. */
    fun clickable(onClick: () -> Unit): DomModifier = copyModifier(onClick = onClick)

    /** Attaches an IME-safe input handler invoked with the element's current value. */
    fun onInput(handler: (String) -> Unit): DomModifier = copyModifier(onInput = handler)

    /** Attaches a form submit handler (`event.preventDefault()` is invoked automatically). */
    fun onSubmit(handler: () -> Unit): DomModifier = copyModifier(onSubmit = handler)

    /**
     * Serializes [baseStyles] merged with this modifier's [styles] into a deterministic inline CSS
     * string. Modifier declarations override matching properties in [baseStyles].
     */
    fun toInlineCss(baseStyles: Map<String, String> = emptyMap()): String {
        if (baseStyles.isEmpty()) return CssSanitizer.serializeInlineStyle(styles)
        if (styles.isEmpty()) return CssSanitizer.serializeInlineStyle(baseStyles)
        val merged = LinkedHashMap<String, String>(baseStyles.size + styles.size)
        merged.putAll(baseStyles)
        merged.putAll(styles)
        return CssSanitizer.serializeInlineStyle(merged)
    }

    /**
     * Serializes [baseStyles] merged with this modifier's [styles] into a deterministic CSS rule
     * for [selector], or `null` if [selector] is unsafe or there are no safe declarations.
     */
    fun toCssRule(selector: String, baseStyles: Map<String, String> = emptyMap()): String? {
        val merged = LinkedHashMap<String, String>(baseStyles.size + styles.size)
        merged.putAll(baseStyles)
        merged.putAll(styles)
        return CssSanitizer.serializeRule(selector, merged)
    }

    private fun withStyles(vararg pairs: Pair<String, String>): DomModifier {
        val nextStyles = LinkedHashMap(styles)
        var changed = false
        for ((prop, value) in pairs) {
            val clean = CssSanitizer.sanitizeDeclaration(prop, value) ?: continue
            nextStyles[clean.first] = clean.second
            changed = true
        }
        return if (changed) copyModifier(styles = nextStyles) else this
    }

    private fun copyModifier(
        styles: Map<String, String> = this.styles,
        hoverStyles: Map<String, String> = this.hoverStyles,
        focusStyles: Map<String, String> = this.focusStyles,
        classes: List<String> = this.classes,
        attributes: Map<String, String> = this.attributes,
        htmlId: String? = this.htmlId,
        key: String? = this.key,
        role: String? = this.role,
        ariaLabel: String? = this.ariaLabel,
        href: String? = this.href,
        src: String? = this.src,
        alt: String? = this.alt,
        onClick: (() -> Unit)? = this.onClick,
        onInput: ((String) -> Unit)? = this.onInput,
        onSubmit: (() -> Unit)? = this.onSubmit,
    ): DomModifier = DomModifier(
        styles = styles,
        hoverStyles = hoverStyles,
        focusStyles = focusStyles,
        classes = classes,
        attributes = attributes,
        htmlId = htmlId,
        key = key,
        role = role,
        ariaLabel = ariaLabel,
        href = href,
        src = src,
        alt = alt,
        onClick = onClick,
        onInput = onInput,
        onSubmit = onSubmit,
    )

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DomModifier) return false
        return styles == other.styles &&
            hoverStyles == other.hoverStyles &&
            focusStyles == other.focusStyles &&
            classes == other.classes &&
            attributes == other.attributes &&
            htmlId == other.htmlId &&
            key == other.key &&
            role == other.role &&
            ariaLabel == other.ariaLabel &&
            href == other.href &&
            src == other.src &&
            alt == other.alt &&
            onClick == other.onClick &&
            onInput == other.onInput &&
            onSubmit == other.onSubmit
    }

    override fun hashCode(): Int {
        var result = styles.hashCode()
        result = 31 * result + hoverStyles.hashCode()
        result = 31 * result + focusStyles.hashCode()
        result = 31 * result + classes.hashCode()
        result = 31 * result + attributes.hashCode()
        result = 31 * result + (htmlId?.hashCode() ?: 0)
        result = 31 * result + (key?.hashCode() ?: 0)
        result = 31 * result + (role?.hashCode() ?: 0)
        result = 31 * result + (ariaLabel?.hashCode() ?: 0)
        result = 31 * result + (href?.hashCode() ?: 0)
        result = 31 * result + (src?.hashCode() ?: 0)
        result = 31 * result + (alt?.hashCode() ?: 0)
        result = 31 * result + (onClick?.hashCode() ?: 0)
        result = 31 * result + (onInput?.hashCode() ?: 0)
        result = 31 * result + (onSubmit?.hashCode() ?: 0)
        return result
    }

    override fun toString(): String =
        "DomModifier(styles=$styles, hoverStyles=$hoverStyles, focusStyles=$focusStyles, classes=$classes, attributes=$attributes, htmlId=$htmlId, key=$key)"
}

private fun mergeStyleMaps(
    first: Map<String, String>,
    second: Map<String, String>,
): Map<String, String> = when {
    first.isEmpty() -> second
    second.isEmpty() -> first
    else -> LinkedHashMap(first).apply { putAll(second) }
}

private fun formatCssNumber(value: Float): String {
    if (!value.isFinite()) return "0"
    val rounded = value.toInt()
    if (value == rounded.toFloat()) return rounded.toString()
    val scaled = round(value.toDouble() * 10_000.0).toLong()
    val sign = if (scaled < 0) "-" else ""
    val magnitude = abs(scaled)
    val intPart = magnitude / 10_000L
    val fracPart = (magnitude % 10_000L).toString().padStart(4, '0').trimEnd('0')
    return if (fracPart.isEmpty()) "$sign$intPart" else "$sign$intPart.$fracPart"
}
