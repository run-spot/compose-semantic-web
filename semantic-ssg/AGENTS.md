# `:semantic-ssg`

## Role

`semantic-ssg` is the build-time half of the pipeline. It is a Kotlin Multiplatform module with a
single `jvm()` target. It composes a route's real `@Composable` UI inside an off-screen
`androidx.compose.ui.ImageComposeScene`, reads Compose's own `SemanticsOwner`, extracts the
`HtmlSemanticNode` tree via `SemanticsTreeExtractor`, assigns deterministic ids, and serializes the
result into a complete HTML5 document: `<head>` metadata, the semantic tree inside `#semantic-root`,
and the canvas element the Wasm app boots into.

It runs on the JVM at build time and inside any JVM HTTP server for SSR using a headless CPU Skia
surface with no display or windowing system. It never runs in the browser.

## Entry points

- `HeadlessSemanticComposition.kt` — `capture(content)` boots an `ImageComposeScene`, renders frames
  until invalidations settle (at least one frame, bounded), extracts from
  `scene.semanticsOwners.firstOrNull()` via `SemanticsTreeExtractor.extract`, assigns ids with
  `SemanticId.assign`, snapshots the tree, and closes the scene in `finally`. `captureSuspended`
  wraps `content` in `SemanticAsyncBoundary` backed by a `SemanticAsyncCoordinator` and pumps frames
  until both pending `rememberSemanticAsyncState` loaders and scene invalidations settle (bounded by
  `timeoutMillis` and a maximum pass count).
- `SemanticCssExtractor.kt` — pure, deterministic critical CSS generator producing zero-cloaking base
  layout rules for `#semantic-root` and `#ComposeTarget` plus sanitized `[data-cmp-id="..."]` rules
  from `HtmlSemanticNode.bounds` and `HtmlSemanticSpec.style` (`SemanticStyleHint`), with
  locale-independent pixel formatting and `</style>` breakout neutralization.
- `SemanticHtmlRenderer.kt` — `render(tree, metadata)` and `renderRoute(route)` produce the document;
  `HtmlRenderOptions` carries `lang`, element ids, the app script source, and `includeCriticalCss`
  (defaults to `false`; when `true`, inlines `<style id="semantic-critical-css">` inside `<head>`).
  Renders tagged nodes, inline/block bare text nodes, and transparent roots.
- `SemanticSsrEngine.kt` — pure-JVM, framework-agnostic SSR engine (`SsrRequest`, `SsrResponse`,
  `SsrCacheStatus`, `SsrCachePolicy`, `SsrRouteParams`, `SsrRouteDefinition`) supporting static and
  parameterized routes (`/about`, `/posts/{id}`, `/docs/{section}/{slug}`), async capture via
  `captureSuspended`, critical CSS inlining, deterministic SHA-256 `ETag` with conditional `304 Not
  Modified`, `Semaphore`-bounded render concurrency, LRU caching with `max-age` and deduplicated
  background `stale-while-revalidate`, and an injectable `clockMillis` time source.
- `SemanticSiteSpec.kt` — `SitemapOptions`, `SemanticSiteSpec`, `SiteGenerationResult`, and the
  `SemanticSiteProvider` interface implemented by application JVM source sets.
- `SemanticSiteGenerator.kt` — `generate(routes, outputDirectory)` writes `index.html`,
  `about/index.html`, `posts/1/index.html`, and `generate(site, outputDirectory)` additionally
  defaults `canonical`/`og:url` per route and writes `sitemap.xml` and `robots.txt`.
- `cli/SemanticSiteCli.kt` — CLI entry point (`main` / `run`) invoked by `:semantic-gradle-plugin`
  in a JVM subprocess on the application's runtime classpath to load `SemanticSiteProvider` and
  generate the full static site.

## Dependencies

- Depends on: `:semantic-core` (api), `kotlinx-coroutines-core`, and `compose.desktop.currentOs`
  (provided by the `org.jetbrains.compose` plugin for `ImageComposeScene` and CPU Skiko).
- Test dependencies: `kotlin("test")`, `kotlinx-coroutines-test`, and `compose.foundation` for real
  Compose UI layouts (`Column`, `Row`, `Box`, `BasicText`, `BasicTextField`, `Image`, `clickable`).
- Depended on by: applications' build scripts, and at M3 the Gradle plugin that wires rendered routes
  into the Wasm distribution.

## Module rules

- Always close `ImageComposeScene` (and rendered `org.jetbrains.skia.Image` instances) in `finally`
  so off-screen Skia resources never leak; return a detached `snapshot()`.
- Note that `SemanticsConfiguration` has no `getOrNull`: read semantics keys with
  `config.getOrElseNullable(key) { null }`.
- Serialization delegates attribute ordering/filtering and child projection to `:semantic-core`'s
  `HtmlSemanticAttributes`, `HtmlSemanticDomModel`, and `HtmlAttributePolicy` so SSG output and the
  Wasm runtime patcher share one exact DOM model. Output stays pure and repeatable: fixed attribute
  order (`data-cmp-id`, `role`, `aria-label`, `href`/`src`, `alt`, `type`, `placeholder`, `value`,
  then sorted custom attributes), two-space indentation, transparent containers spliced into their
  parent, bare text nodes collapsed inline when a tagged node has no tagged descendants or emitted on
  indented lines in block form, trailing newline.
- Every value that reaches the document is escaped. JSON-LD escapes `<`, `>`, `&`, U+2028, and U+2029.
  Critical CSS values pass `SemanticCssExtractor.sanitizeCssValue` (rejecting `{`, `}`, `;`, `<`,
  `>`, quotes, comments, `url(`, `expression(`, `@import`, and control characters), neutralize `</`
  against `</style>` breakouts, and strictly preserve zero cloaking (never emitting `display: none`,
  `visibility: hidden`, or `aria-hidden`).
- `href` and `src` go through `SafeUrl.sanitize`; an unsafe URL drops the attribute and keeps the
  element. Custom attributes are filtered the same way: an invalid name, an `on*` handler, or `srcdoc`
  is dropped, and a URL-bearing name (`formaction`, `poster`, `srcset`, …) is sanitized.
- Rendering must not depend on the machine: no time, locale, or path data in the output. Critical CSS
  pixel formatting must be locale-independent.

## Verification

~~~bash
./gradlew :semantic-ssg:jvmTest
~~~

The suite covers real Compose UI tree capture and ids, async Suspense-style capture and timeout
handling (`captureSuspended`), critical CSS extraction and injection hardening
(`SemanticCssExtractor`), bare text nodes, `ContentDescription` and `EditableText` fallback
extraction, exact rendered documents, escaping and URL filtering, JSON-LD neutralisation,
byte-identical repeat renders, `SemanticSsrEngine` routing/ETag/304/TTL/SWR/LRU/concurrency
limiting, `SemanticSiteGenerator` output layout, and generating a sample page under
`build/sample-site/index.html`.
