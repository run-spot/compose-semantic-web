package run.thespot.semantic.sample

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.JsonLd
import run.thespot.semantic.core.OpenGraphType
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.TwitterCard
import run.thespot.semantic.core.TwitterCardType
import run.thespot.semantic.core.htmlSemantic

/**
 * Multi-route sample application built with standard Compose UI and `Modifier.htmlSemantic`.
 *
 * The same route definitions drive build-time static site generation (`:semantic-ssg` via
 * `:semantic-gradle-plugin`) and the interactive Wasm application.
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
            description = "Semantic HTML, SEO, and accessibility for Compose Multiplatform Web.",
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
                    description = "Semantic HTML, SEO, and accessibility for Compose Multiplatform Web.",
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
            description = "How Compose Semantic Web keeps standard Compose UI readable by crawlers and screen readers.",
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
                    description = "How Compose Semantic Web keeps standard Compose UI readable by crawlers and screen readers.",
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
            description = "Practical guides for build-time SSG, SEO metadata, and Wasm hydration.",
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
                    description = "Practical guides for build-time SSG, SEO metadata, and Wasm hydration.",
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
    val routes: List<SemanticRoute> = listOf(homeRoute, aboutRoute, guidesRoute)
}

/**
 * Interactive root composable for the Wasm browser entry point that switches between the sample
 * routes based on [initialPath] and navigation link clicks.
 */
@Composable
fun SampleApp(initialPath: String = "/") {
    var currentPath by remember(initialPath) { mutableStateOf(normalizeRoutePath(initialPath)) }
    when (currentPath) {
        "/about" -> AboutPage(onNavigate = { currentPath = normalizeRoutePath(it) })
        "/guides" -> GuidesPage(onNavigate = { currentPath = normalizeRoutePath(it) })
        else -> HomePage(onNavigate = { currentPath = normalizeRoutePath(it) })
    }
}

/**
 * Shared page chrome emitting a semantic `<header>` (with the route's single `<h1>` and primary
 * `<nav>`), `<main>`, and `<footer>`. Purely visual layout wrappers stay untagged.
 */
@Composable
fun SiteChrome(
    currentPath: String,
    heading: String,
    onNavigate: (String) -> Unit = {},
    content: @Composable () -> Unit,
) {
    Column {
        Column(Modifier.htmlSemantic(HtmlTag.Header)) {
            BasicText(heading, Modifier.htmlSemantic(HtmlTag.H1))
            Row(Modifier.htmlSemantic(HtmlTag.Nav, ariaLabel = "Primary")) {
                NavLink(label = "Home", path = "/", currentPath = currentPath, onNavigate = onNavigate)
                NavLink(label = "About", path = "/about", currentPath = currentPath, onNavigate = onNavigate)
                NavLink(label = "Guides", path = "/guides", currentPath = currentPath, onNavigate = onNavigate)
            }
        }
        Column(Modifier.htmlSemantic(HtmlTag.Main)) {
            content()
        }
        Column(Modifier.htmlSemantic(HtmlTag.Footer)) {
            BasicText(
                "Built with Compose Multiplatform and compose-semantic-web.",
                Modifier.htmlSemantic(HtmlTag.P),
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
    val attributes = if (currentPath == path) {
        mapOf("aria-current" to "page")
    } else {
        emptyMap()
    }
    BasicText(
        text = label,
        modifier = Modifier
            .htmlSemantic(tag = HtmlTag.A, href = SampleSiteLinks.href(path), attributes = attributes)
            .clickable { onNavigate(path) },
    )
}

/** Home page (`/`) content. */
@Composable
fun HomePage(onNavigate: (String) -> Unit = {}) {
    SiteChrome(
        currentPath = "/",
        heading = "Compose Semantic Web",
        onNavigate = onNavigate,
    ) {
        BasicText(
            "Semantic HTML, SEO metadata, and accessible DOM hydration from standard Compose UI.",
            Modifier.htmlSemantic(HtmlTag.P),
        )
        Column(Modifier.htmlSemantic(HtmlTag.Section, ariaLabel = "Features")) {
            BasicText("Key capabilities", Modifier.htmlSemantic(HtmlTag.H2))
            Column(Modifier.htmlSemantic(HtmlTag.Ul)) {
                BasicText("Deterministic data-cmp-id paths shared by SSG and Wasm hydration", Modifier.htmlSemantic(HtmlTag.Li))
                BasicText("Zero-cloaking semantic DOM alongside the Skia canvas", Modifier.htmlSemantic(HtmlTag.Li))
                BasicText("Built-in sitemap.xml, robots.txt, Open Graph, Twitter Card, and JSON-LD", Modifier.htmlSemantic(HtmlTag.Li))
            }
        }
        Column(Modifier.htmlSemantic(HtmlTag.Section, ariaLabel = "Workflow")) {
            BasicText("One Compose source of truth", Modifier.htmlSemantic(HtmlTag.H2))
            BasicText(
                "Annotate landmarks and content with Modifier.htmlSemantic while keeping layout containers untagged.",
                Modifier.htmlSemantic(HtmlTag.P),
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
        BasicText(
            "Compose Multiplatform for Web renders pixels onto a Skia canvas. This library pairs that canvas with real HTML generated directly from Compose's semantics tree.",
            Modifier.htmlSemantic(HtmlTag.P),
        )
        BasicText(
            "There are no wrapper composables and no separate HTML templates to keep in sync.",
            Modifier.htmlSemantic(HtmlTag.P),
        )
        Column(Modifier.htmlSemantic(HtmlTag.Article)) {
            BasicText("Design principles", Modifier.htmlSemantic(HtmlTag.H2))
            BasicText(
                "Every build produces byte-identical output, escapes all text and structured data, sanitizes URLs, and never hides the semantic root from crawlers or assistive technology.",
                Modifier.htmlSemantic(HtmlTag.P),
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
        Column(Modifier.htmlSemantic(HtmlTag.Article)) {
            BasicText("Static site generation", Modifier.htmlSemantic(HtmlTag.H2))
            BasicText("Configuring the Gradle plugin", Modifier.htmlSemantic(HtmlTag.H3))
            BasicText(
                "Implement SemanticSiteProvider on your JVM target and point semanticWeb.providerClass at it.",
                Modifier.htmlSemantic(HtmlTag.P),
            )
            Column(Modifier.htmlSemantic(HtmlTag.Ul)) {
                BasicText("Generates per-route index.html files with canonical and Open Graph URLs", Modifier.htmlSemantic(HtmlTag.Li))
                BasicText("Emits sitemap.xml and robots.txt alongside rendered pages", Modifier.htmlSemantic(HtmlTag.Li))
            }
        }
        Column(Modifier.htmlSemantic(HtmlTag.Article)) {
            BasicText("Wasm hydration and activation", Modifier.htmlSemantic(HtmlTag.H2))
            BasicText("Connecting SemanticsOwner", Modifier.htmlSemantic(HtmlTag.H3))
            BasicText(
                "Attach semantic-runtime-wasm to a host-owned SemanticsOwner to reuse static DOM nodes in place and forward clicks to Compose OnClick actions.",
                Modifier.htmlSemantic(HtmlTag.P),
            )
            Column(Modifier.htmlSemantic(HtmlTag.Ul)) {
                BasicText("Matches elements by data-cmp-id without rebuilding the DOM", Modifier.htmlSemantic(HtmlTag.Li))
                BasicText("Applies minimal incremental patches guarded by tree signatures", Modifier.htmlSemantic(HtmlTag.Li))
            }
        }
    }
}

private fun normalizeRoutePath(rawPath: String): String {
    val trimmed = rawPath.trimEnd('/')
    return if (trimmed.isEmpty()) "/" else trimmed
}
