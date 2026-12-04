package run.thespot.semantic.ssg

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticAsyncState
import run.thespot.semantic.core.SemanticStyleHint
import run.thespot.semantic.core.htmlSemantic
import run.thespot.semantic.core.rememberSemanticAsyncState
import run.thespot.semantic.core.walk
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AsyncCaptureAndSsrEngineTest {
    @Test
    fun captureSuspendedAwaitsAsyncAndChainedLoadersUnderRunTest() = runTest {
        val tree = HeadlessSemanticComposition().captureSuspended(timeoutMillis = 2_000L) {
            val userState = rememberSemanticAsyncState(key = "user") {
                delay(50)
                "Ada Lovelace"
            }

            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                when (userState) {
                    is SemanticAsyncState.Loading -> {
                        BasicText("Loading user...", Modifier.htmlSemantic(HtmlTag.P))
                    }

                    is SemanticAsyncState.Error -> {
                        BasicText("Error", Modifier.htmlSemantic(HtmlTag.P))
                    }

                    is SemanticAsyncState.Ready -> {
                        BasicText(userState.value, Modifier.htmlSemantic(HtmlTag.H1))
                        val bioState = rememberSemanticAsyncState(key = "bio-${userState.value}") {
                            delay(50)
                            "Analytical Engine pioneer"
                        }
                        when (bioState) {
                            is SemanticAsyncState.Loading -> {
                                BasicText("Loading bio...", Modifier.htmlSemantic(HtmlTag.P))
                            }

                            is SemanticAsyncState.Error -> {
                                BasicText("Bio error", Modifier.htmlSemantic(HtmlTag.P))
                            }

                            is SemanticAsyncState.Ready -> {
                                BasicText(bioState.value, Modifier.htmlSemantic(HtmlTag.P))
                            }
                        }
                    }
                }
            }
        }

        val texts = tree.walk().mapNotNull { it.spec?.text }.toList()
        assertEquals(listOf("Ada Lovelace", "Analytical Engine pioneer"), texts)
    }

    @Test
    fun captureSuspendedStopsCleanlyWhenAsyncLoaderTimesOut() = runBlocking {
        val neverCompletes = CompletableDeferred<String>()

        val tree = HeadlessSemanticComposition().captureSuspended(timeoutMillis = 60L) {
            val state = rememberSemanticAsyncState(key = "hung") {
                neverCompletes.await()
            }
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                val label = when (state) {
                    is SemanticAsyncState.Loading -> "Still loading"
                    is SemanticAsyncState.Ready -> state.value
                    is SemanticAsyncState.Error -> "Failed"
                }
                BasicText(label, Modifier.htmlSemantic(HtmlTag.P))
            }
        }

        val texts = tree.walk().mapNotNull { it.spec?.text }.toList()
        assertEquals(listOf("Still loading"), texts)
    }

    @Test
    fun ssrEngineMatchesStaticAndParameterizedRoutesWithQueryParamsAndCriticalCss() = runBlocking {
        val routes = listOf(
            SsrRouteDefinition(
                pattern = "/about",
                metadata = { PageMetadata(title = "About") },
                content = {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("About Us", Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
            ),
            SsrRouteDefinition(
                pattern = "/posts/{id}",
                metadata = { params -> PageMetadata(title = "Post ${params.pathParams["id"]}") },
                content = { params ->
                    val id = params.pathParams["id"].orEmpty()
                    val lang = params.queryParams["lang"] ?: "en"
                    val loaded = rememberSemanticAsyncState(key = "$id:$lang") {
                        delay(10)
                        "Post #$id ($lang)"
                    }
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        val title = (loaded as? SemanticAsyncState.Ready)?.value ?: "Loading"
                        BasicText(
                            title,
                            Modifier
                                .size(width = 240.dp, height = 36.dp)
                                .htmlSemantic(
                                    tag = HtmlTag.H1,
                                    style = SemanticStyleHint(fontSizePx = 22f, color = "#111827"),
                                ),
                        )
                    }
                },
            ),
            // Registered after /posts/{id} to confirm static routes take precedence over templates.
            SsrRouteDefinition(
                pattern = "/posts/featured",
                metadata = { PageMetadata(title = "Featured Posts") },
                content = {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("Featured", Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
            ),
            SsrRouteDefinition(
                pattern = "/docs/{section}/{slug}",
                metadata = { params ->
                    PageMetadata(title = "${params.pathParams["section"]} / ${params.pathParams["slug"]}")
                },
                content = { params ->
                    Column(Modifier.htmlSemantic(HtmlTag.Article)) {
                        BasicText(
                            "${params.pathParams["section"]}:${params.pathParams["slug"]}",
                            Modifier.htmlSemantic(HtmlTag.H1),
                        )
                    }
                },
            ),
        )

        SemanticSsrEngine(routes = routes).use { engine ->
            val postResponse = engine.handle(
                SsrRequest(path = "/posts/42", queryParams = mapOf("lang" to "ko")),
            )
            assertEquals(200, postResponse.status)
            assertEquals(SsrCacheStatus.Miss, postResponse.cacheStatus)
            assertTrue(postResponse.etag.startsWith("\"") && postResponse.etag.endsWith("\""))
            assertEquals(66, postResponse.etag.length, "Expected quoted 64-char SHA-256 hex ETag")
            assertEquals("text/html; charset=utf-8", postResponse.headers["Content-Type"])
            assertEquals(postResponse.etag, postResponse.headers["ETag"])
            assertEquals("MISS", postResponse.headers["X-Semantic-Cache"])
            assertTrue(postResponse.html.contains("<title>Post 42</title>"))
            assertTrue(postResponse.html.contains("Post #42 (ko)"))
            assertTrue(
                postResponse.html.contains("""<style id="semantic-critical-css">"""),
                "SSR engine must always include critical CSS",
            )
            assertTrue(postResponse.html.contains("font-size: 22px;"))

            val featuredResponse = engine.handle(SsrRequest(path = "/posts/featured"))
            assertEquals(200, featuredResponse.status)
            assertTrue(featuredResponse.html.contains("Featured"))

            val docsResponse = engine.handle(SsrRequest(path = "/docs/ssg/critical-css"))
            assertEquals(200, docsResponse.status)
            assertTrue(docsResponse.html.contains("<title>ssg / critical-css</title>"))
            assertTrue(docsResponse.html.contains("ssg:critical-css"))

            val notFoundResponse = engine.handle(SsrRequest(path = "/missing/<script>"))
            assertEquals(404, notFoundResponse.status)
            assertEquals(SsrCacheStatus.Bypass, notFoundResponse.cacheStatus)
            assertFalse(notFoundResponse.html.contains("<script>"))
            assertTrue(notFoundResponse.html.contains("&lt;script&gt;"))
        }
    }

    @Test
    fun ssrEngineReturns304NotModifiedWhenIfNoneMatchMatchesEtag() = runBlocking {
        val routes = listOf(
            SsrRouteDefinition(
                pattern = "/about",
                metadata = { PageMetadata(title = "About") },
                content = {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("Static About", Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
            ),
        )

        SemanticSsrEngine(routes = routes).use { engine ->
            val first = engine.handle(SsrRequest(path = "/about"))
            assertEquals(200, first.status)
            assertEquals(SsrCacheStatus.Miss, first.cacheStatus)
            assertTrue(first.html.isNotEmpty())

            val exactMatch = engine.handle(SsrRequest(path = "/about", ifNoneMatch = first.etag))
            assertEquals(304, exactMatch.status)
            assertEquals("", exactMatch.html)
            assertEquals(first.etag, exactMatch.etag)
            assertEquals(SsrCacheStatus.Hit, exactMatch.cacheStatus)

            val weakMatch = engine.handle(SsrRequest(path = "/about", ifNoneMatch = "W/${first.etag}"))
            assertEquals(304, weakMatch.status)
            assertEquals("", weakMatch.html)

            val mismatch = engine.handle(SsrRequest(path = "/about", ifNoneMatch = "\"outdated\""))
            assertEquals(200, mismatch.status)
            assertEquals(first.html, mismatch.html)
            assertEquals(SsrCacheStatus.Hit, mismatch.cacheStatus)
        }
    }

    @Test
    fun ssrEngineHandlesTtlHitStaleWhileRevalidateDeduplicationAndExpiry() = runBlocking {
        var nowMillis = 1_000_000L
        val renderCount = AtomicInteger(0)
        val refreshGate = CompletableDeferred<Unit>()
        val refreshStarted = CompletableDeferred<Unit>()

        val routes = listOf(
            SsrRouteDefinition(
                pattern = "/feed",
                metadata = { PageMetadata(title = "Feed") },
                content = {
                    val version = rememberSemanticAsyncState(key = "feed") {
                        val invocation = renderCount.incrementAndGet()
                        if (invocation == 2) {
                            refreshStarted.complete(Unit)
                            refreshGate.await()
                        }
                        "Feed version $invocation"
                    }
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        val text = (version as? SemanticAsyncState.Ready)?.value ?: "Loading"
                        BasicText(text, Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
            ),
        )

        val policy = SsrCachePolicy(
            maxAgeSeconds = 10L,
            staleWhileRevalidateSeconds = 30L,
            maxEntries = 16,
        )

        SemanticSsrEngine(
            routes = routes,
            cachePolicy = policy,
            clockMillis = { nowMillis },
        ).use { engine ->
            // t = 0s: initial miss renders v1.
            val miss = engine.handle(SsrRequest(path = "/feed"))
            assertEquals(200, miss.status)
            assertEquals(SsrCacheStatus.Miss, miss.cacheStatus)
            assertTrue(miss.html.contains("Feed version 1"))
            assertEquals(1, renderCount.get())

            // t = +5s (< 10s maxAge): cache hit without re-rendering.
            nowMillis += 5_000L
            val hit = engine.handle(SsrRequest(path = "/feed"))
            assertEquals(200, hit.status)
            assertEquals(SsrCacheStatus.Hit, hit.cacheStatus)
            assertEquals(miss.etag, hit.etag)
            assertEquals(1, renderCount.get())

            // t = +15s (>= 10s maxAge, < 40s stale window): SWR serves v1 immediately and deduplicates refreshes.
            nowMillis += 10_000L
            val stale1 = engine.handle(SsrRequest(path = "/feed"))
            refreshStarted.await()
            val stale2 = engine.handle(SsrRequest(path = "/feed"))
            val stale3 = engine.handle(SsrRequest(path = "/feed"))

            assertEquals(SsrCacheStatus.StaleWhileRevalidate, stale1.cacheStatus)
            assertEquals(SsrCacheStatus.StaleWhileRevalidate, stale2.cacheStatus)
            assertEquals(SsrCacheStatus.StaleWhileRevalidate, stale3.cacheStatus)
            assertTrue(stale1.html.contains("Feed version 1"))
            assertTrue(stale2.html.contains("Feed version 1"))
            assertEquals("STALE", stale1.headers["X-Semantic-Cache"])
            assertEquals(2, renderCount.get(), "Concurrent SWR requests must share a single in-flight refresh")

            // Complete background refresh and confirm cache now serves fresh v2.
            refreshGate.complete(Unit)
            engine.awaitRevalidations()

            nowMillis += 1_000L
            val refreshedHit = engine.handle(SsrRequest(path = "/feed"))
            assertEquals(SsrCacheStatus.Hit, refreshedHit.cacheStatus)
            assertTrue(refreshedHit.html.contains("Feed version 2"))
            assertNotEquals(miss.etag, refreshedHit.etag)
            assertEquals(2, renderCount.get())

            // t = +100s (beyond maxAge + staleWhileRevalidate): cache expired -> synchronous miss v3.
            nowMillis += 100_000L
            val expiredMiss = engine.handle(SsrRequest(path = "/feed"))
            assertEquals(SsrCacheStatus.Miss, expiredMiss.cacheStatus)
            assertTrue(expiredMiss.html.contains("Feed version 3"))
            assertEquals(3, renderCount.get())
        }
    }

    @Test
    fun ssrEngineLimitsConcurrentRendersWithSemaphore() = runBlocking {
        val activeRenders = AtomicInteger(0)
        val peakActiveRenders = AtomicInteger(0)

        val routes = listOf(
            SsrRouteDefinition(
                pattern = "/items/{id}",
                metadata = { params -> PageMetadata(title = "Item ${params.pathParams["id"]}") },
                content = { params ->
                    val id = params.pathParams["id"].orEmpty()
                    val state = rememberSemanticAsyncState(key = id) {
                        val concurrent = activeRenders.incrementAndGet()
                        peakActiveRenders.accumulateAndGet(concurrent, ::maxOf)
                        try {
                            delay(35)
                            "Loaded item $id"
                        } finally {
                            activeRenders.decrementAndGet()
                        }
                    }
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        val label = (state as? SemanticAsyncState.Ready)?.value ?: "Loading"
                        BasicText(label, Modifier.htmlSemantic(HtmlTag.P))
                    }
                },
            ),
        )

        SemanticSsrEngine(
            routes = routes,
            maxConcurrency = 2,
            cachePolicy = SsrCachePolicy(maxAgeSeconds = 0L, staleWhileRevalidateSeconds = 0L, maxEntries = 0),
        ).use { engine ->
            val responses = (1..6).map { id ->
                async(Dispatchers.Default) {
                    engine.handle(SsrRequest(path = "/items/$id"))
                }
            }.awaitAll()

            assertEquals(6, responses.size)
            responses.forEachIndexed { index, response ->
                assertEquals(200, response.status)
                assertEquals(SsrCacheStatus.Bypass, response.cacheStatus)
                assertEquals("no-store", response.headers["Cache-Control"])
                assertTrue(response.html.contains("Loaded item ${index + 1}"))
            }
            assertTrue(
                peakActiveRenders.get() in 1..2,
                "Expected peak concurrent renders in 1..2, got ${peakActiveRenders.get()}",
            )
        }
    }

    @Test
    fun ssrEngineEvictsLeastRecentlyUsedEntriesWhenMaxEntriesReached() = runBlocking {
        val routes = listOf(
            SsrRouteDefinition(
                pattern = "/pages/{id}",
                metadata = { params -> PageMetadata(title = "Page ${params.pathParams["id"]}") },
                content = { params ->
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("Page ${params.pathParams["id"]}", Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
            ),
        )

        SemanticSsrEngine(
            routes = routes,
            cachePolicy = SsrCachePolicy(maxAgeSeconds = 60L, staleWhileRevalidateSeconds = 0L, maxEntries = 2),
        ).use { engine ->
            assertEquals(SsrCacheStatus.Miss, engine.handle(SsrRequest("/pages/1")).cacheStatus)
            assertEquals(SsrCacheStatus.Miss, engine.handle(SsrRequest("/pages/2")).cacheStatus)
            // Touch /pages/1 so /pages/2 becomes least-recently-used.
            assertEquals(SsrCacheStatus.Hit, engine.handle(SsrRequest("/pages/1")).cacheStatus)
            // Adding /pages/3 evicts /pages/2.
            assertEquals(SsrCacheStatus.Miss, engine.handle(SsrRequest("/pages/3")).cacheStatus)

            assertEquals(SsrCacheStatus.Hit, engine.handle(SsrRequest("/pages/1")).cacheStatus)
            assertEquals(SsrCacheStatus.Miss, engine.handle(SsrRequest("/pages/2")).cacheStatus)
        }
    }
}
