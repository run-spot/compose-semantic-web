package run.thespot.semantic.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import run.thespot.semantic.core.JsonLd
import run.thespot.semantic.core.OpenGraphType
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.TwitterCard
import run.thespot.semantic.core.TwitterCardType
import run.thespot.semantic.dom.CanvasIsland
import run.thespot.semantic.dom.DomArticle
import run.thespot.semantic.dom.DomButton
import run.thespot.semantic.dom.DomFooter
import run.thespot.semantic.dom.DomHeader
import run.thespot.semantic.dom.DomHeading
import run.thespot.semantic.dom.DomLink
import run.thespot.semantic.dom.DomList
import run.thespot.semantic.dom.DomListItem
import run.thespot.semantic.dom.DomMain
import run.thespot.semantic.dom.DomModifier
import run.thespot.semantic.dom.DomNav
import run.thespot.semantic.dom.DomRow
import run.thespot.semantic.dom.DomSection
import run.thespot.semantic.dom.DomText
import run.thespot.semantic.dom.DomTextField

/**
 * Multi-route DOM-first Compose sample application powered directly by `:semantic-dom-renderer`.
 *
 * The exact same Compose functions drive Skia-free JVM static site generation (`DomSsrRenderer` via
 * `:semantic-gradle-plugin`) and in-place Wasm DOM hydration (`hydrateDomApp`) with zero Skiko
 * runtime overhead, zero transition flash, native IME/a11y, live DevTools CSS editing, and an
 * embedded `CanvasIsland` hybrid escape hatch.
 */
object SampleSite {
    /** Published base URL, generated from the `semanticBaseUrl` Gradle property. */
    const val BASE_URL: String = SampleSiteConfig.BASE_URL

    /** Module script emitted by `wasmJsBrowserProductionWebpack`, served from the site path. */
    val SCRIPT_SRC: String = "${SampleSiteConfig.BASE_PATH}/sample-app.js"

    private const val SITE_NAME: String = "Compose Semantic Web"
    private const val PUBLISHED_DATE: String = "2026-12-03"
    private const val TWITTER_SITE: String = "@composesemantic"

    /**
     * Clean semantic stylesheet shared by 0ms SSR HTML and the hydrated DOM-first application.
     *
     * Because the DOM elements themselves are the live rendered UI, editing any rule or inline
     * style in browser DevTools updates the rendered pixels immediately.
     */
    val STYLESHEET: String = """
        body {
          background-color: #F8FAFC;
          color: #0F172A;
          -webkit-font-smoothing: antialiased;
        }
        #dom-root {
          max-width: 980px;
          margin: 0 auto;
          padding: 32px 24px;
          display: flex;
          flex-direction: column;
          gap: 24px;
        }
        .site-card {
          background-color: #FFFFFF;
          border: 1px solid #E2E8F0;
          border-radius: 16px;
          padding: 24px;
          display: flex;
          flex-direction: column;
          gap: 12px;
        }
        .site-header {
          gap: 16px;
        }
        .site-title {
          margin: 0;
          font-size: 32px;
          font-weight: 700;
          line-height: 40px;
          color: #0F172A;
        }
        .site-nav {
          display: flex;
          flex-direction: row;
          flex-wrap: wrap;
          gap: 12px;
        }
        .nav-pill {
          display: inline-flex;
          align-items: center;
          justify-content: center;
          padding: 8px 16px;
          border-radius: 10px;
          font-size: 15px;
          font-weight: 500;
          line-height: 20px;
          text-decoration: none;
          background-color: #EFF6FF;
          color: #2563EB;
          transition: background-color 120ms ease, color 120ms ease;
        }
        .nav-pill:hover {
          background-color: #DBEAFE;
        }
        .nav-pill-active {
          background-color: #2563EB;
          color: #FFFFFF;
          font-weight: 700;
        }
        .nav-pill-active:hover {
          background-color: #1D4ED8;
        }
        .site-main {
          display: flex;
          flex-direction: column;
          gap: 20px;
        }
        .section-title {
          margin: 0;
          font-size: 22px;
          font-weight: 600;
          line-height: 28px;
          color: #0F172A;
        }
        .subsection-title {
          margin: 0;
          font-size: 17px;
          font-weight: 600;
          line-height: 24px;
          color: #0F172A;
        }
        .body-text {
          margin: 0;
          font-size: 15px;
          font-weight: 400;
          line-height: 22px;
          color: #475569;
        }
        .feature-list {
          margin: 0;
          padding: 0;
          list-style: none;
          display: flex;
          flex-direction: column;
          gap: 8px;
        }
        .feature-list-compact {
          gap: 6px;
        }
        .feature-item {
          margin: 0;
          font-size: 15px;
          font-weight: 400;
          line-height: 22px;
          color: #475569;
        }
        .primary-btn {
          align-self: flex-start;
          display: inline-flex;
          align-items: center;
          justify-content: center;
          padding: 10px 16px;
          border: none;
          border-radius: 10px;
          background-color: #2563EB;
          color: #FFFFFF;
          font-family: inherit;
          font-size: 15px;
          font-weight: 700;
          line-height: 20px;
          cursor: pointer;
          transition: background-color 120ms ease;
        }
        .primary-btn:hover {
          background-color: #1D4ED8;
        }
        .demo-input {
          width: 100%;
          height: 44px;
          padding: 0 12px;
          border: 1px solid #E2E8F0;
          border-radius: 10px;
          background-color: #F8FAFC;
          color: #0F172A;
          font-family: inherit;
          font-size: 15px;
          outline: none;
        }
        .demo-input:focus {
          border-color: #2563EB;
          box-shadow: 0 0 0 3px rgba(37, 99, 235, 0.15);
        }
        .canvas-island {
          width: 100%;
          max-width: 560px;
          height: 112px;
          border-radius: 12px;
          border: 1px solid #E2E8F0;
          background-color: #F8FAFC;
          display: block;
        }
        .site-footer {
          padding-top: 4px;
        }
        .dash-toolbar-card {
          gap: 12px;
        }
        .tab-bar {
          display: inline-flex;
          flex-wrap: wrap;
          gap: 6px;
          padding: 4px;
          border-radius: 12px;
          background-color: #F1F5F9;
        }
        .tab-btn {
          padding: 8px 14px;
          border: none;
          border-radius: 9px;
          background-color: transparent;
          color: #475569;
          font-family: inherit;
          font-size: 14px;
          font-weight: 600;
          cursor: pointer;
          transition: background-color 120ms ease, color 120ms ease;
        }
        .tab-btn:hover {
          color: #0F172A;
        }
        .tab-btn-active {
          background-color: #FFFFFF;
          color: #0F172A;
          box-shadow: 0 1px 2px rgba(15, 23, 42, 0.08);
        }
        .kpi-grid {
          display: grid;
          grid-template-columns: repeat(auto-fit, minmax(190px, 1fr));
          gap: 14px;
        }
        .kpi-card {
          background-color: #FFFFFF;
          border: 1px solid #E2E8F0;
          border-top-width: 3px;
          border-radius: 14px;
          padding: 16px 18px;
          display: flex;
          flex-direction: column;
          gap: 4px;
        }
        .kpi-accent-blue { border-top-color: #2563EB; }
        .kpi-accent-green { border-top-color: #10B981; }
        .kpi-accent-amber { border-top-color: #F59E0B; }
        .kpi-accent-purple { border-top-color: #7C3AED; }
        .kpi-label {
          margin: 0;
          font-size: 12px;
          font-weight: 600;
          letter-spacing: 0.04em;
          text-transform: uppercase;
          color: #64748B;
        }
        .kpi-value {
          margin: 0;
          font-size: 26px;
          font-weight: 700;
          line-height: 32px;
          color: #0F172A;
        }
        .kpi-detail {
          margin: 0;
          font-size: 13px;
          color: #64748B;
        }
        .chip-btn {
          padding: 6px 12px;
          border: 1px solid #E2E8F0;
          border-radius: 999px;
          background-color: #F8FAFC;
          color: #475569;
          font-family: inherit;
          font-size: 13px;
          font-weight: 600;
          cursor: pointer;
          transition: background-color 120ms ease, color 120ms ease, border-color 120ms ease;
        }
        .chip-btn:hover {
          background-color: #EFF6FF;
          border-color: #BFDBFE;
          color: #1D4ED8;
        }
        .chip-btn-active {
          background-color: #2563EB;
          border-color: #2563EB;
          color: #FFFFFF;
        }
        .chip-btn-active:hover {
          background-color: #1D4ED8;
          border-color: #1D4ED8;
          color: #FFFFFF;
        }
        .dash-search-input {
          flex: 1 1 280px;
          min-width: 220px;
        }
        .sort-btn {
          padding: 7px 11px;
          border: 1px solid #E2E8F0;
          border-radius: 8px;
          background-color: #FFFFFF;
          color: #475569;
          font-family: inherit;
          font-size: 13px;
          font-weight: 500;
          cursor: pointer;
        }
        .sort-btn-active {
          background-color: #EFF6FF;
          border-color: #93C5FD;
          color: #1D4ED8;
          font-weight: 700;
        }
        .dash-chart-canvas {
          width: 100%;
          height: 220px;
          border-radius: 12px;
          border: 1px solid #E2E8F0;
          background-color: #F8FAFC;
          display: block;
        }
        .table-scroll {
          width: 100%;
          overflow-x: auto;
        }
        .data-table {
          width: 100%;
          border-collapse: collapse;
          text-align: left;
          font-size: 14px;
        }
        .data-table th {
          padding: 10px 12px;
          border-bottom: 1px solid #E2E8F0;
          font-size: 12px;
          font-weight: 700;
          letter-spacing: 0.03em;
          text-transform: uppercase;
          color: #64748B;
          white-space: nowrap;
        }
        .data-table td {
          padding: 12px;
          border-bottom: 1px solid #F1F5F9;
          vertical-align: middle;
        }
        .table-row {
          cursor: pointer;
          transition: background-color 100ms ease;
        }
        .table-row:hover {
          background-color: #F8FAFC;
        }
        .table-row-selected {
          background-color: #EFF6FF;
        }
        .service-name {
          font-weight: 600;
          color: #0F172A;
        }
        .service-meta {
          font-size: 12px;
          color: #64748B;
        }
        .cell-mono {
          font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
          font-size: 13px;
          color: #334155;
          white-space: nowrap;
        }
        .status-badge {
          display: inline-flex;
          align-items: center;
          padding: 3px 10px;
          border-radius: 999px;
          font-size: 12px;
          font-weight: 700;
          white-space: nowrap;
        }
        .badge-healthy {
          background-color: #DCFCE7;
          color: #166534;
        }
        .badge-canary {
          background-color: #FEF3C7;
          color: #92400E;
        }
        .badge-degraded {
          background-color: #FEE2E2;
          color: #991B1B;
        }
        .row-action-btn {
          padding: 5px 10px;
          border: 1px solid #E2E8F0;
          border-radius: 7px;
          background-color: #FFFFFF;
          color: #334155;
          font-family: inherit;
          font-size: 12px;
          font-weight: 600;
          cursor: pointer;
        }
        .row-action-btn:hover {
          background-color: #F1F5F9;
        }
        .row-action-danger {
          color: #DC2626;
          border-color: #FECACA;
        }
        .row-action-danger:hover {
          background-color: #FEF2F2;
        }
        .ghost-btn {
          padding: 8px 14px;
          border: 1px solid #CBD5E1;
          border-radius: 9px;
          background-color: #FFFFFF;
          color: #334155;
          font-family: inherit;
          font-size: 14px;
          font-weight: 600;
          cursor: pointer;
        }
        .ghost-btn:hover {
          background-color: #F8FAFC;
        }
        .toast-banner {
          display: flex;
          align-items: center;
          justify-content: space-between;
          gap: 12px;
          padding: 12px 16px;
          border-radius: 12px;
          background-color: #0F172A;
          color: #F8FAFC;
        }
        .toast-text {
          margin: 0;
          font-size: 14px;
          font-weight: 500;
          color: #F8FAFC;
        }
        .empty-state {
          display: flex;
          flex-direction: column;
          align-items: center;
          gap: 12px;
          padding: 32px 16px;
          border-radius: 12px;
          background-color: #F8FAFC;
        }
        .region-grid {
          display: grid;
          grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
          gap: 12px;
        }
        .region-card {
          padding: 14px 16px;
          border: 1px solid #E2E8F0;
          border-radius: 12px;
          background-color: #F8FAFC;
          display: flex;
          flex-direction: column;
          gap: 4px;
        }
        .modal-backdrop {
          position: fixed;
          inset: 0;
          z-index: 50;
          background-color: rgba(15, 23, 42, 0.55);
          display: flex;
          align-items: center;
          justify-content: center;
          padding: 20px;
        }
        .modal-card {
          width: 100%;
          max-width: 480px;
          background-color: #FFFFFF;
          border-radius: 18px;
          padding: 24px;
          box-shadow: 0 24px 60px rgba(15, 23, 42, 0.25);
          display: flex;
          flex-direction: column;
          gap: 16px;
        }
        .modal-form {
          display: flex;
          flex-direction: column;
          gap: 14px;
        }
        .field-label {
          font-size: 13px;
          font-weight: 600;
          color: #334155;
        }
        .input-error {
          border-color: #DC2626;
          background-color: #FEF2F2;
        }
        .field-error {
          margin: 0;
          font-size: 12px;
          font-weight: 500;
          color: #DC2626;
        }
        .btn-muted {
          opacity: 0.7;
        }
    """.trimIndent()

    private val homeRoute: SemanticRoute = SemanticRoute(
        path = "/",
        metadata = PageMetadata(
            title = "Compose Semantic Web",
            description = "DOM-first Compose for Web with instant SSR, zero-jolt hydration, live DevTools styling, and Canvas islands.",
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
                    description = "DOM-first Compose for Web with instant SSR, zero-jolt hydration, live DevTools styling, and Canvas islands.",
                    inLanguage = "en",
                ),
            ),
        ),
        content = { HomePage() },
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

    /** Ordered routes rendered at build time and routed in the Wasm app. */
    val routes: List<SemanticRoute> = listOf(homeRoute, dashboardRoute, aboutRoute, guidesRoute)
}

/**
 * Interactive root composable for the Wasm browser entry point that switches between the sample
 * routes based on [currentPath] (or internal state when uncontrolled) and navigation link clicks.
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
 * `<nav>`), `<main>`, and `<footer>`.
 */
@Composable
fun SiteChrome(
    currentPath: String,
    heading: String,
    onNavigate: (String) -> Unit = {},
    wideLayout: Boolean = false,
    content: @Composable () -> Unit,
) {
    DomHeader(modifier = DomModifier.cssClass("site-card", "site-header")) {
        DomHeading(
            level = 1,
            text = heading,
            modifier = DomModifier.cssClass("site-title"),
        )
        DomNav(
            ariaLabel = "Primary",
            modifier = DomModifier.cssClass("site-nav"),
        ) {
            NavLink(label = "Home", path = "/", currentPath = currentPath, onNavigate = onNavigate)
            NavLink(label = "Dashboard", path = "/dashboard", currentPath = currentPath, onNavigate = onNavigate)
            NavLink(label = "About", path = "/about", currentPath = currentPath, onNavigate = onNavigate)
            NavLink(label = "Guides", path = "/guides", currentPath = currentPath, onNavigate = onNavigate)
        }
    }
    DomMain(modifier = DomModifier.cssClass("site-main")) {
        content()
    }
    DomFooter(modifier = DomModifier.cssClass("site-footer")) {
        DomText(
            text = "Built with Compose Runtime and compose-semantic-web (DOM-first renderer).",
            modifier = DomModifier.cssClass("body-text"),
        )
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
    var modifier = if (isCurrent) {
        DomModifier.cssClass("nav-pill", "nav-pill-active").attribute("aria-current", "page")
    } else {
        DomModifier.cssClass("nav-pill")
    }
    DomLink(
        href = SampleSiteLinks.href(path),
        text = label,
        modifier = modifier,
        onClick = { onNavigate(path) },
    )
}

/** Home page (`/`) content. */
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
        DomText(
            text = "DOM-first Compose for Web: instant 0ms SSR, in-place Wasm hydration, live DevTools CSS editing, and zero Skiko overhead.",
            modifier = DomModifier.cssClass("body-text"),
        )
        DomSection(
            ariaLabel = "Features",
            modifier = DomModifier.cssClass("site-card"),
        ) {
            DomHeading(2, "Key capabilities", modifier = DomModifier.cssClass("section-title"))
            DomList(modifier = DomModifier.cssClass("feature-list")) {
                val items = listOf(
                    "Real semantic HTML5 rendered directly by Compose Runtime — edit CSS live in DevTools",
                    "Zero flash and zero layout shift: 0ms SSR markup is reused in place on Wasm hydration",
                    "No 8 MB Skiko Wasm boot cost; native text selection, zoom, screen readers, and CJK IME",
                    "Built-in sitemap.xml, robots.txt, Open Graph, Twitter Card, JSON-LD, and Canvas islands",
                )
                for (item in items) {
                    DomListItem(
                        text = "• $item",
                        modifier = DomModifier.cssClass("feature-item"),
                    )
                }
            }
        }
        DomSection(
            ariaLabel = "Live interactive demo",
            modifier = DomModifier.cssClass("site-card"),
        ) {
            DomHeading(
                2,
                "Live reactive state, IME input & Canvas island",
                modifier = DomModifier.cssClass("section-title"),
            )
            DomRow(gapPx = 12, alignItems = "center") {
                DomButton(
                    text = "Increment count ($clicks)",
                    onClick = { clicks++ },
                    modifier = DomModifier.key("counter-btn").cssClass("primary-btn"),
                )
            }
            DomTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = "Type Korean/English (native IME-safe DOM input)...",
                ariaLabel = "Interactive IME demo input",
                modifier = DomModifier.key("ime-demo-input").cssClass("demo-input"),
            )
            if (note.isNotEmpty()) {
                DomText(
                    text = "Synced Compose state: $note",
                    modifier = DomModifier.key("ime-echo").cssClass("body-text"),
                )
            }
            CanvasIsland(
                islandId = "click-sparkline",
                widthPx = 560,
                heightPx = 112,
                fallbackText = "Interactive Canvas island showing click count ($clicks)",
                modifier = DomModifier
                    .key("sparkline-canvas")
                    .cssClass("canvas-island")
                    .ariaLabel("Reactive click sparkline canvas island"),
                onMount = { canvas ->
                    mountedCanvas = canvas
                    onCanvasRender?.invoke(canvas, clicks)
                },
            )
        }
        DomSection(
            ariaLabel = "Workflow",
            modifier = DomModifier.cssClass("site-card"),
        ) {
            DomHeading(2, "One Compose source of truth", modifier = DomModifier.cssClass("section-title"))
            DomText(
                text = "Write declarative Kotlin @Composable UI once: JVM renders static HTML at build time and Wasm hydrates the exact same DOM nodes with fine-grained patches.",
                modifier = DomModifier.cssClass("body-text"),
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
        DomText(
            text = "Traditional Compose for Web paints everything onto a Skia canvas, separating the UI from browser CSS, DevTools, crawlers, and native input.",
            modifier = DomModifier.cssClass("body-text"),
        )
        DomText(
            text = "With :semantic-dom-renderer, Compose Runtime drives real semantic HTML elements directly on both JVM SSR and WasmJS hydration — reserving <canvas> strictly for CanvasIsland escape hatches.",
            modifier = DomModifier.cssClass("body-text"),
        )
        DomArticle(modifier = DomModifier.cssClass("site-card")) {
            DomHeading(2, "Design principles", modifier = DomModifier.cssClass("section-title"))
            DomText(
                text = "Every build produces byte-identical output, escapes all text and structured data, sanitizes URLs and CSS declarations, and hydrates existing SSR nodes in place without rebuilding the DOM.",
                modifier = DomModifier.cssClass("body-text"),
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
        DomArticle(modifier = DomModifier.cssClass("site-card")) {
            DomHeading(2, "Static site generation", modifier = DomModifier.cssClass("section-title"))
            DomHeading(3, "Configuring the Gradle plugin", modifier = DomModifier.cssClass("subsection-title"))
            DomText(
                text = "Implement DomSiteProvider on your JVM target and point semanticWeb.generatorMainClass at run.thespot.semantic.dom.ssr.DomSiteCli.",
                modifier = DomModifier.cssClass("body-text"),
            )
            DomList(modifier = DomModifier.cssClass("feature-list", "feature-list-compact")) {
                DomListItem(
                    text = "• Generates per-route index.html files with canonical, Open Graph, and JSON-LD metadata",
                    modifier = DomModifier.cssClass("feature-item"),
                )
                DomListItem(
                    text = "• Emits sitemap.xml and robots.txt alongside rendered pages with zero Skiko dependency",
                    modifier = DomModifier.cssClass("feature-item"),
                )
            }
        }
        DomArticle(modifier = DomModifier.cssClass("site-card")) {
            DomHeading(2, "Wasm DOM hydration & Canvas islands", modifier = DomModifier.cssClass("section-title"))
            DomHeading(3, "Mounting with hydrateDomApp", modifier = DomModifier.cssClass("subsection-title"))
            DomText(
                text = "Call hydrateDomApp(container) to reuse every SSR DOM element by data-cmp-id, attach delegated click/IME listeners, and mount optional CanvasIsland widgets on demand.",
                modifier = DomModifier.cssClass("body-text"),
            )
            DomList(modifier = DomModifier.cssClass("feature-list", "feature-list-compact")) {
                DomListItem(
                    text = "• Zero DOM rebuilds on startup: createdCount == 0 and reusedCount matches SSR",
                    modifier = DomModifier.cssClass("feature-item"),
                )
                DomListItem(
                    text = "• Incremental attribute diffing preserves live CSS tweaks made in browser DevTools",
                    modifier = DomModifier.cssClass("feature-item"),
                )
            }
        }
    }
}

internal fun normalizeRoutePath(rawPath: String): String =
    SampleSiteLinks.routePath(rawPath)
