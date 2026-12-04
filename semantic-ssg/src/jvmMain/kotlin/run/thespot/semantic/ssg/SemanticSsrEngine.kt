package run.thespot.semantic.ssg

import androidx.compose.runtime.Composable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import run.thespot.semantic.core.PageMetadata
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Cache outcome reported on every [SsrResponse].
 */
enum class SsrCacheStatus {
    /** Entry was not cached or had expired past the stale window and was freshly rendered. */
    Miss,

    /** Entry was served directly from cache within `maxAgeSeconds`. */
    Hit,

    /** Stale entry was served immediately while an asynchronous refresh was scheduled. */
    StaleWhileRevalidate,

    /** Cache was bypassed (caching disabled or unmatched 404 route). */
    Bypass,
}

/**
 * Pure-JVM HTTP-agnostic request passed to [SemanticSsrEngine.handle].
 *
 * @property path Request path (for example, `"/about"` or `"/posts/42"`).
 * @property queryParams Decoded query parameters forwarded to matched routes.
 * @property ifNoneMatch Optional HTTP `If-None-Match` header value for conditional `304` handling.
 */
data class SsrRequest(
    val path: String,
    val queryParams: Map<String, String> = emptyMap(),
    val ifNoneMatch: String? = null,
)

/**
 * Pure-JVM HTTP-agnostic response returned by [SemanticSsrEngine.handle].
 *
 * @property status HTTP status code (`200`, `304`, or `404`).
 * @property html Rendered UTF-8 HTML document, or empty string on `304 Not Modified`.
 * @property etag Deterministic strong SHA-256 ETag (`"<64-hex>"`).
 * @property headers Response headers (`Content-Type`, `ETag`, `Cache-Control`, `X-Semantic-Cache`).
 * @property cacheStatus Cache state used to serve this response.
 */
data class SsrResponse(
    val status: Int,
    val html: String,
    val etag: String,
    val headers: Map<String, String>,
    val cacheStatus: SsrCacheStatus,
)

/**
 * Cache TTL, stale-while-revalidate window, and LRU capacity for [SemanticSsrEngine].
 *
 * @property maxAgeSeconds Freshness duration in seconds during which cached entries return [SsrCacheStatus.Hit].
 * @property staleWhileRevalidateSeconds Additional grace window after [maxAgeSeconds] during which
 *   cached entries return [SsrCacheStatus.StaleWhileRevalidate] immediately while refreshing in the background.
 * @property maxEntries Maximum number of cached HTML documents kept in LRU memory (`0` disables caching).
 */
data class SsrCachePolicy(
    val maxAgeSeconds: Long = 60L,
    val staleWhileRevalidateSeconds: Long = 300L,
    val maxEntries: Int = 512,
) {
    init {
        require(maxAgeSeconds >= 0L) {
            "maxAgeSeconds must be non-negative, got $maxAgeSeconds"
        }
        require(staleWhileRevalidateSeconds >= 0L) {
            "staleWhileRevalidateSeconds must be non-negative, got $staleWhileRevalidateSeconds"
        }
        require(maxEntries >= 0) {
            "maxEntries must be non-negative, got $maxEntries"
        }
    }

    /** True when entries can be stored and reused under this policy. */
    val isCachingEnabled: Boolean
        get() = maxEntries > 0 && (maxAgeSeconds > 0L || staleWhileRevalidateSeconds > 0L)

    /** Formats the corresponding HTTP `Cache-Control` header directive. */
    fun toCacheControlHeader(): String {
        if (!isCachingEnabled) return "no-store"
        return if (staleWhileRevalidateSeconds > 0L) {
            "public, max-age=$maxAgeSeconds, stale-while-revalidate=$staleWhileRevalidateSeconds"
        } else {
            "public, max-age=$maxAgeSeconds"
        }
    }
}

/**
 * Matched route parameters passed into [SsrRouteDefinition.metadata] and [SsrRouteDefinition.content].
 *
 * @property path Normalized matched request path.
 * @property pathParams Parameter values extracted from template segments (for example, `id` from `/posts/{id}`).
 * @property queryParams Query parameters from the incoming [SsrRequest].
 */
data class SsrRouteParams(
    val path: String,
    val pathParams: Map<String, String> = emptyMap(),
    val queryParams: Map<String, String> = emptyMap(),
)

/**
 * Declares an SSR route matching either a static path (`/about`) or a parameterized template
 * (`/posts/{id}`, `/docs/{section}/{slug}`).
 *
 * @property pattern Absolute route template starting with `/`.
 * @property metadata Builds [PageMetadata] for a matched request's [SsrRouteParams].
 * @property content Root composable rendered headlessly for the matched request.
 * @property cachePolicy Optional per-route cache policy override; defaults to the engine's policy.
 */
class SsrRouteDefinition(
    val pattern: String,
    val metadata: (SsrRouteParams) -> PageMetadata,
    val content: @Composable (SsrRouteParams) -> Unit,
    val cachePolicy: SsrCachePolicy? = null,
) {
    private val segments: List<RouteSegment>
    internal val staticSegmentCount: Int

    init {
        require(pattern.startsWith("/")) {
            "SsrRouteDefinition pattern must start with '/': '$pattern'"
        }
        val rawSegments = pattern.split('/').filter { it.isNotEmpty() }
        val seenParamNames = HashSet<String>()
        var staticCount = 0
        segments = rawSegments.map { raw ->
            if (raw.startsWith("{") || raw.endsWith("}")) {
                require(raw.startsWith("{") && raw.endsWith("}") && raw.length > 2) {
                    "Invalid route parameter segment '$raw' in pattern '$pattern'"
                }
                val name = raw.substring(1, raw.length - 1)
                require(name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }) {
                    "Invalid route parameter name '$name' in pattern '$pattern'"
                }
                require(seenParamNames.add(name)) {
                    "Duplicate route parameter '$name' in pattern '$pattern'"
                }
                RouteSegment.Parameter(name)
            } else {
                staticCount++
                RouteSegment.Literal(raw)
            }
        }
        staticSegmentCount = staticCount
    }

    /**
     * Attempts to match [normalizedPath] against this route's template segments.
     */
    internal fun match(
        normalizedPath: String,
        queryParams: Map<String, String>,
    ): SsrRouteParams? {
        val pathSegments = normalizedPath.split('/').filter { it.isNotEmpty() }
        if (pathSegments.size != segments.size) return null

        val extractedParams = LinkedHashMap<String, String>()
        for (index in segments.indices) {
            when (val segment = segments[index]) {
                is RouteSegment.Literal -> {
                    if (pathSegments[index] != segment.value) return null
                }

                is RouteSegment.Parameter -> {
                    extractedParams[segment.name] = pathSegments[index]
                }
            }
        }

        return SsrRouteParams(
            path = normalizedPath,
            pathParams = extractedParams,
            queryParams = queryParams,
        )
    }

    private sealed interface RouteSegment {
        data class Literal(val value: String) : RouteSegment
        data class Parameter(val name: String) : RouteSegment
    }
}

/**
 * Pure-JVM, framework-agnostic Server-Side Rendering (SSR) engine for Compose Semantic Web.
 *
 * Features:
 * - Static and parameterized route matching (`/about`, `/posts/{id}`, `/docs/{section}/{slug}`).
 * - Suspense-style headless async capture via [HeadlessSemanticComposition.captureSuspended].
 * - Automatic critical CSS inlining (`HtmlRenderOptions.includeCriticalCss = true`).
 * - Deterministic strong SHA-256 `ETag` generation and conditional `304 Not Modified` responses.
 * - Bounded concurrent headless renders via [Semaphore].
 * - In-memory LRU caching with `max-age` and background `stale-while-revalidate` (with per-key
 *   in-flight deduplication to prevent thundering herds).
 * - Injectable [clockMillis] for deterministic TTL and SWR testing.
 *
 * @param routes Route definitions served by this engine.
 * @param options Base [HtmlRenderOptions]; `includeCriticalCss` is always forced to `true`.
 * @param cachePolicy Default cache policy for routes without a route-specific override.
 * @param maxConcurrency Maximum number of concurrent headless Compose renders allowed.
 * @param renderTimeoutMillis Per-render timeout passed to [HeadlessSemanticComposition.captureSuspended].
 * @param composition Headless composition host used to render routes.
 * @param clockMillis Time source in epoch milliseconds (injectable for deterministic tests).
 * @param revalidationScope Optional [CoroutineScope] for background stale-while-revalidate tasks.
 *   When `null`, the engine creates an internal scope and cancels it in [close].
 */
class SemanticSsrEngine(
    routes: List<SsrRouteDefinition>,
    options: HtmlRenderOptions = HtmlRenderOptions(),
    private val cachePolicy: SsrCachePolicy = SsrCachePolicy(),
    maxConcurrency: Int = DEFAULT_MAX_CONCURRENCY,
    private val renderTimeoutMillis: Long = DEFAULT_RENDER_TIMEOUT_MILLIS,
    private val composition: HeadlessSemanticComposition = HeadlessSemanticComposition(),
    private val clockMillis: () -> Long = System::currentTimeMillis,
    revalidationScope: CoroutineScope? = null,
) : AutoCloseable {
    private val orderedRoutes: List<SsrRouteDefinition>
    private val renderer: SemanticHtmlRenderer = SemanticHtmlRenderer(
        options.copy(includeCriticalCss = true),
    )
    private val renderSemaphore: Semaphore
    private val ownsRevalidationScope: Boolean = revalidationScope == null
    private val backgroundScope: CoroutineScope =
        revalidationScope ?: CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val cacheLock = Any()
    private val cache = LinkedHashMap<String, CacheEntry>(16, 0.75f, true)
    private val inFlightRevalidations = ConcurrentHashMap<String, Job>()

    init {
        require(maxConcurrency >= 1) {
            "maxConcurrency must be at least 1, got $maxConcurrency"
        }
        require(renderTimeoutMillis > 0L) {
            "renderTimeoutMillis must be positive, got $renderTimeoutMillis"
        }
        renderSemaphore = Semaphore(maxConcurrency)
        // Prefer routes with more static segments while preserving registration order for ties.
        orderedRoutes = routes
            .withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<SsrRouteDefinition>> { it.value.staticSegmentCount }
                    .thenBy { it.index },
            )
            .map { it.value }
    }

    /**
     * Handles an incoming [SsrRequest], returning a rendered (or cached / `304` / `404`) [SsrResponse].
     */
    suspend fun handle(request: SsrRequest): SsrResponse {
        val normalizedPath = normalizePath(request.path)
        val matched = matchRoute(normalizedPath, request.queryParams)
            ?: return buildNotFoundResponse(normalizedPath)

        val (route, params) = matched
        val policy = route.cachePolicy ?: cachePolicy

        if (!policy.isCachingEnabled) {
            val rendered = renderEntry(route, params)
            return buildResponse(
                entry = rendered,
                cacheStatus = SsrCacheStatus.Bypass,
                policy = policy,
                ifNoneMatch = request.ifNoneMatch,
            )
        }

        val cacheKey = buildCacheKey(normalizedPath, request.queryParams)
        val cached = getCacheEntry(cacheKey)
        if (cached != null) {
            val now = clockMillis()
            val ageMillis = (now - cached.renderedAtMillis).coerceAtLeast(0L)
            val maxAgeMillis = policy.maxAgeSeconds * 1_000L
            val staleWindowMillis = (policy.maxAgeSeconds + policy.staleWhileRevalidateSeconds) * 1_000L

            if (ageMillis < maxAgeMillis) {
                return buildResponse(
                    entry = cached,
                    cacheStatus = SsrCacheStatus.Hit,
                    policy = policy,
                    ifNoneMatch = request.ifNoneMatch,
                )
            }

            if (ageMillis < staleWindowMillis) {
                triggerBackgroundRevalidation(cacheKey, route, params, policy)
                return buildResponse(
                    entry = cached,
                    cacheStatus = SsrCacheStatus.StaleWhileRevalidate,
                    policy = policy,
                    ifNoneMatch = request.ifNoneMatch,
                )
            }
        }

        val fresh = renderEntry(route, params)
        putCacheEntry(cacheKey, fresh, policy)
        return buildResponse(
            entry = fresh,
            cacheStatus = SsrCacheStatus.Miss,
            policy = policy,
            ifNoneMatch = request.ifNoneMatch,
        )
    }

    /**
     * Suspends until all currently scheduled background stale-while-revalidate tasks finish.
     */
    suspend fun awaitRevalidations() {
        while (true) {
            val jobs = inFlightRevalidations.values.toList()
            if (jobs.isEmpty()) break
            for (job in jobs) {
                job.join()
            }
        }
    }

    /**
     * Removes a single cached entry for [path] and [queryParams].
     */
    fun invalidate(path: String, queryParams: Map<String, String> = emptyMap()) {
        val key = buildCacheKey(normalizePath(path), queryParams)
        synchronized(cacheLock) {
            cache.remove(key)
        }
    }

    /**
     * Clears all cached SSR responses.
     */
    fun clearCache() {
        synchronized(cacheLock) {
            cache.clear()
        }
    }

    /**
     * Cancels internal background revalidation tasks when the engine owns its [CoroutineScope].
     */
    override fun close() {
        if (ownsRevalidationScope) {
            backgroundScope.cancel()
        }
    }

    private fun matchRoute(
        normalizedPath: String,
        queryParams: Map<String, String>,
    ): Pair<SsrRouteDefinition, SsrRouteParams>? {
        for (route in orderedRoutes) {
            val params = route.match(normalizedPath, queryParams)
            if (params != null) {
                return route to params
            }
        }
        return null
    }

    private suspend fun renderEntry(
        route: SsrRouteDefinition,
        params: SsrRouteParams,
    ): CacheEntry = renderSemaphore.withPermit {
        val metadata = route.metadata(params)
        val tree = composition.captureSuspended(timeoutMillis = renderTimeoutMillis) {
            route.content(params)
        }
        val html = renderer.render(tree, metadata)
        val etag = computeSha256Etag(html)
        CacheEntry(
            html = html,
            etag = etag,
            renderedAtMillis = clockMillis(),
        )
    }

    private fun triggerBackgroundRevalidation(
        cacheKey: String,
        route: SsrRouteDefinition,
        params: SsrRouteParams,
        policy: SsrCachePolicy,
    ) {
        var jobToStart: Job? = null
        inFlightRevalidations.compute(cacheKey) { _, existing ->
            if (existing != null && !existing.isCompleted && !existing.isCancelled) {
                existing
            } else {
                val created = backgroundScope.launch(start = CoroutineStart.LAZY) {
                    try {
                        val refreshed = renderEntry(route, params)
                        putCacheEntry(cacheKey, refreshed, policy)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        // Preserve the stale entry if a background refresh fails.
                    } finally {
                        inFlightRevalidations.remove(cacheKey, coroutineContext[Job])
                    }
                }
                jobToStart = created
                created
            }
        }
        jobToStart?.start()
    }

    private fun getCacheEntry(cacheKey: String): CacheEntry? = synchronized(cacheLock) {
        cache[cacheKey]
    }

    private fun putCacheEntry(cacheKey: String, entry: CacheEntry, policy: SsrCachePolicy) {
        val capacity = if (cachePolicy.maxEntries > 0) {
            minOf(cachePolicy.maxEntries, policy.maxEntries)
        } else {
            policy.maxEntries
        }
        if (capacity <= 0) return

        synchronized(cacheLock) {
            cache[cacheKey] = entry
            while (cache.size > capacity) {
                val eldestKey = cache.keys.firstOrNull() ?: break
                cache.remove(eldestKey)
            }
        }
    }

    private fun buildResponse(
        entry: CacheEntry,
        cacheStatus: SsrCacheStatus,
        policy: SsrCachePolicy,
        ifNoneMatch: String?,
    ): SsrResponse {
        val notModified = matchesIfNoneMatch(ifNoneMatch, entry.etag)
        val headers = linkedMapOf<String, String>()
        if (!notModified) {
            headers["Content-Type"] = CONTENT_TYPE_HTML
        }
        headers["ETag"] = entry.etag
        headers["Cache-Control"] = policy.toCacheControlHeader()
        headers["X-Semantic-Cache"] = cacheStatusHeaderValue(cacheStatus)

        return SsrResponse(
            status = if (notModified) 304 else 200,
            html = if (notModified) "" else entry.html,
            etag = entry.etag,
            headers = headers,
            cacheStatus = cacheStatus,
        )
    }

    private fun buildNotFoundResponse(normalizedPath: String): SsrResponse {
        val safePath = escapeMinimalHtml(normalizedPath)
        val html = buildString {
            append("<!DOCTYPE html>\n")
            append("<html lang=\"en\">\n")
            append("<head>\n")
            append("  <meta charset=\"utf-8\">\n")
            append("  <title>404 Not Found</title>\n")
            append("</head>\n")
            append("<body>\n")
            append("  <main>\n")
            append("    <h1>404 Not Found</h1>\n")
            append("    <p>No route matched ")
            append(safePath)
            append("</p>\n")
            append("  </main>\n")
            append("</body>\n")
            append("</html>\n")
        }
        val etag = computeSha256Etag(html)
        val headers = linkedMapOf(
            "Content-Type" to CONTENT_TYPE_HTML,
            "ETag" to etag,
            "Cache-Control" to "no-store",
            "X-Semantic-Cache" to cacheStatusHeaderValue(SsrCacheStatus.Bypass),
        )
        return SsrResponse(
            status = 404,
            html = html,
            etag = etag,
            headers = headers,
            cacheStatus = SsrCacheStatus.Bypass,
        )
    }

    private data class CacheEntry(
        val html: String,
        val etag: String,
        val renderedAtMillis: Long,
    )

    companion object {
        private const val DEFAULT_MAX_CONCURRENCY = 4
        private const val DEFAULT_RENDER_TIMEOUT_MILLIS = 5_000L
        private const val CONTENT_TYPE_HTML = "text/html; charset=utf-8"
        private const val HEX_CHARS = "0123456789abcdef"

        internal fun computeSha256Etag(html: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(html.toByteArray(StandardCharsets.UTF_8))
            val hex = buildString(digest.size * 2) {
                for (byte in digest) {
                    val value = byte.toInt() and 0xFF
                    append(HEX_CHARS[value ushr 4])
                    append(HEX_CHARS[value and 0x0F])
                }
            }
            return "\"$hex\""
        }

        private fun normalizePath(rawPath: String): String {
            val trimmed = rawPath.trim()
            if (trimmed.isEmpty() || trimmed == "/") return "/"
            val withLeading = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
            val collapsed = withLeading.trimEnd('/')
            return collapsed.ifEmpty { "/" }
        }

        private fun buildCacheKey(
            normalizedPath: String,
            queryParams: Map<String, String>,
        ): String {
            if (queryParams.isEmpty()) return normalizedPath
            return buildString {
                append(normalizedPath)
                append('?')
                val sortedKeys = queryParams.keys.sorted()
                sortedKeys.forEachIndexed { index, key ->
                    if (index > 0) append('&')
                    append(key.length)
                    append(':')
                    append(key)
                    append('=')
                    val value = queryParams[key].orEmpty()
                    append(value.length)
                    append(':')
                    append(value)
                }
            }
        }

        private fun matchesIfNoneMatch(ifNoneMatch: String?, etag: String): Boolean {
            if (ifNoneMatch.isNullOrBlank()) return false
            val trimmed = ifNoneMatch.trim()
            if (trimmed == "*" || trimmed == etag) return true
            val normalizedTarget = stripWeakPrefix(etag)
            return trimmed.split(',').any { candidate ->
                val token = candidate.trim()
                token == "*" || stripWeakPrefix(token) == normalizedTarget
            }
        }

        private fun stripWeakPrefix(tag: String): String =
            if (tag.startsWith("W/") || tag.startsWith("w/")) tag.substring(2) else tag

        private fun cacheStatusHeaderValue(status: SsrCacheStatus): String = when (status) {
            SsrCacheStatus.Miss -> "MISS"
            SsrCacheStatus.Hit -> "HIT"
            SsrCacheStatus.StaleWhileRevalidate -> "STALE"
            SsrCacheStatus.Bypass -> "BYPASS"
        }

        private fun escapeMinimalHtml(raw: String): String = buildString(raw.length) {
            for (ch in raw) {
                when (ch) {
                    '&' -> append("&amp;")
                    '<' -> append("&lt;")
                    '>' -> append("&gt;")
                    '"' -> append("&quot;")
                    '\'' -> append("&#39;")
                    else -> append(ch)
                }
            }
        }
    }
}
