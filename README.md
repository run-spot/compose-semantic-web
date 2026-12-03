# compose-semantic-web

[![verify](https://github.com/run-spot/compose-semantic-web/actions/workflows/verify.yml/badge.svg)](https://github.com/run-spot/compose-semantic-web/actions/workflows/verify.yml)

Semantic HTML, SEO, and accessibility for Compose Multiplatform Web (Wasm).

**Live demo:** <https://run-spot.github.io/compose-semantic-web/> — the `:sample-app` routes generated
at build time and deployed to GitHub Pages by `.github/workflows/pages.yml`.

`compose-semantic-web` keeps a Compose Multiplatform app's source code as it is and still gives the
web build what crawlers and assistive technology need: real HTML elements (`<h1>`, `<nav>`,
`<article>`, `<a href>`), page metadata, and a DOM the browser can read — before a single line of
WebAssembly runs.

## The problem

Compose Multiplatform for Web draws the whole app into one Skia `<canvas>`. The served document has
no headings, no links, no landmarks, and no text outside the binary. Search engines that read the
initial HTML see an empty canvas, and screen readers and keyboard navigation have nothing to walk.

## The solution

Three stages, one modifier on standard Compose UI:

```text
┌──────────────────────────────────────────────────────────────────────┐
│ commonMain: standard Compose UI + Modifier.htmlSemantic(...)         │
└───────────────────────────────────┬──────────────────────────────────┘
                                    │  HtmlSemanticPropertyKey
                                    ▼
┌──────────────────────────────────────────────────────────────────────┐
│ Compose semantics tree: SemanticsNode / SemanticsOwner               │
│ the same tree Android, iOS, desktop and Wasm accessibility read      │
└───────────────────────────────────┬──────────────────────────────────┘
                                    │  SemanticsTreeExtractor (pure)
                                    ▼
┌──────────────────────────────────────────────────────────────────────┐
│ :semantic-ssg (JVM): ImageComposeScene → SemanticsOwner              │
│ → HtmlSemanticNode tree with deterministic data-cmp-id               │
│ → SemanticHtmlRenderer → dist/index.html                             │
└───────────────────────────────────┬──────────────────────────────────┘
                                    ▼
   dist/index.html (crawler-visible)  +  <canvas id="ComposeTarget">
```

1. **Declare** — `Modifier.htmlSemantic(HtmlTag.H1)` writes an `HtmlSemanticSpec` into Compose's own
   semantics tree via `SemanticsPropertyKey`. There are no wrapper composables: every standard
   Compose UI layout and text element (`Column`, `Row`, `Box`, `BasicText`, `Image`, `clickable`) is
   usable as-is.
2. **Extract** — at build time the SSG runs each route's `@Composable` UI inside an off-screen
   `ImageComposeScene`, reads `SemanticsOwner.unmergedRootSemanticsNode`, and converts it with
   `SemanticsTreeExtractor` into an `HtmlSemanticNode` tree with deterministic `data-cmp-id` values.
3. **Serialize** — the renderer writes plain HTML5 with `<title>`, description, canonical, OpenGraph,
   JSON-LD, the extracted tree inside `<div id="semantic-root">`, and the canvas the app boots into.

The Wasm runtime (`:semantic-runtime-wasm`) reads the host's `SemanticsOwner` in the browser,
hydrates the static `#semantic-root` DOM in place without rebuilding it, patches only what changed
as state updates, and forwards click/keyboard activations back to Compose `OnClick` actions.

## Status

**M0 + M1 + M2 + M3 implemented.** Declaration API, shared DOM model/differ, semantics extractor,
and pure-Kotlin SEO generators (`:semantic-core`), headless `ImageComposeScene` capture, HTML5/SEO
rendering, site generation, and CLI (`:semantic-ssg`), browser hydration, incremental patching, and
activation bridge (`:semantic-runtime-wasm`), the standalone Gradle plugin
(`:semantic-gradle-plugin`), and a multi-route Compose Multiplatform sample (`:sample-app`) verified
with JVM, Android host, Gradle TestKit, and headless Chrome Wasm tests.

## For humans

### Quick start

```bash
# Build and test everything (JDK 17)
./gradlew check
```

Annotate standard Compose UI composables with `Modifier.htmlSemantic(...)` — there are no wrapper
composables, so every Compose UI layout and text element works as-is:

```kotlin
val route = SemanticRoute(
    path = "/",
    metadata = PageMetadata(
        title = "Compose Semantic Web",
        description = "Semantic HTML for Compose Multiplatform Web.",
        canonical = "https://example.com/",
        ogTags = mapOf("og:type" to "website"),
    ),
) {
    Column {
        Column(Modifier.htmlSemantic(HtmlTag.Header)) {
            BasicText("Semantic HTML for Compose apps", Modifier.htmlSemantic(HtmlTag.H1))
            Row(Modifier.htmlSemantic(HtmlTag.Nav)) {
                BasicText("Home", Modifier.htmlSemantic(HtmlTag.A, href = "/").clickable { })
            }
        }
        Column(Modifier.htmlSemantic(HtmlTag.Main)) {
            BasicText(
                "The canvas stays. The document becomes readable.",
                Modifier.htmlSemantic(HtmlTag.P),
            )
            Column(Modifier.htmlSemantic(HtmlTag.Section, ariaLabel = "Features")) {
                BasicText("Features", Modifier.htmlSemantic(HtmlTag.H2))
                Column(Modifier.htmlSemantic(HtmlTag.Ul)) {
                    BasicText("Deterministic data-cmp-id", Modifier.htmlSemantic(HtmlTag.Li))
                    BasicText("Headless SSG", Modifier.htmlSemantic(HtmlTag.Li))
                    BasicText("Safe URLs", Modifier.htmlSemantic(HtmlTag.Li))
                }
            }
        }
    }
}

val html = SemanticHtmlRenderer().renderRoute(route)          // one document as a String
SemanticSiteGenerator.generate(listOf(route), Paths.get("build/dist"))   // dist/index.html
```

### Runtime hydration (`wasmJs`)

Attach `:semantic-runtime-wasm` to a host-owned `SemanticsOwner` (in Compose 1.12.1 on `wasmJs`,
`ComposeViewport` does not expose its `SemanticsOwner`, so the host supplies an owner from a scene
such as `ImageComposeScene`):

```kotlin
val owner = scene.semanticsOwners.first()
val handle = attachSemanticRuntime(
    owner = owner,
    document = kotlinx.browser.document,
    options = SemanticRuntimeOptions(rootElementId = "semantic-root"),
)

// Optional explicit sync after rendering a frame; requestAnimationFrame also syncs automatically.
handle.syncNow()

// On teardown:
handle.close()
```

### Static site and SEO (`:semantic-gradle-plugin`)

Implement `SemanticSiteProvider` in your application's `jvmMain` source set to declare routes,
sitemap options, and `robots.txt` rules:

```kotlin
class SampleSiteProvider : SemanticSiteProvider {
    override fun createSite(baseUrl: String): SemanticSiteSpec = SemanticSiteSpec(
        baseUrl = baseUrl,
        routes = SampleSite.routes,
        renderOptions = HtmlRenderOptions(scriptSrc = "sample-app.js"),
        sitemap = SitemapOptions(
            lastModified = "2026-12-03",
            changeFrequency = SitemapChangeFrequency.Weekly,
            priority = 0.8,
        ),
        robots = RobotsTxtConfig(
            rules = listOf(RobotsRule(allow = listOf("/"), disallow = listOf("/admin"))),
        ),
    )
}
```

Apply `run.thespot.compose.semantic` in `build.gradle.kts` and point it at your provider and JVM
classpath:

```kotlin
plugins {
    id("run.thespot.compose.semantic")
}

semanticWeb {
    providerClass.set("run.thespot.semantic.sample.SampleSiteProvider")
    // Absolute URL the site is published at. Hosting under a sub-path (`https://<user>.github.io/<repo>`)
    // is supported: the path prefix drives canonical/sitemap URLs, navigation links, and the script tag.
    baseUrl.set("https://compose-semantic-web.example")
    scriptSrc.set("sample-app.js")
    siteClasspath.from(kotlin.jvm().compilations.getByName("main").output.allOutputs)
    siteClasspath.from(configurations["jvmRuntimeClasspath"])
    mergeIntoWasmDist.set(true) // optional: overlay output after wasmJsBrowserProductionWebpack
}
```

Running `./gradlew generateSemanticHtml` writes per-route `index.html` files (with automatic
`canonical` and `og:url` defaults, Open Graph, Twitter Cards, and escaped schema.org JSON-LD),
`sitemap.xml`, and `robots.txt` (defaulting `Sitemap:` to `<baseUrl>/sitemap.xml`) into
`build/semantic-site/`.

### What is in the box

| Module | Target | Contents |
| --- | --- | --- |
| `:semantic-core` | KMP: android, iosArm64, iosSimulatorArm64, jvm, wasmJs | `HtmlTag`, `HtmlSemanticSpec`, `HtmlSemanticPropertyKey`, `Modifier.htmlSemantic`, `SemanticsTreeExtractor` (`extract`, `extractWithIndex`), `HtmlSemanticNode` (`signature`), `SemanticId`, `HtmlAttributePolicy`, `HtmlSemanticAttributes`, `HtmlSemanticDomModel`, `SemanticDomDiff`, `SemanticHydration`, `SemanticRoute`/`PageMetadata`, `OpenGraphType`, `TwitterCard`, `JsonLd`, `SitemapGenerator`, `RobotsTxtGenerator`, `SafeUrl` |
| `:semantic-ssg` | KMP: jvm | headless `ImageComposeScene` capture (`HeadlessSemanticComposition`), `SemanticHtmlRenderer`, `SemanticSiteGenerator`, `SemanticSiteSpec`/`SitemapOptions`/`SemanticSiteProvider`, `SemanticSiteCli` |
| `:semantic-runtime-wasm` | KMP: wasmJs (browser) | `SemanticDomTreeReader`, `SemanticDomPatcher`, `SemanticActivationBridge`, `SemanticWebRuntime`, `attachSemanticRuntime` (`SemanticRuntimeHandle`) |
| `:semantic-gradle-plugin` | Gradle plugin (included build, JVM) | `run.thespot.compose.semantic` plugin (`SemanticWebPlugin`, `SemanticWebExtension`, `GenerateSemanticHtmlTask`, `MergeSemanticSiteTask`) |
| `:sample-app` | KMP: jvm, wasmJs | Multi-route (`/`, `/about`, `/guides`) Compose app generating static HTML + SEO files and hydrating real SSG markup in headless Chrome |

### Roadmap

- **M0 — declaration contract** (`:semantic-core`): tags, specs, `SemanticsPropertyKey` modifier,
  `SemanticsTreeExtractor`, node model, deterministic ids, routes and metadata. *Done.*
- **M1 — headless SSG** (`:semantic-ssg`): off-screen `ImageComposeScene` capture, HTML5 serializer,
  escaping, safe URLs, per-route static documents. *Done.*
- **M2 — Wasm runtime** (`:semantic-runtime-wasm`): `data-cmp-id` hydration, incremental DOM patches
  driven by the host's `SemanticsOwner`, `OnClick` activation bridge for keyboard and screen readers. *Done.*
- **M3 — SEO, site generation, Gradle plugin, and sample app**: `sitemap.xml` and `robots.txt`
  generators, Open Graph/Twitter Card/JSON-LD builders, `SemanticSiteSpec` + `SemanticSiteCli`,
  `:semantic-gradle-plugin` (verified with TestKit), and multi-route `:sample-app` (verified with
  JVM HTML/XML/JSON-LD checks and real SSG markup hydration in headless Chrome; Lighthouse and Rich
  Results scores are not claimed until measured against a deployed build). *Done.*
- **M4 — optional Ktor SSR** (`:semantic-ssr-ktor`): the same headless engine on the server for routes
  that need live data in the first response.

## For agents

Start at [`AGENTS.md`](AGENTS.md). It maps the modules and states the invariants that must not be
broken. Each module directory carries its own `AGENTS.md` with entry points, responsibilities, and
verification commands.

~~~bash
./gradlew :semantic-core:jvmTest :semantic-ssg:jvmTest        # focused JVM loop
./gradlew :semantic-gradle-plugin:test                        # Gradle TestKit suite
./gradlew :semantic-runtime-wasm:wasmJsBrowserTest            # Wasm runtime browser tests
./gradlew :sample-app:jvmTest :sample-app:wasmJsBrowserTest   # sample SSG + browser hydration
./gradlew check                                               # all root-build checks
~~~

## Design notes

- [Architecture](docs/architecture.md) — semantics extraction, headless SSG, hydration, and runtime
  patching in detail.
- The canvas stays visible and the semantic DOM is never cloaked (`display: none`,
  `visibility: hidden`, `aria-hidden`): the document is a real, readable document, not a decoy.

## License

Apache License 2.0. See [LICENSE](LICENSE).
