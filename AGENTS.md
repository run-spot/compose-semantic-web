# compose-semantic-web contributor and agent guide

## Purpose

`compose-semantic-web` gives Compose Multiplatform Web (Wasm) apps semantic HTML, SEO, and
accessibility without rewriting their UI code. `Modifier.htmlSemantic(...)` in `commonMain` attaches
HTML semantics directly to Compose's own semantics tree; a headless build-time renderer composes the
real UI inside `ImageComposeScene`, extracts the semantic tree, and writes a real HTML5 document;
the Wasm runtime (`:semantic-runtime-wasm`) hydrates that document and patches it incrementally from
the host-supplied `SemanticsOwner`. This repository is not part of Weft: it is an independent library
with its own Gradle build and release cadence.

## Workflow

1. Read this file and the nearest module `AGENTS.md` before changing code.
2. Keep the declaration contract (`:semantic-core`) free of platform types: no Android, Apple, JVM,
   DOM, or Gradle API may reach `commonMain` public API.
3. When a contract changes, update the module `AGENTS.md`, `docs/architecture.md`, and the tests that
   pin the contract's observable output in the same change.
4. Run the focused tests while iterating and `./gradlew check` before pushing.
5. Write every tracked file in English: code, KDoc, comments, documentation, commit messages, issue
   and pull request text, and CI descriptions.

## Architecture invariants

- **Deterministic `data-cmp-id`.** Identity is the structural path of a node from the composition
  root (`c`, `c-0`, `c-0-2`), or a keyed segment (`c-k_<sanitizedKey>`) when `HtmlSemanticSpec.key`
  is set (explicitly or by `:semantic-compiler-plugin`). The same composition shape must produce the
  same ids at build time and in the runtime, because hydration matches nodes by that value. Never
  seed an id from time, randomness, object identity, or iteration order of a hash map.
- **Zero cloaking.** The semantic DOM is the document. Never hide `#semantic-root` with
  `display: none`, `visibility: hidden`, `aria-hidden="true"`, or off-screen traps, and never strip its
  text or links. The canvas may cover it visually; parsers and assistive technology must still read it.
  `attachSemanticRuntime` and `attachSemanticRegistry` both enforce this check at attach time.
- **Shared DOM model and attribute policy.** `:semantic-ssg`, `:semantic-runtime-wasm`, and
  `:semantic-dom-renderer` derive attributes, URL safety, and children from `:semantic-core`'s
  `HtmlSemanticAttributes`, `HtmlSemanticDomModel`, `HtmlAttributePolicy`, and `SafeUrl`, so
  build-time serialization and runtime patching cannot drift apart.
- **Push-based live runtime for `ComposeViewport` + legacy `SemanticsOwner` host.** Because Compose
  Multiplatform 1.12.1's `ComposeViewport` does not expose `SemanticsOwner` and
  `SemanticsOwner.listeners` is internal, `Modifier.htmlSemantic(...)` pushes attach, detach, spec,
  click, input, and `LayoutAwareModifierNode` bounds directly into `LocalSemanticRegistry` via
  `SemanticWebHost` / `attachSemanticRegistry` with zero-polling single-rAF coalescing. Host-owned
  `SemanticsOwner` attachment (`attachSemanticRuntime(owner, ...)`) remains fully supported.
- **Declarations live in Compose's semantics tree.** `Modifier.htmlSemantic(...)` writes an
  `HtmlSemanticSpec` into a single `SemanticsPropertyKey` (`HtmlSemanticPropertyKey`) with
  `mergeDescendants = false`. There is no custom applier and no wrapper composable hierarchy;
  `SemanticsTreeExtractor` is a pure function of `SemanticsNode` / `SemanticsOwner`.
- **Headless rendering uses the real Compose UI runtime.** `:semantic-ssg` composes routes inside
  `androidx.compose.ui.ImageComposeScene`, renders into an off-screen CPU Skia surface until
  invalidations settle (at least one frame), extracts from `SemanticsOwner.unmergedRootSemanticsNode`,
  assigns ids, snapshots the tree, and always closes the scene in `finally`.
- **Deterministic serialization.** Identical input renders byte-identical HTML, `sitemap.xml`, and
  `robots.txt`: no timestamps, no random ids, no map-iteration-dependent attribute order. Attributes
  have a fixed order and custom attributes are sorted by key. Sitemap `<lastmod>` values come only
  from explicit configuration (`SitemapOptions.lastModified` / `SitemapEntry.lastModified`); never
  populate `<lastmod>` from the current clock.
- **Plugin subprocess boundary.** `:semantic-gradle-plugin` is a standalone included build wired via
  `pluginManagement { includeBuild("semantic-gradle-plugin") }`. The plugin never links
  `:semantic-ssg`, Compose UI, Skiko, or the Kotlin Gradle Plugin API; instead,
  `generateSemanticHtml` runs `SemanticSiteCli` in a JVM subprocess against the application's own
  JVM runtime classpath (`siteClasspath`) to invoke its `SemanticSiteProvider`.
- **Escape everything, trust no URL.** Text and attribute values are escaped before serialization;
  JSON-LD escapes `<`, `>`, `&`, U+2028, and U+2029 so a `</script>` sequence can never break out. Any
  `href`/`src` passes `SafeUrl`; `javascript:`, `vbscript:`, `data:`, and `file:` are dropped. Custom
  attributes pass `HtmlAttributePolicy` in both `:semantic-ssg` and `:semantic-runtime-wasm`: invalid
  names, `on*` event handlers, and `srcdoc` never reach the document, and URL-bearing attributes such
  as `formaction` or `poster` pass `SafeUrl`. The Wasm patcher never uses `innerHTML`, `outerHTML`,
  or `insertAdjacentHTML`.
- **`wasmJs()` target policy.** `:semantic-core` declares `wasmJs { browser() }` without
  `binaries.executable()` or `compose.multiplatform`. `:semantic-runtime-wasm` declares
  `wasmJs { browser(); binaries.executable() }` with `compose.multiplatform` so Karma can run its
  browser tests with Skiko bundled; it still ships as a library.
- **Section-level semantics, not every box.** Tagging every layout container bloats the document.
  Documented guidance is to declare landmarks and content (`Main`, `Nav`, `Article`, `H1`–`H3`, `A`,
  `Button`, `Ul`/`Li`) and leave purely visual layout containers (`Column`, `Row`, `Box`) untagged.

## Module map

- `:semantic-core` — the multiplatform declaration contract, push-based `Modifier.Node` registry
  (`SemanticRegistry`, `LocalSemanticRegistry`, `SemanticRegistryProvider`, `SemanticInputBinding`,
  `SemanticBounds`, `SemanticStyleHint`, `SemanticOverlayMode`), async Suspense boundary
  (`SemanticAsyncCoordinator`, `SemanticAsyncBoundary`, `rememberSemanticAsyncState`),
  `@AutoHtmlSemantic`, pure semantics-tree extractor (`SemanticsTreeExtractor`), shared DOM
  projection/attribute policy, diffing, hydration planning, and pure-Kotlin SEO generators. Depends
  on the Compose runtime, Compose UI, and `kotlinx-coroutines-core` only; no renderer, no DOM, and
  no Gradle API.
- `:semantic-ssg` — KMP module with a single `jvm()` target for build-time and server-side
  rendering: headless `ImageComposeScene` capture (`HeadlessSemanticComposition.capture` and
  `captureSuspended`), critical CSS extraction (`SemanticCssExtractor`), HTML5 serialization with
  `<head>` metadata and optional critical CSS (`SemanticHtmlRenderer`), per-route and full-site
  generation (`SemanticSiteGenerator`, `SemanticSiteSpec`, `SitemapOptions`, `SemanticSiteProvider`,
  `SemanticSiteCli`), and the framework-agnostic JVM SSR engine (`SemanticSsrEngine` with
  parameterized routing, SHA-256 ETag/304, concurrency semaphore, and TTL/Stale-While-Revalidate
  caching). Depends on `:semantic-core` and `compose.desktop.currentOs`.
- `:semantic-runtime-wasm` — `wasmJs` browser library for hydration, incremental DOM patching, and
  coordinate-synced overlays: push-based `SemanticWebHost` / `attachSemanticRegistry` (zero polling,
  direct `ComposeViewport` integration), `SemanticOverlayController` (`translate3d` bounds sync and
  transparent selectable text layer), IME-safe `SemanticInputOverlay` (`<input>`/`<textarea>`),
  plus `SemanticDomTreeReader`, `SemanticDomPatcher`, `SemanticActivationBridge`,
  `SemanticWebRuntime`, and `attachSemanticRuntime`.
- `:semantic-compiler-plugin` — Kotlin K2 compiler plugin (`CompilerPluginRegistrar`,
  `CommandLineProcessor`, `SemanticIrGenerationExtension`, `SemanticIrTransformer`,
  `SemanticStableKeyGenerator`) that automatically injects `Modifier.htmlSemanticAuto(...)` with
  deterministic compile-time stable keys on `@AutoHtmlSemantic` composables and standard Compose UI
  primitives without double-tagging.
- `:semantic-dom-renderer` — Skia-free DOM-first hybrid renderer (`jvm` + `wasmJs`) built on pure
  Compose Runtime (`AbstractApplier`): Compose-idiomatic Flexbox primitives (`DomColumn`, `DomRow`,
  `DomBox`, `DomText`, `DomHeading`, `DomLink`, `DomButton`, `DomTextField`, `DomImage`,
  `DomList`, landmarks, and `CanvasIsland`), sub-millisecond JVM SSR (`DomSsrRenderer`,
  `DomSsrSiteGenerator`), and live browser DOM hydration & reactive patching (`hydrateDomApp`,
  `renderDomApp`).
- `:semantic-gradle-plugin` — standalone included build (`pluginManagement { includeBuild(...) }`)
  providing plugin `run.thespot.compose.semantic` (`SemanticWebPlugin`, `SemanticWebExtension`,
  `GenerateSemanticHtmlTask`, `MergeSemanticSiteTask`). Runs `SemanticSiteCli` in a JVM subprocess
  and overlays generated site files into the Wasm distribution directory.
- `:sample-app` — multi-route (`/`, `/about`, `/guides`) Compose Multiplatform (`jvm` + `wasmJs`)
  reference app built with `run.thespot.compose.semantic`, verifying generated HTML/SEO/sitemap/
  robots on the JVM and live `ComposeViewport` + `SemanticWebHost` hydration in headless Chrome.

## Validation

~~~bash
./gradlew :semantic-core:jvmTest :semantic-ssg:jvmTest       # focused JVM loop
./gradlew :semantic-compiler-plugin:test                     # K2 compiler plugin suite
./gradlew :semantic-dom-renderer:jvmTest :semantic-dom-renderer:wasmJsBrowserTest  # DOM-first SSR + browser
./gradlew :semantic-gradle-plugin:test                       # included-build Gradle TestKit suite
./gradlew :semantic-runtime-wasm:wasmJsBrowserTest           # Wasm runtime browser tests (Chrome)
./gradlew :sample-app:jvmTest :sample-app:wasmJsBrowserTest  # sample SSG + browser hydration
./gradlew check                                              # all root-build checks
~~~

`check` runs the `commonTest` and `jvmTest` suites of `:semantic-core` (on the JVM and on the Android
host), the `jvmTest` suite of `:semantic-ssg`, the `wasmJsBrowserTest` suite of
`:semantic-runtime-wasm`, and both `jvmTest` (generated site verification) and `wasmJsBrowserTest`
(hydration against real build-time SSG markup) of `:sample-app` in headless Chrome. Because
`:semantic-gradle-plugin` is a `pluginManagement` included build, its TestKit suite is run
explicitly via `./gradlew :semantic-gradle-plugin:test` (also executed in CI `verify.yml`). Apple
targets compile on Ubuntu CI but their simulator tests are skipped.

## Toolchain

Kotlin 2.4.21, Compose Multiplatform 1.12.1 (runtime, UI, and desktop Skiko for `:semantic-ssg`),
AGP 9.3.1 with `com.android.kotlin.multiplatform.library`, Gradle 9.7.0, JDK 17, `compileSdk` 37,
`minSdk` 24. Versions live in `gradle/libs.versions.toml`; do not hard-code a version in a module
build file. Recheck the official Kotlin/Compose/AGP compatibility notes before changing a version.
