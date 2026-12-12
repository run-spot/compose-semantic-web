package run.thespot.semantic.core

import androidx.compose.runtime.Immutable

/**
 * One site-wide `<link>` element emitted in the document `<head>`.
 *
 * Static site generation writes directory index routes (`/about` → `about/index.html`), so head
 * links such as favicons, `apple-touch-icon`, and preloads must point at files the deployment
 * actually serves. [href] is sanitized through [SafeUrl] at render time, and [rel], [type], and
 * [sizes] are HTML-escaped.
 *
 * @property rel Link relation token (`"icon"`, `"apple-touch-icon"`, `"preload"`, ...).
 * @property href Link target; a site-relative path (`/favicon.svg`) or an absolute `http`/`https` URL.
 * @property type Optional MIME type rendered as `type="..."`.
 * @property sizes Optional `sizes` attribute value such as `"32x32"` or `"any"`.
 */
@Immutable
data class HeadLink(
    val rel: String,
    val href: String,
    val type: String? = null,
    val sizes: String? = null,
)
