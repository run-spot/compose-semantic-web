package run.thespot.semantic.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.JsonLd
import run.thespot.semantic.core.OpenGraphType
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticOverlayMode
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.SemanticStyleHint
import run.thespot.semantic.core.TwitterCard
import run.thespot.semantic.core.TwitterCardType
import run.thespot.semantic.core.htmlSemantic
import run.thespot.semantic.core.htmlSemanticInput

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

private val PageBackground = Color(0xFFF8FAFC)
private val CardBackground = Color(0xFFFFFFFF)
private val CardBorder = Color(0xFFE2E8F0)
private val AccentColor = Color(0xFF2563EB)
private val AccentSoft = Color(0xFFEFF6FF)
private val TextPrimary = Color(0xFF0F172A)
private val TextSecondary = Color(0xFF475569)

private val CssMatchedLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

private val Heading1Style = TextStyle(
    fontSize = 32.sp,
    fontWeight = FontWeight.Bold,
    color = TextPrimary,
    lineHeight = 40.sp,
    lineHeightStyle = CssMatchedLineHeightStyle,
)
private val Heading2Style = TextStyle(
    fontSize = 22.sp,
    fontWeight = FontWeight.SemiBold,
    color = TextPrimary,
    lineHeight = 28.sp,
    lineHeightStyle = CssMatchedLineHeightStyle,
)
private val Heading3Style = TextStyle(
    fontSize = 17.sp,
    fontWeight = FontWeight.SemiBold,
    color = TextPrimary,
    lineHeight = 24.sp,
    lineHeightStyle = CssMatchedLineHeightStyle,
)
private val BodyStyle = TextStyle(
    fontSize = 15.sp,
    fontWeight = FontWeight.Normal,
    color = TextSecondary,
    lineHeight = 22.sp,
    lineHeightStyle = CssMatchedLineHeightStyle,
)
private val NavStyle = TextStyle(
    fontSize = 15.sp,
    fontWeight = FontWeight.Medium,
    color = AccentColor,
    lineHeight = 20.sp,
    lineHeightStyle = CssMatchedLineHeightStyle,
)
private val NavActiveStyle = TextStyle(
    fontSize = 15.sp,
    fontWeight = FontWeight.Bold,
    color = Color.White,
    lineHeight = 20.sp,
    lineHeightStyle = CssMatchedLineHeightStyle,
)

/**
 * Interactive root composable for the Wasm browser entry point that switches between the sample
 * routes based on [initialPath] and navigation link clicks.
 */
@Composable
fun SampleApp(
    initialPath: String = "/",
    onRouteChanged: (String) -> Unit = {},
) {
    var currentPath by remember(initialPath) { mutableStateOf(normalizeRoutePath(initialPath)) }
    val navigate: (String) -> Unit = { target ->
        val normalized = normalizeRoutePath(target)
        currentPath = normalized
        onRouteChanged(normalized)
    }
    when (currentPath) {
        "/about" -> AboutPage(onNavigate = navigate)
        "/guides" -> GuidesPage(onNavigate = navigate)
        else -> HomePage(onNavigate = navigate)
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
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBackground)
            .verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 880.dp)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .htmlSemantic(
                        tag = HtmlTag.Header,
                        style = SemanticStyleHint(
                            backgroundColor = "#FFFFFF",
                            borderColor = "#E2E8F0",
                            paddingPx = 24f,
                            borderRadiusPx = 16f,
                            display = "flex",
                            flexDirection = "column",
                            gapPx = 16f,
                        ),
                    )
                    .background(CardBackground, RoundedCornerShape(16.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                BasicText(
                    text = heading,
                    style = Heading1Style,
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.H1,
                        text = heading,
                        style = SemanticStyleHint(
                            fontSizePx = 32f,
                            fontWeight = 500,
                            lineHeightPx = 40f,
                            color = "#0F172A",
                            overlayMode = SemanticOverlayMode.TransparentText,
                        ),
                    ),
                )
                Row(
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.Nav,
                        ariaLabel = "Primary",
                        style = SemanticStyleHint(
                            display = "flex",
                            flexDirection = "row",
                            gapPx = 12f,
                        ),
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    NavLink(label = "Home", path = "/", currentPath = currentPath, onNavigate = onNavigate)
                    NavLink(label = "About", path = "/about", currentPath = currentPath, onNavigate = onNavigate)
                    NavLink(label = "Guides", path = "/guides", currentPath = currentPath, onNavigate = onNavigate)
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .htmlSemantic(
                        tag = HtmlTag.Main,
                        style = SemanticStyleHint(
                            display = "flex",
                            flexDirection = "column",
                            gapPx = 20f,
                        ),
                    ),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                content()
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .htmlSemantic(HtmlTag.Footer),
            ) {
                BasicText(
                    text = "Built with Compose Multiplatform and compose-semantic-web.",
                    style = BodyStyle,
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.P,
                        text = "Built with Compose Multiplatform and compose-semantic-web.",
                        style = SemanticStyleHint(
                            fontSizePx = 15f,
                            fontWeight = 400,
                            lineHeightPx = 22f,
                            color = "#475569",
                            overlayMode = SemanticOverlayMode.TransparentText,
                        ),
                    ),
                )
            }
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
    val attributes = if (isCurrent) {
        mapOf("aria-current" to "page")
    } else {
        emptyMap()
    }
    val shape = RoundedCornerShape(10.dp)
    BasicText(
        text = label,
        style = if (isCurrent) NavActiveStyle else NavStyle,
        modifier = Modifier
            .htmlSemantic(
                tag = HtmlTag.A,
                text = label,
                href = SampleSiteLinks.href(path),
                attributes = attributes,
                style = SemanticStyleHint(
                    fontSizePx = 15f,
                    fontWeight = if (isCurrent) 500 else 400,
                    lineHeightPx = 20f,
                    color = if (isCurrent) "#FFFFFF" else "#2563EB",
                    backgroundColor = if (isCurrent) "#2563EB" else "#EFF6FF",
                    paddingHorizontalPx = 16f,
                    paddingVerticalPx = 8f,
                    borderRadiusPx = 10f,
                    display = "inline-flex",
                ),
                onClick = { onNavigate(path) },
            )
            .background(if (isCurrent) AccentColor else AccentSoft, shape)
            .clickable { onNavigate(path) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun CardSection(
    tag: HtmlTag,
    ariaLabel: String? = null,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .htmlSemantic(
                tag = tag,
                ariaLabel = ariaLabel,
                style = SemanticStyleHint(
                    backgroundColor = "#FFFFFF",
                    borderColor = "#E2E8F0",
                    paddingPx = 24f,
                    borderRadiusPx = 16f,
                    display = "flex",
                    flexDirection = "column",
                    gapPx = 12f,
                ),
            )
            .background(CardBackground, RoundedCornerShape(16.dp))
            .border(1.dp, CardBorder, RoundedCornerShape(16.dp))
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        content()
    }
}

/** Home page (`/`) content. */
@Composable
fun HomePage(onNavigate: (String) -> Unit = {}) {
    var clicks by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }

    SiteChrome(
        currentPath = "/",
        heading = "Compose Semantic Web",
        onNavigate = onNavigate,
    ) {
        BasicText(
            text = "Semantic HTML, SEO metadata, and accessible DOM hydration from standard Compose UI.",
            style = BodyStyle,
            modifier = Modifier.htmlSemantic(
                tag = HtmlTag.P,
                text = "Semantic HTML, SEO metadata, and accessible DOM hydration from standard Compose UI.",
                style = SemanticStyleHint(
                    fontSizePx = 15f,
                    fontWeight = 400,
                    lineHeightPx = 22f,
                    color = "#475569",
                    overlayMode = SemanticOverlayMode.TransparentText,
                ),
            ),
        )
        CardSection(tag = HtmlTag.Section, ariaLabel = "Features") {
            BasicText(
                text = "Key capabilities",
                style = Heading2Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H2,
                    text = "Key capabilities",
                    style = SemanticStyleHint(
                        fontSizePx = 22f,
                        fontWeight = 500,
                        lineHeightPx = 28f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            Column(
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.Ul,
                    style = SemanticStyleHint(
                        display = "flex",
                        flexDirection = "column",
                        gapPx = 8f,
                    ),
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val items = listOf(
                    "Deterministic data-cmp-id paths shared by SSG and Wasm hydration",
                    "Zero-cloaking semantic DOM alongside the Skia canvas",
                    "Built-in sitemap.xml, robots.txt, Open Graph, Twitter Card, and JSON-LD",
                    "Push-based ComposeViewport runtime, Critical CSS, K2 compiler plugin, and DOM-first renderer",
                )
                for (item in items) {
                    val bulleted = "• $item"
                    BasicText(
                        text = bulleted,
                        style = BodyStyle,
                        modifier = Modifier.htmlSemantic(
                            tag = HtmlTag.Li,
                            text = bulleted,
                            style = SemanticStyleHint(
                                fontSizePx = 15f,
                                fontWeight = 400,
                                lineHeightPx = 22f,
                                color = "#475569",
                                overlayMode = SemanticOverlayMode.TransparentText,
                            ),
                        ),
                    )
                }
            }
        }
        CardSection(tag = HtmlTag.Section, ariaLabel = "Live interactive demo") {
            BasicText(
                text = "Live push hydration & IME input demo",
                style = Heading2Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H2,
                    text = "Live push hydration & IME input demo",
                    style = SemanticStyleHint(
                        fontSizePx = 22f,
                        fontWeight = 500,
                        lineHeightPx = 28f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val buttonLabel = "Increment count ($clicks)"
                BasicText(
                    text = buttonLabel,
                    style = NavActiveStyle,
                    modifier = Modifier
                        .htmlSemantic(
                            tag = HtmlTag.Button,
                            text = buttonLabel,
                            key = "counter-btn",
                            style = SemanticStyleHint(
                                fontSizePx = 15f,
                                fontWeight = 500,
                                lineHeightPx = 20f,
                                color = "#FFFFFF",
                                backgroundColor = "#2563EB",
                                paddingHorizontalPx = 16f,
                                paddingVerticalPx = 10f,
                                borderRadiusPx = 10f,
                            ),
                            onClick = { clicks++ },
                        )
                        .background(AccentColor, RoundedCornerShape(10.dp))
                        .clickable { clicks++ }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .htmlSemanticInput(
                        value = note,
                        onValueChange = { note = it },
                        placeholder = "Type Korean/English (IME-safe native overlay)...",
                        ariaLabel = "Interactive IME demo input",
                        key = "ime-demo-input",
                        style = SemanticStyleHint(
                            fontSizePx = 15f,
                            color = "#0F172A",
                            backgroundColor = "#F8FAFC",
                            borderColor = "#E2E8F0",
                            borderRadiusPx = 10f,
                            paddingPx = 12f,
                            heightPx = 44f,
                            fullWidth = true,
                        ),
                    )
                    .background(PageBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, CardBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.CenterStart,
            ) {}
            if (note.isNotEmpty()) {
                val echo = "Synced Compose state: $note"
                BasicText(
                    text = echo,
                    style = BodyStyle,
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.P,
                        text = echo,
                        key = "ime-echo",
                        style = SemanticStyleHint(
                            fontSizePx = 15f,
                            fontWeight = 400,
                            lineHeightPx = 22f,
                            color = "#475569",
                            overlayMode = SemanticOverlayMode.TransparentText,
                        ),
                    ),
                )
            }
        }
        CardSection(tag = HtmlTag.Section, ariaLabel = "Workflow") {
            BasicText(
                text = "One Compose source of truth",
                style = Heading2Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H2,
                    text = "One Compose source of truth",
                    style = SemanticStyleHint(
                        fontSizePx = 22f,
                        fontWeight = 500,
                        lineHeightPx = 28f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            BasicText(
                text = "Annotate landmarks and content with Modifier.htmlSemantic while keeping layout containers untagged.",
                style = BodyStyle,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.P,
                    text = "Annotate landmarks and content with Modifier.htmlSemantic while keeping layout containers untagged.",
                    style = SemanticStyleHint(
                        fontSizePx = 15f,
                        fontWeight = 400,
                        lineHeightPx = 22f,
                        color = "#475569",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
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
            text = "Compose Multiplatform for Web renders pixels onto a Skia canvas. This library pairs that canvas with real HTML generated directly from Compose's semantics tree.",
            style = BodyStyle,
            modifier = Modifier.htmlSemantic(
                tag = HtmlTag.P,
                text = "Compose Multiplatform for Web renders pixels onto a Skia canvas. This library pairs that canvas with real HTML generated directly from Compose's semantics tree.",
                style = SemanticStyleHint(
                    fontSizePx = 15f,
                    fontWeight = 400,
                    lineHeightPx = 22f,
                    color = "#475569",
                    overlayMode = SemanticOverlayMode.TransparentText,
                ),
            ),
        )
        BasicText(
            text = "There are no wrapper composables and no separate HTML templates to keep in sync.",
            style = BodyStyle,
            modifier = Modifier.htmlSemantic(
                tag = HtmlTag.P,
                text = "There are no wrapper composables and no separate HTML templates to keep in sync.",
                style = SemanticStyleHint(
                    fontSizePx = 15f,
                    fontWeight = 400,
                    lineHeightPx = 22f,
                    color = "#475569",
                    overlayMode = SemanticOverlayMode.TransparentText,
                ),
            ),
        )
        CardSection(tag = HtmlTag.Article) {
            BasicText(
                text = "Design principles",
                style = Heading2Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H2,
                    text = "Design principles",
                    style = SemanticStyleHint(
                        fontSizePx = 22f,
                        fontWeight = 500,
                        lineHeightPx = 28f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            BasicText(
                text = "Every build produces byte-identical output, escapes all text and structured data, sanitizes URLs, and never hides the semantic root from crawlers or assistive technology.",
                style = BodyStyle,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.P,
                    text = "Every build produces byte-identical output, escapes all text and structured data, sanitizes URLs, and never hides the semantic root from crawlers or assistive technology.",
                    style = SemanticStyleHint(
                        fontSizePx = 15f,
                        fontWeight = 400,
                        lineHeightPx = 22f,
                        color = "#475569",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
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
        CardSection(tag = HtmlTag.Article) {
            BasicText(
                text = "Static site generation",
                style = Heading2Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H2,
                    text = "Static site generation",
                    style = SemanticStyleHint(
                        fontSizePx = 22f,
                        fontWeight = 500,
                        lineHeightPx = 28f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            BasicText(
                text = "Configuring the Gradle plugin",
                style = Heading3Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H3,
                    text = "Configuring the Gradle plugin",
                    style = SemanticStyleHint(
                        fontSizePx = 17f,
                        fontWeight = 500,
                        lineHeightPx = 24f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            BasicText(
                text = "Implement SemanticSiteProvider on your JVM target and point semanticWeb.providerClass at it.",
                style = BodyStyle,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.P,
                    text = "Implement SemanticSiteProvider on your JVM target and point semanticWeb.providerClass at it.",
                    style = SemanticStyleHint(
                        fontSizePx = 15f,
                        fontWeight = 400,
                        lineHeightPx = 22f,
                        color = "#475569",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            Column(
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.Ul,
                    style = SemanticStyleHint(display = "flex", flexDirection = "column", gapPx = 6f),
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val ssgItem1 = "• Generates per-route index.html files with canonical and Open Graph URLs"
                BasicText(
                    text = ssgItem1,
                    style = BodyStyle,
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.Li,
                        text = ssgItem1,
                        style = SemanticStyleHint(
                            fontSizePx = 15f,
                            fontWeight = 400,
                            lineHeightPx = 22f,
                            color = "#475569",
                            overlayMode = SemanticOverlayMode.TransparentText,
                        ),
                    ),
                )
                val ssgItem2 = "• Emits sitemap.xml and robots.txt alongside rendered pages"
                BasicText(
                    text = ssgItem2,
                    style = BodyStyle,
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.Li,
                        text = ssgItem2,
                        style = SemanticStyleHint(
                            fontSizePx = 15f,
                            fontWeight = 400,
                            lineHeightPx = 22f,
                            color = "#475569",
                            overlayMode = SemanticOverlayMode.TransparentText,
                        ),
                    ),
                )
            }
        }
        CardSection(tag = HtmlTag.Article) {
            BasicText(
                text = "Wasm hydration and activation",
                style = Heading2Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H2,
                    text = "Wasm hydration and activation",
                    style = SemanticStyleHint(
                        fontSizePx = 22f,
                        fontWeight = 500,
                        lineHeightPx = 28f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            BasicText(
                text = "Connecting SemanticWebHost",
                style = Heading3Style,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.H3,
                    text = "Connecting SemanticWebHost",
                    style = SemanticStyleHint(
                        fontSizePx = 17f,
                        fontWeight = 500,
                        lineHeightPx = 24f,
                        color = "#0F172A",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            BasicText(
                text = "Wrap ComposeViewport content with SemanticWebHost to reuse static DOM nodes in place, sync coordinates, and forward clicks and IME input.",
                style = BodyStyle,
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.P,
                    text = "Wrap ComposeViewport content with SemanticWebHost to reuse static DOM nodes in place, sync coordinates, and forward clicks and IME input.",
                    style = SemanticStyleHint(
                        fontSizePx = 15f,
                        fontWeight = 400,
                        lineHeightPx = 22f,
                        color = "#475569",
                        overlayMode = SemanticOverlayMode.TransparentText,
                    ),
                ),
            )
            Column(
                modifier = Modifier.htmlSemantic(
                    tag = HtmlTag.Ul,
                    style = SemanticStyleHint(display = "flex", flexDirection = "column", gapPx = 6f),
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val wasmItem1 = "• Matches elements by data-cmp-id without rebuilding the DOM"
                BasicText(
                    text = wasmItem1,
                    style = BodyStyle,
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.Li,
                        text = wasmItem1,
                        style = SemanticStyleHint(
                            fontSizePx = 15f,
                            fontWeight = 400,
                            lineHeightPx = 22f,
                            color = "#475569",
                            overlayMode = SemanticOverlayMode.TransparentText,
                        ),
                    ),
                )
                val wasmItem2 = "• Applies minimal incremental patches only when state changes"
                BasicText(
                    text = wasmItem2,
                    style = BodyStyle,
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.Li,
                        text = wasmItem2,
                        style = SemanticStyleHint(
                            fontSizePx = 15f,
                            fontWeight = 400,
                            lineHeightPx = 22f,
                            color = "#475569",
                            overlayMode = SemanticOverlayMode.TransparentText,
                        ),
                    ),
                )
            }
        }
    }
}

internal fun normalizeRoutePath(rawPath: String): String =
    SampleSiteLinks.routePath(rawPath)
