package run.thespot.semantic.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.wanted.android.wanted.design.actions.button.WantedButton
import com.wanted.android.wanted.design.actions.chip.WantedChipContract.ChipSize
import com.wanted.android.wanted.design.actions.chip.WantedChipContract.ChipVariant
import com.wanted.android.wanted.design.actions.chip.WantedChipResource
import com.wanted.android.wanted.design.contents.contentbadge.ContentBadgeColor
import com.wanted.android.wanted.design.contents.contentbadge.ContentBadgeSize
import com.wanted.android.wanted.design.contents.contentbadge.ContentBadgeType
import com.wanted.android.wanted.design.contents.contentbadge.WantedContentBadge
import com.wanted.android.wanted.design.input.input.WantedInput
import com.wanted.android.wanted.design.input.input.WantedInputDefaults.WantedInputSize
import com.wanted.android.wanted.design.input.input.WantedInputDefaults.WantedInputVariant
import com.wanted.android.wanted.design.input.input.control.CheckBoxState
import com.wanted.android.wanted.design.input.textinput.textfield.WantedTextField
import com.wanted.android.wanted.design.input.textinput.textfield.WantedTextFieldDefaults
import com.wanted.android.wanted.design.navigations.tab.WantedTabRow
import com.wanted.android.wanted.design.theme.DesignSystemTheme
import com.wanted.android.wanted.design.util.ButtonSize
import com.wanted.android.wanted.design.util.ButtonType
import com.wanted.android.wanted.design.util.ButtonVariant
import run.thespot.semantic.core.HeadLink
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.JsonLd
import run.thespot.semantic.core.OpenGraphType
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticFontFace
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.TwitterCard
import run.thespot.semantic.core.TwitterCardType
import run.thespot.semantic.core.htmlSemantic

/**
 * Multi-route sample application built with Wanted's **Montage KMP** design system (`montage-kmp`)
 * and `compose-semantic-web`'s design-system-agnostic **Foundation Semantics Inference**
 * (`SemanticExtractionPolicy.FoundationInferred`).
 *
 * Only top-level page landmarks (`<header>`, `<nav>`, `<a>`, `<main>`, `<h1>`, `<section>`,
 * `<footer>`) carry `Modifier.htmlSemantic`. Every Montage KMP component (`WantedButton`,
 * `WantedTextField`, `WantedSearchField`, `WantedInput`, `WantedChipResource`, `WantedTabRow`,
 * `WantedContentBadge`, `Text`) is used unmodified and automatically inferred into semantic HTML5
 * and ARIA at both build-time SSG and live Wasm runtime. The sample only adds ARIA state the design
 * system does not expose itself (`selected` / `aria-pressed` on chips, `htmlFieldA11y` labels for
 * its inner text fields, and the `<form>` / dialog structure of the dashboard create flow).
 */
object SampleSite {
    const val BASE_URL: String = SampleSiteConfig.BASE_URL
    const val SCRIPT_SRC: String = "${SampleSiteConfig.BASE_PATH}/sample-app.js"

    /** Absolute URL of the 1200x630 Open Graph / Twitter card image shipped with the sample. */
    const val OG_IMAGE_URL: String = "$BASE_URL/og-cover.png"

    /**
     * Site-wide `<head>` icon links. Every route is generated as a directory index, so these resolve
     * from the deployed site root (`/compose-semantic-web/`) instead of 404ing at `/favicon.ico`.
     * The files live in `sample-app/src/wasmJsMain/resources` and are copied into the Wasm
     * distribution next to `index.html`.
     */
    val ICON_LINKS: List<HeadLink> = listOf(
        HeadLink(
            rel = "icon",
            href = "${SampleSiteConfig.BASE_PATH}/favicon.svg",
            type = "image/svg+xml",
        ),
        HeadLink(
            rel = "icon",
            href = "${SampleSiteConfig.BASE_PATH}/favicon.png",
            type = "image/png",
            sizes = "32x32",
        ),
        HeadLink(
            rel = "apple-touch-icon",
            href = "${SampleSiteConfig.BASE_PATH}/apple-touch-icon.png",
            sizes = "180x180",
        ),
    )
    const val FONT_FAMILY: String =
        "\"Pretendard\", system-ui, -apple-system, BlinkMacSystemFont, \"Segoe UI\", sans-serif"

    val FONT_FACES: List<SemanticFontFace> = run {
        val fontDir = "${SampleSiteConfig.BASE_PATH}/composeResources/com.wanted.android.wanted.design.resources/font"
        listOf(
            SemanticFontFace("Pretendard", "$fontDir/pretendard_regular.otf", weight = 400),
            SemanticFontFace("Pretendard", "$fontDir/pretendard_medium.otf", weight = 500),
            SemanticFontFace("Pretendard", "$fontDir/pretendard_semi_bold.otf", weight = 600),
            SemanticFontFace("Pretendard", "$fontDir/pretendard_bold.otf", weight = 700),
        )
    }

    val routes: List<SemanticRoute> = listOf(
        SemanticRoute(
            path = "/",
            metadata = PageMetadata(
                title = "Compose Semantic Web × Montage KMP",
                description = "Design-system-agnostic SEO, static HTML5 generation, and live Wasm hydration running Wanted's unmodified Montage KMP components.",
                canonical = "$BASE_URL/",
                ogType = OpenGraphType.Website,
                ogUrl = "$BASE_URL/",
                ogImage = OG_IMAGE_URL,
                ogSiteName = "Compose Semantic Web",
                twitter = TwitterCard(
                    card = TwitterCardType.SummaryLargeImage,
                    title = "Compose Semantic Web × Montage KMP",
                    description = "Real Montage KMP components automatically inferred into semantic HTML5 + ARIA via Compose Foundation semantics.",
                    image = OG_IMAGE_URL,
                ),
                structuredData = listOf(
                    JsonLd.WebSite(
                        name = "Compose Semantic Web × Montage KMP",
                        url = "$BASE_URL/",
                        description = "Design-system-agnostic Compose Multiplatform Web SEO and semantic HTML runtime.",
                    ),
                ),
            ),
            content = {
                val state = remember { SampleAppState(initialPath = "/") }
                SampleApp(state = state)
            },
        ),
        SemanticRoute(
            path = "/dashboard",
            metadata = PageMetadata(
                title = "Operations Dashboard — Compose Semantic Web × Montage KMP",
                description = "Interactive operations dashboard built with Montage KMP search fields, tabs, chips, switches, and validated forms.",
                canonical = "$BASE_URL/dashboard/",
                ogType = OpenGraphType.Website,
                ogUrl = "$BASE_URL/dashboard/",
                ogImage = OG_IMAGE_URL,
                ogSiteName = "Compose Semantic Web",
                twitter = TwitterCard(
                    card = TwitterCardType.SummaryLargeImage,
                    title = "Operations Dashboard — Montage KMP",
                    description = "Real-time service filtering, Montage tabs, filter chips, and validated forms with Foundation semantics inference.",
                    image = OG_IMAGE_URL,
                ),
                structuredData = listOf(
                    JsonLd.WebPage(
                        name = "Operations Dashboard",
                        url = "$BASE_URL/dashboard/",
                        description = "Interactive operations dashboard built with Wanted's Montage KMP design system.",
                    ),
                    JsonLd.BreadcrumbList(
                        listOf(
                            JsonLd.BreadcrumbItem("Home", "$BASE_URL/"),
                            JsonLd.BreadcrumbItem("Dashboard", "$BASE_URL/dashboard/"),
                        ),
                    ),
                ),
            ),
            content = {
                val state = remember { SampleAppState(initialPath = "/dashboard") }
                SampleApp(state = state)
            },
        ),
        SemanticRoute(
            path = "/about",
            metadata = PageMetadata(
                title = "About — Compose Semantic Web × Montage KMP",
                description = "How design-system-agnostic Foundation semantics inference eliminates design-system lock-in while enforcing zero cloaking.",
                canonical = "$BASE_URL/about/",
                ogType = OpenGraphType.Website,
                ogUrl = "$BASE_URL/about/",
                ogImage = OG_IMAGE_URL,
                ogSiteName = "Compose Semantic Web",
                twitter = TwitterCard(
                    card = TwitterCardType.Summary,
                    title = "About Compose Semantic Web",
                    description = "Zero-cloaking Compose Foundation semantics extraction for Montage KMP, Material 3, and custom UI kits.",
                    image = OG_IMAGE_URL,
                ),
                structuredData = listOf(
                    JsonLd.WebPage(
                        name = "About Compose Semantic Web",
                        url = "$BASE_URL/about/",
                        description = "Architecture and zero-cloaking guarantees for Compose Multiplatform Web.",
                    ),
                    JsonLd.BreadcrumbList(
                        listOf(
                            JsonLd.BreadcrumbItem("Home", "$BASE_URL/"),
                            JsonLd.BreadcrumbItem("About", "$BASE_URL/about/"),
                        ),
                    ),
                ),
            ),
            content = {
                val state = remember { SampleAppState(initialPath = "/about") }
                SampleApp(state = state)
            },
        ),
        SemanticRoute(
            path = "/guides",
            metadata = PageMetadata(
                title = "Integration Guide — Compose Semantic Web × Montage KMP",
                description = "Step-by-step guide for pairing any Compose Multiplatform design system with build-time SSG and live Foundation semantics hydration.",
                canonical = "$BASE_URL/guides/",
                ogType = OpenGraphType.Article,
                ogUrl = "$BASE_URL/guides/",
                ogImage = OG_IMAGE_URL,
                ogSiteName = "Compose Semantic Web",
                twitter = TwitterCard(
                    card = TwitterCardType.Summary,
                    title = "Montage KMP Integration Guide",
                    description = "Enable SemanticExtractionPolicy.FoundationInferred across SSG and WasmJS without modifying your design system.",
                    image = OG_IMAGE_URL,
                ),
                structuredData = listOf(
                    JsonLd.Article(
                        headline = "Integrating Montage KMP with Compose Semantic Web",
                        url = "$BASE_URL/guides/",
                        description = "How to share one commonMain Compose UI across Desktop, Android, iOS, and SEO-friendly Web.",
                        authorName = "RunTheSpot",
                        datePublished = "2026-12-04",
                    ),
                    JsonLd.BreadcrumbList(
                        listOf(
                            JsonLd.BreadcrumbItem("Home", "$BASE_URL/"),
                            JsonLd.BreadcrumbItem("Guides", "$BASE_URL/guides/"),
                        ),
                    ),
                ),
            ),
            content = {
                val state = remember { SampleAppState(initialPath = "/guides") }
                SampleApp(state = state)
            },
        ),
    )
}

@Composable
fun SampleApp(
    state: SampleAppState,
) {
    DesignSystemTheme(isDarkTheme = state.darkTheme) {
        val colors = DesignSystemTheme.colors

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.backgroundNormalAlternative),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 920.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                SiteHeader(state = state)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .htmlSemantic(tag = HtmlTag.Main, key = "site-main"),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    when (state.currentRoute) {
                        "/dashboard" -> DashboardPage(state = state)
                        "/about" -> AboutPage(state = state)
                        "/guides" -> GuidesPage(state = state)
                        else -> HomePage(state = state)
                    }
                }

                SiteFooter()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SiteHeader(state: SampleAppState) {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .htmlSemantic(tag = HtmlTag.Header, key = "site-header")
            .clip(RoundedCornerShape(16.dp))
            .background(colors.backgroundNormalNormal)
            .border(1.dp, colors.lineNormalAlternative, RoundedCornerShape(16.dp))
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Compose Semantic Web",
                    style = typography.headline1Bold,
                    color = colors.labelStrong,
                )
                WantedContentBadge(
                    text = "Montage KMP",
                    type = ContentBadgeType.Solid,
                    size = ContentBadgeSize.Small,
                    color = ContentBadgeColor.Accent,
                )
            }

            WantedInput(
                label = "Dark Mode",
                variant = WantedInputVariant.Switch,
                size = WantedInputSize.Small,
                checkBoxState = if (state.darkTheme) CheckBoxState.Checked else CheckBoxState.Unchecked,
                modifier = Modifier.semantics {
                    testTag = "theme-switch"
                    role = Role.Switch
                    toggleableState = if (state.darkTheme) ToggleableState.On else ToggleableState.Off
                },
                onCheckedChange = { state.darkTheme = it },
            )
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .htmlSemantic(tag = HtmlTag.Nav, ariaLabel = "Primary navigation", key = "site-nav"),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val navItems = listOf(
                Triple("/", "Home", "home"),
                Triple("/dashboard", "Dashboard", "dashboard"),
                Triple("/about", "About", "about"),
                Triple("/guides", "Guides", "guides"),
            )
            for ((route, label, keySuffix) in navItems) {
                val active = state.currentRoute == route
                val bg = if (active) colors.primaryNormal.copy(alpha = 0.12f) else colors.backgroundNormalAlternative
                val fg = if (active) colors.primaryNormal else colors.labelNormal
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
                        .htmlSemantic(
                            tag = HtmlTag.A,
                            href = SampleSiteLinks.href(route),
                            key = "nav-$keySuffix",
                            attributes = if (active) mapOf("aria-current" to "page") else emptyMap(),
                        )
                        .clickable { state.navigate(route) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = label,
                        style = if (active) typography.label1Bold else typography.label1Medium,
                        color = fg,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomePage(state: SampleAppState) {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Hero card
        MontageCard(
            modifier = Modifier.htmlSemantic(tag = HtmlTag.Section, key = "home-hero"),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WantedContentBadge(
                    text = "FoundationInferred",
                    type = ContentBadgeType.Solid,
                    size = ContentBadgeSize.Small,
                    color = ContentBadgeColor.Accent,
                )
                WantedContentBadge(
                    text = "Zero Cloaking",
                    type = ContentBadgeType.Outlined,
                    size = ContentBadgeSize.Small,
                    color = ContentBadgeColor.Neutral,
                )
                WantedContentBadge(
                    text = "Unmodified Montage KMP",
                    type = ContentBadgeType.Outlined,
                    size = ContentBadgeSize.Small,
                    color = ContentBadgeColor.Neutral,
                )
            }

            Text(
                text = "One commonMain UI, Universal Web Semantics",
                style = typography.title1Bold,
                color = colors.labelStrong,
                modifier = Modifier.htmlSemantic(tag = HtmlTag.H1, key = "home-h1"),
            )

            Text(
                text = "Every button, text field, checkbox, switch, chip, and tab on this page is a real Wanted Montage KMP component. Compose Semantic Web reads Compose Foundation semantics directly to emit static HTML5, ARIA attributes, and IME-safe live hydration — with zero changes to the design system.",
                style = typography.body1Regular,
                color = colors.labelNeutral,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                WantedButton(
                    text = "Increment Count (${state.clickCount})",
                    type = ButtonType.PRIMARY,
                    variant = ButtonVariant.SOLID,
                    size = ButtonSize.MEDIUM,
                    modifier = Modifier.semantics { testTag = "home-counter-btn" },
                    onClick = { state.clickCount++ },
                )
                WantedButton(
                    text = "Open Dashboard",
                    type = ButtonType.PRIMARY,
                    variant = ButtonVariant.OUTLINED,
                    size = ButtonSize.MEDIUM,
                    modifier = Modifier.semantics { testTag = "home-open-dashboard" },
                    onClick = { state.navigate("/dashboard") },
                )
                WantedButton(
                    text = "Reset",
                    type = ButtonType.ASSISTIVE,
                    variant = ButtonVariant.OUTLINED,
                    size = ButtonSize.MEDIUM,
                    enabled = state.clickCount > 0 || state.greetingName.isNotEmpty(),
                    modifier = Modifier.semantics { testTag = "home-reset-btn" },
                    onClick = {
                        state.clickCount = 0
                        state.greetingName = ""
                    },
                )
            }
        }

        // Interactive Montage KMP Showcase
        MontageCard(
            modifier = Modifier.htmlSemantic(tag = HtmlTag.Section, key = "home-playground"),
        ) {
            Text(
                text = "Interactive Montage KMP Playground",
                style = typography.heading1Bold,
                color = colors.labelStrong,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Inspect the page HTML or interact via keyboard/screen reader: every control below carries zero Modifier.htmlSemantic calls.",
                style = typography.body2Regular,
                color = colors.labelAlternative,
            )

            WantedTextField(
                text = state.greetingName,
                title = "Live Greeting (Korean / CJK IME Safe)",
                placeholder = "Type your name or Korean text...",
                description = if (state.greetingName.isBlank()) {
                    "Backed by BasicTextField EditableText + SemanticsActions.SetText."
                } else {
                    "Synced Compose state: Hello, ${state.greetingName}!"
                },
                status = if (state.greetingName.isNotBlank()) {
                    WantedTextFieldDefaults.Status.Positive
                } else {
                    WantedTextFieldDefaults.Status.Normal
                },
                rightButton = if (state.greetingName.isNotEmpty()) "Clear" else null,
                onClickRightButton = { state.greetingName = "" },
                modifier = Modifier.semantics { testTag = "home-greeting-field" },
                onValueChange = { state.greetingName = it },
            )

            HorizontalDivider(color = colors.lineNormalAlternative)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Montage Controls & Filter Chips",
                    style = typography.headline2Bold,
                    color = colors.labelStrong,
                    modifier = Modifier.semantics { heading() },
                )

                WantedInput(
                    label = "Enable semantic release alerts",
                    variant = WantedInputVariant.Switch,
                    size = WantedInputSize.Medium,
                    checkBoxState = if (state.notificationsEnabled) CheckBoxState.Checked else CheckBoxState.Unchecked,
                    modifier = Modifier.semantics {
                        testTag = "home-alerts-switch"
                        role = Role.Switch
                        toggleableState = if (state.notificationsEnabled) ToggleableState.On else ToggleableState.Off
                    },
                    onCheckedChange = { state.notificationsEnabled = it },
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val categories = listOf("All", "Foundation", "Montage KMP", "Material 3")
                    for (category in categories) {
                        // Montage's WantedChipResource paints `isActive` but exposes no selection
                        // state, so the chip declares it: `Modifier.semantics { selected }` becomes
                        // `aria-pressed` on the inferred <button>.
                        WantedChipResource(
                            text = category,
                            size = ChipSize.Medium,
                            variant = ChipVariant.Outlined,
                            isActive = state.selectedCategory == category,
                            modifier = Modifier.semantics {
                                testTag = "chip-${category.lowercase().replace(' ', '-')}"
                                selected = state.selectedCategory == category
                            },
                            onClick = { state.selectedCategory = category },
                        )
                    }
                }
            }

            HorizontalDivider(color = colors.lineNormalAlternative)

            val tabs = listOf("Overview", "Semantics Map", "Runtime")
            WantedTabRow(
                itemSize = tabs.size,
                selectedTabIndex = state.homeTabIndex,
                modifier = Modifier.fillMaxWidth(),
                onClickItem = { state.homeTabIndex = it },
                content = { index -> tabs[index] },
            )

            val tabDescription = when (state.homeTabIndex) {
                1 -> "BasicTextField -> <input> + SetText IME; clickable/WantedButton -> <button> + OnClick; triStateToggleable/WantedCheckBox -> role=\"checkbox\" + aria-checked; heading() -> <h2>; Text -> <p>."
                2 -> "Build-time JVM SSG and browser Wasm both run headless Compose UI (FoundationInferred) and render directly into visible semantic HTML5 + CSS inside #semantic-root with zero <canvas> and zero Shadow Root."
                else -> "Selected filter: ${state.selectedCategory} · Alerts: ${if (state.notificationsEnabled) "On" else "Off"} · Clicks: ${state.clickCount}. Share one commonMain UI across Desktop, Mobile, and Web."
            }
            Text(
                text = tabDescription,
                style = typography.body2Regular,
                color = colors.labelNeutral,
                modifier = Modifier.semantics { testTag = "home-tab-body" },
            )
        }
    }
}

@Composable
fun AboutPage(state: SampleAppState) {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        MontageCard(
            modifier = Modifier.htmlSemantic(tag = HtmlTag.Section, key = "about-hero"),
        ) {
            WantedContentBadge(
                text = "Architecture",
                type = ContentBadgeType.Solid,
                size = ContentBadgeSize.Small,
                color = ContentBadgeColor.Accent,
            )
            Text(
                text = "About Compose Semantic Web",
                style = typography.title1Bold,
                color = colors.labelStrong,
                modifier = Modifier.htmlSemantic(tag = HtmlTag.H1, key = "about-h1"),
            )
            Text(
                text = "Compose Multiplatform renders pixels onto a WebGL canvas via Skia, which leaves search crawlers and initial page loads without semantic HTML. Compose Semantic Web bridges that gap at the Compose Foundation layer so any design system works out of the box.",
                style = typography.body1Regular,
                color = colors.labelNeutral,
            )
        }

        MontageCard(
            modifier = Modifier.htmlSemantic(tag = HtmlTag.Section, key = "about-pillars"),
        ) {
            Text(
                text = "Core Guarantees",
                style = typography.heading1Bold,
                color = colors.labelStrong,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "1. Design-System Agnostic: FoundationSemanticsMapper reads standard Compose Foundation SemanticsProperties and SemanticsActions emitted by Montage KMP, Material 3, and custom kits.",
                style = typography.body2Regular,
                color = colors.labelNormal,
            )
            Text(
                text = "2. Zero Cloaking: #semantic-root is never hidden with display: none, visibility: hidden, or aria-hidden=\"true\", and stays synchronized with live application state.",
                style = typography.body2Regular,
                color = colors.labelNormal,
            )
            Text(
                text = "3. Zero-Canvas DOM-First Live Renderer: attachSemanticFoundationDomRenderer runs Compose UI headlessly and renders live, DevTools-editable semantic HTML5 + CSS directly into #semantic-root with zero <canvas> and zero Shadow Root.",
                style = typography.body2Regular,
                color = colors.labelNormal,
            )
            WantedButton(
                text = "Read Integration Guide",
                type = ButtonType.PRIMARY,
                variant = ButtonVariant.SOLID,
                size = ButtonSize.MEDIUM,
                onClick = { state.navigate("/guides") },
            )
        }
    }
}

@Composable
fun GuidesPage(state: SampleAppState) {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        MontageCard(
            modifier = Modifier.htmlSemantic(tag = HtmlTag.Section, key = "guides-hero"),
        ) {
            WantedContentBadge(
                text = "Guide",
                type = ContentBadgeType.Solid,
                size = ContentBadgeSize.Small,
                color = ContentBadgeColor.Accent,
            )
            Text(
                text = "Using Montage KMP with Semantic Web",
                style = typography.title1Bold,
                color = colors.labelStrong,
                modifier = Modifier.htmlSemantic(tag = HtmlTag.H1, key = "guides-h1"),
            )
            Text(
                text = "Follow three minimal steps to ship an SEO-ready web app from the exact same commonMain Montage KMP UI you run on Desktop, Android, and iOS.",
                style = typography.body1Regular,
                color = colors.labelNeutral,
            )
        }

        MontageCard(
            modifier = Modifier.htmlSemantic(tag = HtmlTag.Section, key = "guides-steps"),
        ) {
            Text(
                text = "Step 1 — Hoist Shared State in commonMain",
                style = typography.heading2Bold,
                color = colors.labelStrong,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Author your screens once with DesignSystemTheme and unmodified Montage KMP components. Add Modifier.htmlSemantic only for top-level page landmarks like <header>, <nav>, <main>, and <h1>.",
                style = typography.body2Regular,
                color = colors.labelNeutral,
            )

            Text(
                text = "Step 2 — Enable FoundationInferred in SSG",
                style = typography.heading2Bold,
                color = colors.labelStrong,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Set extractionPolicy = SemanticExtractionPolicy.FoundationInferred in HtmlRenderOptions so :semantic-gradle-plugin emits clean HTML5, OpenGraph, JSON-LD, sitemap.xml, and robots.txt at build time.",
                style = typography.body2Regular,
                color = colors.labelNeutral,
            )

            Text(
                text = "Step 3 — Attach Foundation Mirror Alongside ComposeViewport",
                style = typography.heading2Bold,
                color = colors.labelStrong,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = "Mount ComposeViewport and call attachSemanticFoundationMirror with the same state holder so live clicks, tabs, and Korean/CJK IME text inputs stay synchronized.",
                style = typography.body2Regular,
                color = colors.labelNeutral,
            )

            WantedButton(
                text = "Back to Playground",
                type = ButtonType.PRIMARY,
                variant = ButtonVariant.OUTLINED,
                size = ButtonSize.MEDIUM,
                onClick = { state.navigate("/") },
            )
        }
    }
}

@Composable
internal fun MontageCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = DesignSystemTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(colors.backgroundNormalNormal)
            .border(1.dp, colors.lineNormalAlternative, RoundedCornerShape(16.dp))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
private fun SiteFooter() {
    val colors = DesignSystemTheme.colors
    val typography = DesignSystemTheme.typography
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .htmlSemantic(tag = HtmlTag.Footer, key = "site-footer"),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Built with Compose Multiplatform, Wanted Montage KMP, and compose-semantic-web.",
            style = typography.caption1Regular,
            color = colors.labelAssistive,
        )
    }
}
