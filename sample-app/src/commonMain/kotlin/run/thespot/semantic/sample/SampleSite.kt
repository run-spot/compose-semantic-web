package run.thespot.semantic.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.JsonLd
import run.thespot.semantic.core.OpenGraphType
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.TwitterCard
import run.thespot.semantic.core.TwitterCardType
import run.thespot.semantic.dom.CanvasIsland
import run.thespot.semantic.dom.ui.Alignment
import run.thespot.semantic.dom.ui.Arrangement
import run.thespot.semantic.dom.ui.Button
import run.thespot.semantic.dom.ui.Footer
import run.thespot.semantic.dom.ui.Heading
import run.thespot.semantic.dom.ui.Link
import run.thespot.semantic.dom.ui.ListItem
import run.thespot.semantic.dom.ui.Main
import run.thespot.semantic.dom.ui.Modifier
import run.thespot.semantic.dom.ui.Nav
import run.thespot.semantic.dom.ui.PageContainer
import run.thespot.semantic.dom.ui.RoundedCornerShape
import run.thespot.semantic.dom.ui.Row
import run.thespot.semantic.dom.ui.Surface
import run.thespot.semantic.dom.ui.Text
import run.thespot.semantic.dom.ui.TextField
import run.thespot.semantic.dom.ui.UnorderedList
import run.thespot.semantic.dom.ui.alignSelfStart
import run.thespot.semantic.dom.ui.background
import run.thespot.semantic.dom.ui.border
import run.thespot.semantic.dom.ui.height
import run.thespot.semantic.dom.ui.semantics
import run.thespot.semantic.dom.ui.widthIn

/**
 * Multi-route DOM-first Compose sample application authored with standard Compose UI syntax
 * (`Column`, `Row`, `Surface`, `Text`, `Button`, `TextField`, `Modifier.padding(16.dp)`) and
 * **zero hand-written CSS strings**.
 *
 * The exact same `@Composable` code drives Skia-free JVM static site generation (`DomSsrRenderer`
 * via `:semantic-gradle-plugin`) and in-place Wasm DOM hydration (`hydrateDomApp`) with zero Skiko
 * runtime overhead, automatic `:hover`/`:focus` CSS extraction, live DevTools CSS editing, and
 * `CanvasIsland` hybrid widgets.
 */
object SampleSite {
    /** Published base URL, generated from the `semanticBaseUrl` Gradle property. */
    const val BASE_URL: String = SampleSiteConfig.BASE_URL

    /** Module script emitted by `wasmJsBrowserProductionWebpack`, served from the site path. */
    val SCRIPT_SRC: String = "${SampleSiteConfig.BASE_PATH}/sample-app.js"

    private const val SITE_NAME: String = "Compose Semantic Web"
    private const val PUBLISHED_DATE: String = "2026-12-03"
    private const val TWITTER_SITE: String = "@composesemantic"

    private val homeRoute: SemanticRoute = SemanticRoute(
        path = "/",
        metadata = PageMetadata(
            title = "Compose Semantic Web",
            description = "DOM-first Compose for Web with standard Compose syntax, zero CSS strings, instant SSR, and Canvas islands.",
            ogType = OpenGraphType.Website,
            ogImage = "$BASE_URL/og-home.png",
            ogSiteName = SITE_NAME,
            twitter = TwitterCard(
                card = TwitterCardType.SummaryLargeImage,
                image = "$BASE_URL/og-home.png",
                site = TWITTER_SITE,
            ),
            structuredData = listOf(
                JsonLd.WebSite(
                    name = SITE_NAME,
                    url = "$BASE_URL/",
                    description = "DOM-first Compose for Web with standard Compose syntax, zero CSS strings, instant SSR, and Canvas islands.",
                    inLanguage = "en",
                ),
            ),
        ),
        content = { HomePage() },
    )

    private val dashboardRoute: SemanticRoute = SemanticRoute(
        path = "/dashboard",
        metadata = PageMetadata(
            title = "Dashboard — Compose Semantic Web",
            description = "Interactive DOM-first Compose operations dashboard with live filtering, sorting, tabs, validated modal forms, and CanvasIsland charts.",
            ogType = OpenGraphType.Website,
            ogImage = "$BASE_URL/og-dashboard.png",
            ogSiteName = SITE_NAME,
            twitter = TwitterCard(
                card = TwitterCardType.SummaryLargeImage,
                image = "$BASE_URL/og-dashboard.png",
                site = TWITTER_SITE,
            ),
            structuredData = listOf(
                JsonLd.WebPage(
                    name = "Dashboard — Compose Semantic Web",
                    url = "$BASE_URL/dashboard",
                    description = "Interactive DOM-first Compose operations dashboard with live filtering, sorting, tabs, validated modal forms, and CanvasIsland charts.",
                    inLanguage = "en",
                    isPartOf = "$BASE_URL/",
                ),
                JsonLd.BreadcrumbList(
                    items = listOf(
                        JsonLd.BreadcrumbItem(name = "Home", url = "$BASE_URL/"),
                        JsonLd.BreadcrumbItem(name = "Dashboard", url = "$BASE_URL/dashboard"),
                    ),
                ),
            ),
        ),
        content = { DashboardPage() },
    )

    private val aboutRoute: SemanticRoute = SemanticRoute(
        path = "/about",
        metadata = PageMetadata(
            title = "About — Compose Semantic Web",
            description = "How DOM-first Compose Semantic Web renders real HTML directly from Compose Runtime without Skiko overhead.",
            ogType = OpenGraphType.Website,
            ogImage = "$BASE_URL/og-about.png",
            ogSiteName = SITE_NAME,
            twitter = TwitterCard(
                card = TwitterCardType.SummaryLargeImage,
                image = "$BASE_URL/og-about.png",
                site = TWITTER_SITE,
            ),
            structuredData = listOf(
                JsonLd.WebPage(
                    name = "About — Compose Semantic Web",
                    url = "$BASE_URL/about",
                    description = "How DOM-first Compose Semantic Web renders real HTML directly from Compose Runtime without Skiko overhead.",
                    inLanguage = "en",
                    isPartOf = "$BASE_URL/",
                ),
                JsonLd.BreadcrumbList(
                    items = listOf(
                        JsonLd.BreadcrumbItem(name = "Home", url = "$BASE_URL/"),
                        JsonLd.BreadcrumbItem(name = "About", url = "$BASE_URL/about"),
                    ),
                ),
            ),
        ),
        content = { AboutPage() },
    )

    private val guidesRoute: SemanticRoute = SemanticRoute(
        path = "/guides",
        metadata = PageMetadata(
            title = "Guides — Compose Semantic Web",
            description = "Practical guides for Skia-free DOM SSR, SEO metadata, Wasm hydration, and Canvas islands.",
            ogType = OpenGraphType.Article,
            ogImage = "$BASE_URL/og-guides.png",
            ogSiteName = SITE_NAME,
            twitter = TwitterCard(
                card = TwitterCardType.SummaryLargeImage,
                image = "$BASE_URL/og-guides.png",
                site = TWITTER_SITE,
            ),
            structuredData = listOf(
                JsonLd.Article(
                    headline = "Guides — Compose Semantic Web",
                    url = "$BASE_URL/guides",
                    description = "Practical guides for Skia-free DOM SSR, SEO metadata, Wasm hydration, and Canvas islands.",
                    datePublished = PUBLISHED_DATE,
                    dateModified = PUBLISHED_DATE,
                    authorName = "Compose Semantic Web Contributors",
                    image = "$BASE_URL/og-guides.png",
                ),
                JsonLd.BreadcrumbList(
                    items = listOf(
                        JsonLd.BreadcrumbItem(name = "Home", url = "$BASE_URL/"),
                        JsonLd.BreadcrumbItem(name = "Guides", url = "$BASE_URL/guides"),
                    ),
                ),
            ),
        ),
        content = { GuidesPage() },
    )

    /** Ordered routes rendered at build time and routed in the Wasm app. */
    val routes: List<SemanticRoute> = listOf(homeRoute, dashboardRoute, aboutRoute, guidesRoute)
}

internal object AppColors {
    val PageBackground = Color(0xFFF8FAFC)
    val CardBackground = Color.White
    val CardBorder = Color(0xFFE2E8F0)
    val Primary = Color(0xFF2563EB)
    val PrimaryHover = Color(0xFF1D4ED8)
    val PrimarySoft = Color(0xFFEFF6FF)
    val PrimarySoftHover = Color(0xFFDBEAFE)
    val TextPrimary = Color(0xFF0F172A)
    val TextSecondary = Color(0xFF475569)
    val TextMuted = Color(0xFF64748B)
    val SurfaceMuted = Color(0xFFF1F5F9)
    val Danger = Color(0xFFDC2626)
    val DangerBorder = Color(0xFFFECACA)
    val DangerSoft = Color(0xFFFEF2F2)
    val Green = Color(0xFF10B981)
    val GreenBg = Color(0xFFDCFCE7)
    val GreenText = Color(0xFF166534)
    val Amber = Color(0xFFF59E0B)
    val AmberBg = Color(0xFFFEF3C7)
    val AmberText = Color(0xFF92400E)
    val RedBg = Color(0xFFFEE2E2)
    val RedText = Color(0xFF991B1B)
    val Purple = Color(0xFF7C3AED)
}

/**
 * Interactive root composable for the Wasm browser entry point that switches between the sample
 * routes based on [externalPath] (or internal state when uncontrolled) and navigation link clicks.
 */
@Composable
fun SampleApp(
    initialPath: String = "/",
    externalPath: String? = null,
    onRouteChanged: (String) -> Unit = {},
    onCanvasRender: ((canvas: Any, clicks: Int) -> Unit)? = null,
    onDashboardChartRender: ((canvas: Any, snapshot: DashboardChartSnapshot) -> Unit)? = null,
) {
    var internalPath by remember(initialPath) { mutableStateOf(normalizeRoutePath(initialPath)) }
    val activePath = externalPath?.let(::normalizeRoutePath) ?: internalPath
    val navigate: (String) -> Unit = { target ->
        val normalized = normalizeRoutePath(target)
        internalPath = normalized
        onRouteChanged(normalized)
    }
    when (activePath) {
        "/dashboard" -> DashboardPage(
            onNavigate = navigate,
            onDashboardChartRender = onDashboardChartRender,
        )
        "/about" -> AboutPage(onNavigate = navigate)
        "/guides" -> GuidesPage(onNavigate = navigate)
        else -> HomePage(onNavigate = navigate, onCanvasRender = onCanvasRender)
    }
}

/**
 * Shared page chrome emitting a semantic `<header>` (with the route's single `<h1>` and primary
 * `<nav>`), `<main>`, and `<footer>`, styled purely with Compose parameters and zero CSS strings.
 */
@Composable
fun SiteChrome(
    currentPath: String,
    heading: String,
    onNavigate: (String) -> Unit = {},
    content: @Composable () -> Unit,
) {
    PageContainer(maxWidth = 980.dp, horizontalPadding = 24.dp, verticalPadding = 32.dp, verticalSpacing = 24.dp) {
        Surface(
            tag = HtmlTag.Header,
            verticalSpacing = 16.dp,
            contentPadding = 24.dp,
        ) {
            Heading(level = 1, text = heading)
            Nav(contentDescription = "Primary", horizontalSpacing = 12.dp) {
                NavLink(label = "Home", path = "/", currentPath = currentPath, onNavigate = onNavigate)
                NavLink(label = "Dashboard", path = "/dashboard", currentPath = currentPath, onNavigate = onNavigate)
                NavLink(label = "About", path = "/about", currentPath = currentPath, onNavigate = onNavigate)
                NavLink(label = "Guides", path = "/guides", currentPath = currentPath, onNavigate = onNavigate)
            }
        }
        Main(verticalSpacing = 20.dp) {
            content()
        }
        Footer {
            Text(
                text = "Built with Compose Runtime and compose-semantic-web (zero-CSS DOM-first UI kit).",
                color = AppColors.TextSecondary,
                fontSize = 15.sp,
                lineHeight = 22.sp,
            )
        }
    }
}

@Composable
private fun NavLink(
    label: String,
    path: String,
    currentPath: String,
    onNavigate: (String) -> Unit,
) {
    val isCurrent = currentPath == path
    Link(
        href = SampleSiteLinks.href(path),
        text = label,
        onClick = { onNavigate(path) },
        containerColor = if (isCurrent) AppColors.Primary else AppColors.PrimarySoft,
        contentColor = if (isCurrent) Color.White else AppColors.Primary,
        hoverContainerColor = if (isCurrent) AppColors.PrimaryHover else AppColors.PrimarySoftHover,
        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
        isCurrent = isCurrent,
    )
}

/** Home page (`/`) content written in standard Compose syntax with zero raw CSS. */
@Composable
fun HomePage(
    onNavigate: (String) -> Unit = {},
    onCanvasRender: ((canvas: Any, clicks: Int) -> Unit)? = null,
) {
    var clicks by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    var mountedCanvas by remember { mutableStateOf<Any?>(null) }

    val currentClicks = clicks
    val activeCanvas = mountedCanvas
    SideEffect {
        if (activeCanvas != null && onCanvasRender != null) {
            onCanvasRender(activeCanvas, currentClicks)
        }
    }

    SiteChrome(
        currentPath = "/",
        heading = "Compose Semantic Web",
        onNavigate = onNavigate,
    ) {
        Text(
            text = "Standard Compose syntax (`Column`, `Row`, `Surface`, `Text`, `Button`, `Modifier.padding(16.dp)`) rendered directly to semantic HTML5 — zero hand-written CSS and zero Skiko Wasm.",
            lineHeight = 22.sp,
        )
        Surface(
            tag = HtmlTag.Section,
            modifier = Modifier.semantics(contentDescription = "Features"),
        ) {
            Heading(level = 2, text = "Key capabilities")
            UnorderedList(verticalSpacing = 8.dp) {
                val items = listOf(
                    "Write familiar Compose UI with Dp, Sp, Color, FontWeight, Arrangement, and automatic :hover/:focus extraction",
                    "Zero flash and zero layout shift: 0ms SSR markup is reused in place on Wasm hydration",
                    "No 8 MB Skiko Wasm boot cost; native DevTools CSS editing, text selection, zoom, and CJK IME",
                    "Built-in sitemap.xml, robots.txt, Open Graph, Twitter Card, JSON-LD, and CanvasIsland escape hatches",
                )
                for (item in items) {
                    ListItem(text = "• $item")
                }
            }
        }
        Surface(
            tag = HtmlTag.Section,
            modifier = Modifier.semantics(contentDescription = "Live interactive demo"),
        ) {
            Heading(level = 2, text = "Live reactive state, IME input & Canvas island")
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                wrap = true,
            ) {
                Button(
                    text = "Increment count ($clicks)",
                    onClick = { clicks++ },
                    hoverContainerColor = AppColors.PrimaryHover,
                    modifier = Modifier.semantics(key = "counter-btn").alignSelfStart(),
                )
                Button(
                    text = "Open Operations Dashboard →",
                    onClick = { onNavigate("/dashboard") },
                    containerColor = AppColors.PrimarySoft,
                    contentColor = AppColors.Primary,
                    hoverContainerColor = AppColors.PrimarySoftHover,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics(key = "cta-dashboard"),
                )
            }
            TextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "Type Korean/English (native IME-safe DOM input)...",
                contentDescription = "Interactive IME demo input",
                modifier = Modifier.semantics(key = "ime-demo-input"),
            )
            if (note.isNotEmpty()) {
                Text(
                    text = "Synced Compose state: $note",
                    lineHeight = 22.sp,
                    modifier = Modifier.semantics(key = "ime-echo"),
                )
            }
            CanvasIsland(
                islandId = "click-sparkline",
                widthPx = 560,
                heightPx = 112,
                fallbackText = "Interactive Canvas island showing click count ($clicks)",
                modifier = Modifier
                    .semantics(key = "sparkline-canvas", contentDescription = "Reactive click sparkline canvas island")
                    .fillMaxWidth()
                    .widthIn(max = 560.dp)
                    .height(112.dp)
                    .background(AppColors.PageBackground, RoundedCornerShape(12.dp))
                    .border(1.dp, AppColors.CardBorder, RoundedCornerShape(12.dp))
                    .style("display", "block"),
                onMount = { canvas ->
                    mountedCanvas = canvas
                    onCanvasRender?.invoke(canvas, clicks)
                },
            )
        }
        Surface(
            tag = HtmlTag.Section,
            modifier = Modifier.semantics(contentDescription = "Workflow"),
        ) {
            Heading(level = 2, text = "One Compose source of truth")
            Text(
                text = "Write declarative Kotlin @Composable UI once without authoring CSS: JVM renders static HTML at build time and Wasm hydrates the exact same DOM nodes with fine-grained patches.",
                lineHeight = 22.sp,
            )
        }
    }
}

/** About page (`/about`) content. */
@Composable
fun AboutPage(onNavigate: (String) -> Unit = {}) {
    SiteChrome(
        currentPath = "/about",
        heading = "About Compose Semantic Web",
        onNavigate = onNavigate,
    ) {
        Text(
            text = "Traditional Compose for Web paints everything onto a Skia canvas, separating the UI from browser CSS, DevTools, crawlers, and native input.",
            lineHeight = 22.sp,
        )
        Text(
            text = "With :semantic-dom-renderer's Compose UI kit, familiar Compose primitives drive real semantic HTML5 elements directly on both JVM SSR and WasmJS hydration — with zero hand-written CSS and zero Skiko overhead.",
            lineHeight = 22.sp,
        )
        Surface(tag = HtmlTag.Article) {
            Heading(level = 2, text = "Design principles")
            Text(
                text = "Every build produces byte-identical output, escapes all text and structured data, sanitizes URLs and CSS declarations, and hydrates existing SSR nodes in place without rebuilding the DOM.",
                lineHeight = 22.sp,
            )
        }
    }
}

/** Guides page (`/guides`) content. */
@Composable
fun GuidesPage(onNavigate: (String) -> Unit = {}) {
    SiteChrome(
        currentPath = "/guides",
        heading = "Guides",
        onNavigate = onNavigate,
    ) {
        Surface(tag = HtmlTag.Article) {
            Heading(level = 2, text = "Static site generation")
            Heading(level = 3, text = "Configuring the Gradle plugin")
            Text(
                text = "Implement DomSiteProvider on your JVM target and point semanticWeb.generatorMainClass at run.thespot.semantic.dom.ssr.DomSiteCli.",
                lineHeight = 22.sp,
            )
            UnorderedList(verticalSpacing = 6.dp) {
                ListItem(text = "• Generates per-route index.html files with canonical, Open Graph, and JSON-LD metadata")
                ListItem(text = "• Emits sitemap.xml and robots.txt alongside rendered pages with zero Skiko dependency")
            }
        }
        Surface(tag = HtmlTag.Article) {
            Heading(level = 2, text = "Zero-CSS Compose UI kit & Canvas islands")
            Heading(level = 3, text = "Authoring with run.thespot.semantic.dom.ui")
            Text(
                text = "Compose pages using Column, Row, Grid, Surface, Text, Heading, Button, TextField, DataTable, and ModalDialog while preserving first-class HTML5 landmarks and automatic :hover/:focus CSS extraction.",
                lineHeight = 22.sp,
            )
            UnorderedList(verticalSpacing = 6.dp) {
                ListItem(text = "• Zero DOM rebuilds on startup: createdCount == 0 and reusedCount matches SSR")
                ListItem(text = "• Incremental attribute diffing preserves live CSS tweaks made in browser DevTools")
            }
        }
    }
}

internal fun normalizeRoutePath(rawPath: String): String =
    SampleSiteLinks.routePath(rawPath)
