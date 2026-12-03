package run.thespot.semantic.core

import androidx.compose.runtime.Immutable

/**
 * Deterministic, schema.org JSON-LD payload builder.
 *
 * [toJson] serializes each payload as one compact JSON object starting with
 * `"@context":"https://schema.org"` and `"@type"`, followed by declared fields in fixed order
 * while omitting null or blank optional values. HTML `<script>` breakout characters (`<`, `>`,
 * `&`) are intentionally left unescaped here because the HTML renderer's JSON-LD serializer escapes
 * them at the `<script type="application/ld+json">` boundary.
 */
sealed interface JsonLd {
    /** Serializes this structured data object into one compact, deterministic JSON string. */
    fun toJson(): String

    /**
     * Schema.org `WebSite` structured data object.
     *
     * @property name Non-blank site name.
     * @property url Non-blank canonical site URL.
     * @property description Optional site description.
     * @property inLanguage Optional BCP 47 language tag (for example, `"en"`).
     */
    @Immutable
    data class WebSite(
        val name: String,
        val url: String,
        val description: String? = null,
        val inLanguage: String? = null,
    ) : JsonLd {
        init {
            require(name.isNotBlank()) { "JsonLd.WebSite name must not be blank" }
            require(url.isNotBlank()) { "JsonLd.WebSite url must not be blank" }
        }

        override fun toJson(): String = buildJsonObject {
            field("@context", SCHEMA_ORG_CONTEXT)
            field("@type", "WebSite")
            field("name", name)
            field("url", url)
            optionalField("description", description)
            optionalField("inLanguage", inLanguage)
        }
    }

    /**
     * Schema.org `WebPage` structured data object.
     *
     * @property name Non-blank page title.
     * @property url Non-blank canonical page URL.
     * @property description Optional page description.
     * @property inLanguage Optional BCP 47 language tag.
     * @property isPartOf Optional parent site URL.
     */
    @Immutable
    data class WebPage(
        val name: String,
        val url: String,
        val description: String? = null,
        val inLanguage: String? = null,
        val isPartOf: String? = null,
    ) : JsonLd {
        init {
            require(name.isNotBlank()) { "JsonLd.WebPage name must not be blank" }
            require(url.isNotBlank()) { "JsonLd.WebPage url must not be blank" }
        }

        override fun toJson(): String = buildJsonObject {
            field("@context", SCHEMA_ORG_CONTEXT)
            field("@type", "WebPage")
            field("name", name)
            field("url", url)
            optionalField("description", description)
            optionalField("inLanguage", inLanguage)
            optionalField("isPartOf", isPartOf)
        }
    }

    /**
     * Schema.org `Article` structured data object.
     *
     * @property headline Non-blank article headline.
     * @property url Non-blank canonical article URL.
     * @property description Optional article summary.
     * @property datePublished Optional ISO-8601 publication date.
     * @property dateModified Optional ISO-8601 modification date.
     * @property authorName Optional author display name (emitted as a schema.org `Person` object).
     * @property image Optional hero image URL.
     */
    @Immutable
    data class Article(
        val headline: String,
        val url: String,
        val description: String? = null,
        val datePublished: String? = null,
        val dateModified: String? = null,
        val authorName: String? = null,
        val image: String? = null,
    ) : JsonLd {
        init {
            require(headline.isNotBlank()) { "JsonLd.Article headline must not be blank" }
            require(url.isNotBlank()) { "JsonLd.Article url must not be blank" }
        }

        override fun toJson(): String = buildJsonObject {
            field("@context", SCHEMA_ORG_CONTEXT)
            field("@type", "Article")
            field("headline", headline)
            field("url", url)
            optionalField("description", description)
            optionalField("datePublished", datePublished)
            optionalField("dateModified", dateModified)
            if (!authorName.isNullOrBlank()) {
                rawField("author") {
                    appendJsonObject {
                        field("@type", "Person")
                        field("name", authorName)
                    }
                }
            }
            optionalField("image", image)
        }
    }

    /**
     * Schema.org `BreadcrumbList` structured data object.
     *
     * Each entry in [items] is emitted as a `ListItem` with a 1-based `position`, `name`, and
     * `item` URL preserving list order.
     */
    @Immutable
    data class BreadcrumbList(val items: List<BreadcrumbItem>) : JsonLd {
        override fun toJson(): String = buildJsonObject {
            field("@context", SCHEMA_ORG_CONTEXT)
            field("@type", "BreadcrumbList")
            rawField("itemListElement") {
                append('[')
                items.forEachIndexed { index, item ->
                    if (index > 0) append(',')
                    appendJsonObject {
                        field("@type", "ListItem")
                        intField("position", index + 1)
                        field("name", item.name)
                        field("item", item.url)
                    }
                }
                append(']')
            }
        }
    }

    /**
     * One item inside a [BreadcrumbList].
     *
     * @property name Non-blank breadcrumb label.
     * @property url Non-blank absolute or canonical destination URL.
     */
    @Immutable
    data class BreadcrumbItem(val name: String, val url: String) {
        init {
            require(name.isNotBlank()) { "JsonLd.BreadcrumbItem name must not be blank" }
            require(url.isNotBlank()) { "JsonLd.BreadcrumbItem url must not be blank" }
        }
    }

    private companion object {
        const val SCHEMA_ORG_CONTEXT = "https://schema.org"
    }
}

private class JsonObjectWriter(private val out: StringBuilder) {
    private var hasFields = false

    fun field(name: String, value: String) {
        writeKey(name)
        appendJsonString(out, value)
    }

    fun optionalField(name: String, value: String?) {
        if (!value.isNullOrBlank()) {
            field(name, value)
        }
    }

    fun intField(name: String, value: Int) {
        writeKey(name)
        out.append(value)
    }

    fun rawField(name: String, block: StringBuilder.() -> Unit) {
        writeKey(name)
        out.block()
    }

    private fun writeKey(name: String) {
        if (hasFields) out.append(',')
        hasFields = true
        appendJsonString(out, name)
        out.append(':')
    }
}

private fun buildJsonObject(block: JsonObjectWriter.() -> Unit): String = buildString {
    appendJsonObject(block)
}

private fun StringBuilder.appendJsonObject(block: JsonObjectWriter.() -> Unit) {
    append('{')
    JsonObjectWriter(this).block()
    append('}')
}

private fun appendJsonString(out: StringBuilder, value: String) {
    out.append('"')
    for (ch in value) {
        when {
            ch == '"' -> out.append("\\\"")
            ch == '\\' -> out.append("\\\\")
            ch.code < 0x20 -> {
                val code = ch.code
                out.append("\\u00")
                out.append(HEX_DIGITS[(code shr 4) and 0xF])
                out.append(HEX_DIGITS[code and 0xF])
            }
            else -> out.append(ch)
        }
    }
    out.append('"')
}

private const val HEX_DIGITS = "0123456789abcdef"
