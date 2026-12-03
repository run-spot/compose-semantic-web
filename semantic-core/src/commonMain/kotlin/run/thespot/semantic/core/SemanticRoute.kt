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
 *   defaults computed by [openGraph].
 * @property jsonLd Optional raw JSON-LD payload; escaped by the HTML renderer before emission.
 */
@Immutable
data class PageMetadata(
    val title: String,
    val description: String? = null,
    val canonical: String? = null,
    val ogTags: Map<String, String> = emptyMap(),
    val jsonLd: String? = null,
)

/**
 * Returns the effective Open Graph meta tags for this [PageMetadata], supplying `og:title` from
 * [PageMetadata.title] and `og:description` from [PageMetadata.description] when present and not
 * overridden by [PageMetadata.ogTags].
 */
fun PageMetadata.openGraph(): Map<String, String> = buildMap {
    if (title.isNotBlank()) {
        put("og:title", title)
    }
    if (!description.isNullOrBlank()) {
        put("og:description", description)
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
