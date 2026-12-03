package run.thespot.semantic.core

import androidx.compose.runtime.Immutable

/**
 * `og:type` values this library emits.
 *
 * @property value Standard Open Graph type token.
 */
enum class OpenGraphType(val value: String) {
    Website("website"),
    Article("article"),
    Profile("profile"),
    Book("book"),
}

/**
 * `twitter:card` values this library emits.
 *
 * @property value Standard Twitter Card type token.
 */
enum class TwitterCardType(val value: String) {
    Summary("summary"),
    SummaryLargeImage("summary_large_image"),
    Player("player"),
    App("app"),
}

/**
 * One `<meta>` tag in the document `<head>`.
 *
 * @property attribute Name of the key attribute (`"property"` for Open Graph or `"name"` for
 *   Twitter/description).
 * @property key Meta key (for example, `"twitter:card"` or `"og:title"`).
 * @property content Meta content value.
 */
@Immutable
data class MetaTag(
    val attribute: String,
    val key: String,
    val content: String,
)

/**
 * Structured Twitter Card metadata for a page `<head>`.
 *
 * @property card Card layout type emitted as `twitter:card`.
 * @property title Optional `twitter:title`; falls back to the page title when null or blank.
 * @property description Optional `twitter:description`; falls back to the page description when
 *   null or blank.
 * @property image Optional `twitter:image` URL.
 * @property site Optional `twitter:site` handle (for example, `"@example"`).
 */
@Immutable
data class TwitterCard(
    val card: TwitterCardType,
    val title: String? = null,
    val description: String? = null,
    val image: String? = null,
    val site: String? = null,
) {
    /**
     * Returns ordered `<meta name="twitter:*">` tags: `twitter:card`, followed by `twitter:title`,
     * `twitter:description`, `twitter:image`, and `twitter:site` whenever non-blank.
     *
     * [defaultTitle] and [defaultDescription] are used when [title] or [description] is null or
     * blank.
     */
    fun tags(defaultTitle: String? = null, defaultDescription: String? = null): List<MetaTag> = buildList {
        add(MetaTag(attribute = "name", key = "twitter:card", content = card.value))

        val effectiveTitle = title?.takeIf { it.isNotBlank() } ?: defaultTitle?.takeIf { it.isNotBlank() }
        if (effectiveTitle != null) {
            add(MetaTag(attribute = "name", key = "twitter:title", content = effectiveTitle))
        }

        val effectiveDescription = description?.takeIf { it.isNotBlank() }
            ?: defaultDescription?.takeIf { it.isNotBlank() }
        if (effectiveDescription != null) {
            add(MetaTag(attribute = "name", key = "twitter:description", content = effectiveDescription))
        }

        if (!image.isNullOrBlank()) {
            add(MetaTag(attribute = "name", key = "twitter:image", content = image))
        }

        if (!site.isNullOrBlank()) {
            add(MetaTag(attribute = "name", key = "twitter:site", content = site))
        }
    }
}
