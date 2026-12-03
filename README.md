# compose-semantic-web

[![verify](https://github.com/run-spot/compose-semantic-web/actions/workflows/verify.yml/badge.svg)](https://github.com/run-spot/compose-semantic-web/actions/workflows/verify.yml)

Semantic HTML, SEO, and accessibility for Compose Multiplatform Web (Wasm).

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

**M0 + M1 + M2 implemented.** Declaration API, shared DOM model/differ, and semantics extractor
(`:semantic-core`), headless `ImageComposeScene` capture and HTML rendering (`:semantic-ssg`), and
browser hydration, incremental patching, and activation bridge (`:semantic-runtime-wasm`) with JVM,
Android host, and headless Chrome Wasm tests.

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

### What is in the box

| Module | Target | Contents |
| --- | --- | --- |
| `:semantic-core` | KMP: android, iosArm64, iosSimulatorArm64, jvm, wasmJs | `HtmlTag`, `HtmlSemanticSpec`, `HtmlSemanticPropertyKey`, `Modifier.htmlSemantic`, `SemanticsTreeExtractor` (`extract`, `extractWithIndex`), `HtmlSemanticNode` (`signature`), `SemanticId`, `HtmlAttributePolicy`, `HtmlSemanticAttributes`, `HtmlSemanticDomModel`, `SemanticDomDiff`, `SemanticHydration`, `SemanticRoute`/`PageMetadata`, `SafeUrl` |
| `:semantic-ssg` | KMP: jvm | headless `ImageComposeScene` capture (`HeadlessSemanticComposition`), `SemanticHtmlRenderer`, `SemanticSiteGenerator` |
| `:semantic-runtime-wasm` | KMP: wasmJs (browser) | `SemanticDomTreeReader`, `SemanticDomPatcher`, `SemanticActivationBridge`, `SemanticWebRuntime`, `attachSemanticRuntime` (`SemanticRuntimeHandle`) |

### Roadmap

- **M0 — declaration contract** (`:semantic-core`): tags, specs, `SemanticsPropertyKey` modifier,
  `SemanticsTreeExtractor`, node model, deterministic ids, routes and metadata. *Done.*
- **M1 — headless SSG** (`:semantic-ssg`): off-screen `ImageComposeScene` capture, HTML5 serializer,
  escaping, safe URLs, per-route static documents. *Done.*
- **M2 — Wasm runtime** (`:semantic-runtime-wasm`): `data-cmp-id` hydration, incremental DOM patches
  driven by the host's `SemanticsOwner`, `OnClick` activation bridge for keyboard and screen readers. *Done.*
- **M3 — SEO and routing polish**: `sitemap.xml`, `robots.txt`, OpenGraph/JSON-LD helpers, sample Wasm app
  measured with Lighthouse (accessibility and SEO 90+) and Rich Results.
- **M4 — optional Ktor SSR** (`:semantic-ssr-ktor`): the same headless engine on the server for routes
  that need live data in the first response.

## For agents

Start at [`AGENTS.md`](AGENTS.md). It maps the modules and states the invariants that must not be
broken. Each module directory carries its own `AGENTS.md` with entry points, responsibilities, and
verification commands.

~~~bash
./gradlew :semantic-core:jvmTest :semantic-ssg:jvmTest   # focused JVM loop
./gradlew :semantic-runtime-wasm:wasmJsBrowserTest       # Wasm browser tests
./gradlew check                                          # everything CI runs
~~~

## Design notes

- [Architecture](docs/architecture.md) — semantics extraction, headless SSG, hydration, and runtime
  patching in detail.
- The canvas stays visible and the semantic DOM is never cloaked (`display: none`,
  `visibility: hidden`, `aria-hidden`): the document is a real, readable document, not a decoy.

## License

Apache License 2.0. See [LICENSE](LICENSE).
