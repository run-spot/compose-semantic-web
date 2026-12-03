package run.thespot.semantic.core

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable

/**
 * Document-level metadata rendered into the HTML `<head>` for a [SemanticRoute].
 *
 * @property title Page title rendered in `<title>` and used as the default `og:title`.
 * @property description Optional meta description and default `og:description`.
 * @property canonical Optional canonical URL rendered as `<link rel="canonical">`.
 * @property ogTags Explicit Open Graph meta tags (`property` to `content`); entries override
 *   defaults computed by [openGraph] in place and append new keys at the end.
 * @property jsonLd Optional raw JSON-LD payload; escaped by the HTML renderer before emission.
 * @property ogType Optional typed `og:type` value included in [openGraph].
 * @property ogUrl Optional `og:url` value included in [openGraph].
 * @property ogImage Optional `og:image` URL included in [openGraph].
 * @property ogSiteName Optional `og:site_name` value included in [openGraph].
 * @property twitter Optional Twitter Card configuration rendered as `<meta name="twitter:*">`.
 * @property structuredData Ordered typed schema.org [JsonLd] objects rendered as
 *   `<script type="application/ld+json">` blocks.
 */
@Immutable
data class PageMetadata(
    val title: String,
    val description: String? = null,
    val canonical: String? = null,
    val ogTags: Map<String, String> = emptyMap(),
    val jsonLd: String? = null,
    val ogType: OpenGraphType? = null,
    val ogUrl: String? = null,
    val ogImage: String? = null,
    val ogSiteName: String? = null,
    val twitter: TwitterCard? = null,
    val structuredData: List<JsonLd> = emptyList(),
)

/**
 * Returns the effective Open Graph meta tags for this [PageMetadata] in deterministic order:
 * `og:title`, `og:description`, `og:type`, `og:url`, `og:image`, `og:site_name` (each included
 * when set and non-blank), followed by [PageMetadata.ogTags] where explicit entries override
 * earlier values in place and new keys are appended.
 */
fun PageMetadata.openGraph(): Map<String, String> = buildMap {
    if (title.isNotBlank()) {
        put("og:title", title)
    }
    if (!description.isNullOrBlank()) {
        put("og:description", description)
    }
    if (ogType != null) {
        put("og:type", ogType.value)
    }
    if (!ogUrl.isNullOrBlank()) {
        put("og:url", ogUrl)
    }
    if (!ogImage.isNullOrBlank()) {
        put("og:image", ogImage)
    }
    if (!ogSiteName.isNullOrBlank()) {
        put("og:site_name", ogSiteName)
    }
    putAll(ogTags)
}

/**
 * Associates a URL [path] with its [PageMetadata] and root `@Composable` [content].
 *
 * @property path Absolute route path starting with `/` (for example, `"/"` or `"/about"`).
 * @property metadata Document metadata rendered into the page `<head>`.
 * @property content Root composable producing the semantic tree for this route.
 * @throws IllegalArgumentException if [path] does not start with `/`.
 */
class SemanticRoute(
    val path: String,
    val metadata: PageMetadata,
    val content: @Composable () -> Unit,
) {
    init {
        require(path.startsWith("/")) {
            "SemanticRoute path must start with '/': '$path'"
        }
    }
}
