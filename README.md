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

Three stages, one declaration API:

```text
            ┌──────────────────────────────────────────────────────────────┐
            │  commonMain: Modifier.htmlSemantic(...) + semantic primitives │
            └───────────────────────────────┬──────────────────────────────┘
                                            │ HtmlSemanticSpec
        ┌───────────────────────────────────┴────────────────────────────────┐
        │                                                                    │
┌───────▼─────────────────────────┐                        ┌─────────────────▼──────────────┐
│ :semantic-ssg (build time, JVM) │                        │ :semantic-runtime-wasm (M2)    │
│ Headless Recomposer + Applier   │                        │ Hydration + incremental DOM    │
│ → HtmlSemanticNode tree         │                        │ patch against #semantic-root   │
│ → static HTML5 + <head> meta    │                        │ → live DOM mirrors Compose     │
└───────┬─────────────────────────┘                        └─────────────────┬──────────────┘
        │                                                                    │
        └───────────────► dist/index.html (crawler-visible) ◄────────────────┘
                                    + <canvas id="ComposeTarget">
```

1. **Declare** — `Modifier.htmlSemantic(HtmlTag.H1)` and the semantic primitives mark the meaning of a
   composable. On Android, iOS, desktop, and Wasm this is inert data: no layout change, no draw cost.
2. **Extract** — at build time the SSG runs each route's root composable once in a headless
   `Recomposer` with a custom `AbstractApplier`, and collects the semantic tree with deterministic
   `data-cmp-id` values.
3. **Serialize** — the renderer writes plain HTML5 with `<title>`, description, canonical, OpenGraph,
   JSON-LD, the extracted tree inside `<div id="semantic-root">`, and the canvas the app boots into.

The runtime stage (M2) hydrates the static DOM instead of rebuilding it, then patches only what
changed as state updates.

## Status

**M0 + M1 implemented.** Declaration API (`:semantic-core`), headless extraction and HTML rendering
(`:semantic-ssg`), unit and end-to-end tests. Runtime hydration and DOM patching are the next
milestone; no Wasm runtime module exists yet.

## For humans

### Quick start

```bash
# Build and test everything (JDK 17)
./gradlew check
```

Describe a page with the semantic primitives and render it to HTML:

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
    Header { Nav { A(href = "/", text = "Home"); A(href = "/about", text = "About") } }
    Main {
        H1("Semantic HTML for Compose apps")
        P("The canvas stays. The document becomes readable.")
        Section(modifier = Modifier.htmlSemantic(HtmlTag.Section, ariaLabel = "Features")) {
            H2("Features")
            Ul { Li("Deterministic data-cmp-id"); Li("Headless SSG"); Li("Safe URLs") }
        }
    }
}

val html = SemanticHtmlRenderer().renderRoute(route)          // one document as a String
SemanticSiteGenerator.generate(listOf(route), Paths.get("build/dist"))   // dist/index.html
```

### What is in the box

| Module | Target | Contents |
| --- | --- | --- |
| `:semantic-core` | KMP: android, iosArm64, iosSimulatorArm64, jvm, wasmJs | `HtmlTag`, `HtmlSemanticSpec`, `Modifier.htmlSemantic`, node model and deterministic ids, `SemanticRoute`/`PageMetadata`, `SafeUrl`, semantic primitives |
| `:semantic-ssg` | jvm | headless `Recomposer` capture, `SemanticHtmlRenderer`, `SemanticSiteGenerator` |

### Roadmap

- **M0 — declaration contract** (`:semantic-core`): tags, specs, modifier, node model, deterministic
  ids, routes and metadata. *Done.*
- **M1 — headless SSG** (`:semantic-ssg`): one-frame headless composition, HTML5 serializer, escaping,
  safe URLs, per-route static documents. *Done.*
- **M2 — Wasm runtime** (`:semantic-runtime-wasm`): `data-cmp-id` hydration, incremental DOM patches on
  recomposition, click/focus bridge for keyboard and screen readers.
- **M3 — SEO and routing polish**: `sitemap.xml`, `robots.txt`, OpenGraph/JSON-LD helpers, sample Wasm app
  measured with Lighthouse (accessibility and SEO 90+) and Rich Results.
- **M4 — optional Ktor SSR** (`:semantic-ssr-ktor`): the same headless engine on the server for routes
  that need live data in the first response.

## For agents

Start at [`AGENTS.md`](AGENTS.md). It maps the modules and states the invariants that must not be
broken. Each module directory carries its own `AGENTS.md` with entry points, responsibilities, and
verification commands.

~~~bash
./gradlew :semantic-core:jvmTest :semantic-ssg:test   # focused loop
./gradlew check                                       # everything CI runs
~~~

## Design notes

- [Architecture](docs/architecture.md) — SSG, hydration, and runtime patching in detail.
- The canvas stays visible and the semantic DOM is never cloaked (`display: none`,
  `visibility: hidden`, `aria-hidden`): the document is a real, readable document, not a decoy.

## License

Apache License 2.0. See [LICENSE](LICENSE).
