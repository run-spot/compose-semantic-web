# Architecture

This page is the design of record for `compose-semantic-web`: why the pipeline is split into three
stages, how each stage works, and which properties the implementation must preserve.

## 1. The constraint

Compose Multiplatform for Web (`wasmJs`) renders a whole app into a single Skia `<canvas>`. The
document the browser, a crawler, and a screen reader receive contains no headings, no landmarks, no
links, and no text. Everything that makes a page a page is drawn as pixels, and it is drawn only after
the WebAssembly bundle has loaded and executed.

Two properties are lost with the canvas:

- **Discoverability** — a crawler that reads the initial HTML (or a DOM that never gains readable
  content) indexes an empty document.
- **Accessibility** — assistive technology walks a DOM tree. A canvas is one opaque element without
  text, roles, focus order, or link semantics.

The goal is to keep the canvas as the rendering surface and to give the document a real, semantic
HTML tree that says the same thing, at the same time, without maintaining a second page by hand or
replacing standard Compose UI composables with custom wrappers.

## 2. The three stages

```text
 commonMain (app code)                  build time (JVM)                    runtime (wasmJs)
 ─────────────────────                  ────────────────                    ────────────────
 Standard Compose UI +         ──►      ImageComposeScene (Skiko)   ──►     Host-owned SemanticsOwner
 Modifier.htmlSemantic(...)             SemanticsOwner                      SemanticsTreeExtractor
         │                              SemanticsTreeExtractor              Hydration by data-cmp-id
         ▼                              HtmlSemanticNode tree               SemanticDomDiff + Patcher
 Compose semantics tree                 SemanticHtmlRenderer                SemanticActivationBridge
 (HtmlSemanticPropertyKey)                      │                                   │
                                                ▼                                   ▼
                                         dist/index.html                    live document matches
                                                                            the composed tree
```

### Stage 1 — declaration (`:semantic-core`, `commonMain`)

The app marks meaning directly on standard Compose UI composables:

```kotlin
Column(Modifier.htmlSemantic(HtmlTag.Main)) {
    BasicText(post.title, Modifier.htmlSemantic(HtmlTag.H1))
    Row(Modifier.htmlSemantic(HtmlTag.Nav)) {
        BasicText("Home", Modifier.htmlSemantic(HtmlTag.A, href = "/").clickable { navigate("/") })
    }
    Column(Modifier.htmlSemantic(HtmlTag.Section, ariaLabel = "Comments")) {
        BasicText(post.summary, Modifier.htmlSemantic(HtmlTag.P))
    }
}
```

`Modifier.htmlSemantic(...)` writes an immutable `HtmlSemanticSpec` into Compose's own semantics
tree through a single `SemanticsPropertyKey` (`HtmlSemanticPropertyKey`), using
`Modifier.semantics(mergeDescendants = false)`.

- **No wrapper composables.** `Column`, `Row`, `Box`, `BasicText`, `Image`, `BasicTextField`, and
  any design-system component built on top of them work unchanged.
- **Shared semantics tree.** Because declarations live in Compose's semantics tree, Android, iOS,
  desktop, and Wasm accessibility see the exact same nodes that build-time extraction reads.
- **Override semantics.** Compose maintains one `SemanticsConfiguration` per layout node, so a later
  `htmlSemantic(...)` in the same modifier chain replaces the earlier value on that node.

#### Why not a custom applier

An earlier design used a custom `AbstractApplier` and a parallel set of HTML wrapper composables
(`Main`, `H1`, `Ul`, `Li`, ...). That approach required every screen to be written against custom
primitives and duplicated data Compose UI already tracks (text content, editable text, content
descriptions, click handlers, layout hierarchy). Compose UI already builds and maintains a full
semantics tree on every target; reading that tree directly via `SemanticsOwner` keeps app code 100%
standard Compose UI and preserves text and accessibility fidelity without wrappers.

### Stage 2 — extraction (`:semantic-core` + `:semantic-ssg`, build time)

`HeadlessSemanticComposition` executes the real Compose UI runtime without a window or display:

1. An `androidx.compose.ui.ImageComposeScene` is created with an off-screen CPU Skia surface and the
   route's `@Composable` content.
2. Frames are rendered until `scene.hasInvalidations()` is false (always at least one frame, bounded to
   prevent non-terminating loops), letting layout and initial effects settle.
3. `SemanticsTreeExtractor.extract(owner)` walks `owner.unmergedRootSemanticsNode` (the unmerged
   tree preserves text leaves inside merging parents such as clickable containers):
   - Reads `HtmlSemanticPropertyKey` via `config.getOrElseNullable(key) { null }`
     (`SemanticsConfiguration` has no `getOrNull`).
   - Reads visible text with precedence `SemanticsProperties.Text` →
     `SemanticsProperties.EditableText` → `SemanticsProperties.ContentDescription` (blank values
     yield `null`).
   - Emits a **tagged** node when `spec != null` (filling `spec.text` from visible text if omitted),
     a **bare text** leaf when `spec == null && text != null`, or splices children transparently when
     neither is present.
   - Never includes the scene root's own configuration; preserves exact child order.
4. `SemanticId.assign(tree)` assigns structural path identifiers, `tree.snapshot()` detaches the
   result, and `scene.close()` runs in `finally`.

### Stage 3 — serialization (`:semantic-ssg`, build time)

`SemanticHtmlRenderer` writes a document a crawler can index as-is:

```html
<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title>Compose Semantic Web</title>
  <meta name="description" content="Semantic HTML for Compose Multiplatform Web.">
  <link rel="canonical" href="https://example.com/">
  <meta property="og:title" content="Compose Semantic Web">
  <script type="application/ld+json">{"@context":"https://schema.org"}</script>
</head>
<body>
  <div id="semantic-root">
    <main data-cmp-id="c-0">
      <h1 data-cmp-id="c-0-0">Compose Semantic Web</h1>
    </main>
  </div>
  <canvas id="ComposeTarget"></canvas>
  <script type="module" src="/app.js"></script>
</body>
</html>
```

When a tagged node has no tagged descendants, its own `spec.text` and any direct bare text children
are joined with a single space and emitted inline (`<button data-cmp-id="c-1-0-1">Get started</button>`).
When it contains tagged children, it renders in block form with indented child elements and bare
text lines.

`SemanticSiteGenerator` maps routes to files (`/` → `index.html`, `/about` → `about/index.html`) so the
output can be copied straight into the Wasm distribution directory.

## 3. Node identity

`data-cmp-id` is a **structural path**: the root is `c`, its children are `c-0`, `c-1`, and a
grandchild is `c-0-2`. The rules:

- The path is computed from extracted tree order only, never from time, randomness, or object
  identity, so the same build produces the same ids and hydration can match nodes one by one.
- Ids are recomputed after every extraction pass. An insertion or reorder shifts the paths of its
  later siblings, which is correct for the static build but not yet sufficient for animated lists;
  M2 adds app-level `key` support so a moving item keeps its id.
- Untagged layout containers with no text are spliced transparently during extraction, so layout
  wrappers (`Column`, `Row`, `Box`) do not inflate paths or emit empty wrapper tags.

## 4. Escaping and URLs

Two classes of injection are handled at the serializer boundary, which is the only place untrusted
values reach a document:

- **Markup** — text and attribute values escape `&`, `<`, `>`, `"`, `'`. JSON-LD additionally escapes
  `<`, `>`, `&`, U+2028, and U+2029 as `\uXXXX`, so a string containing `</script>` cannot close the
  script element.
- **URLs** — `SafeUrl.sanitize` rejects `javascript:`, `vbscript:`, `data:`, and `file:` after
  trimming, removing control characters, case folding, and inspecting percent-encoded scheme bytes.
  Relative references (`/path`, `#anchor`, `?query`) and `http`, `https`, `mailto`, `tel` are allowed.
  A rejected URL drops the attribute; the element itself is still emitted so structure never shifts.
- **Attributes** — `HtmlAttributePolicy` in `:semantic-core` enforces one policy across both SSG
  and the Wasm runtime: a custom attribute name must be a plain attribute name starting with an
  ASCII letter (`on*` event handlers and `srcdoc` are always dropped), and URL-bearing attributes
  (`href`, `src`, `formaction`, `poster`, `srcset`, …) pass `SafeUrl.sanitize`. The attribute map
  is a data channel for authors, never a script surface.

Both `:semantic-ssg` and `:semantic-runtime-wasm` read attributes and children through
`HtmlSemanticAttributes`, `HtmlSemanticDomModel`, and `HtmlAttributePolicy` in `:semantic-core`.

## 5. The zero-cloaking rule

A static semantic tree is worthless if it is a decoy. The rule is absolute:

- `#semantic-root` is never hidden with `display: none`, `visibility: hidden`, `aria-hidden="true"`, or
  an off-screen trap, and its text and links are never removed after hydration.
- The canvas covers the semantic tree visually; the tree stays in the document flow and stays
  reachable for parsers, screen readers, and keyboard focus.
- Hydration reuses the existing nodes. Deleting and rebuilding the subtree at boot would flash the
  document and defeat the crawler-visible state.

Code that hides the root, or that drops text to keep the DOM small, is a bug, not an optimisation.

## 6. Runtime stage (`:semantic-runtime-wasm`)

The Wasm runtime hydrates the static `#semantic-root` produced by `:semantic-ssg` and keeps it in
sync with the live Compose semantics tree without rebuilding the document.

### Hydration

On attach (`attachSemanticRuntime(owner, document, options)`), the runtime:

1. Resolves `#semantic-root` and verifies the zero-cloaking invariant (throwing
   `IllegalStateException` if the element is missing or if it or any ancestor carries
   `display: none`, `visibility: hidden`, or `aria-hidden="true"`).
2. Strips whitespace-only indentation text nodes introduced by pretty-printed SSG markup and builds
   a live `data-cmp-id` → `Element` index alongside `SemanticElementDescriptor` entries.
3. Reads the existing DOM back into an `HtmlSemanticNode` tree via `SemanticDomTreeReader.read`,
   extracts the current tree and `SemanticsNode` index via
   `SemanticsTreeExtractor.extractWithIndex(owner)`, plans element reuse with
   `SemanticHydration.plan`, and diffs `readTree` against `extracted.tree` with `SemanticDomDiff`.
4. Applies only the resulting operations through `SemanticDomPatcher`. Matching elements with the
   same `data-cmp-id` and HTML tag are reused in place (never recreated); mismatched tags are
   swapped in place; missing nodes are inserted; stale nodes are removed.

### Diff operations and DOM patching

`SemanticDomDiff.diff(previous, next)` computes a deterministic list of `SemanticDomOperation`s
using the same `HtmlSemanticAttributes` and `HtmlSemanticDomModel` definitions as `:semantic-ssg`:

- `InsertChild(parentId, index, child)` — inserts a single text node or element shell (with
  descendants emitted in pre-order so parents exist before their children).
- `RemoveChild(parentId, index)` — removes a child (emitted from highest index to lowest) and
  unregisters descendant ids from the live index.
- `UpdateText(parentId, index, value)` — updates a matched text node in place.
- `SetAttribute(elementId, name, value)` / `RemoveAttribute(elementId, name)` — patches attributes
  on matched elements.
- `ReplaceTag(elementId, tag)` — creates the replacement element with the new tag, moves existing
  children into it, swaps it in place, and updates the live index.
- `MoveChild(parentId, fromIndex, toIndex)` — moves a matched child to its new index (emitted last;
  supports stable-keyed identities).

`SemanticDomPatcher` creates elements exclusively with `document.createElement(tag.htmlName)` and
text via `document.createTextNode` / `textContent`. Raw HTML sinks (`innerHTML`, `outerHTML`,
`insertAdjacentHTML`) are never used, and every attribute written passes `HtmlAttributePolicy`.

On subsequent frames (`requestAnimationFrame` or explicit `handle.syncNow()`), `SemanticWebRuntime.update`
checks `HtmlSemanticNode.signature()` first; unchanged frames return an empty `SemanticPatchResult`
without touching the DOM while keeping the activation bridge's `SemanticsNode` references current.

### Activation bridge

`SemanticActivationBridge` installs one delegated `click` listener on `#semantic-root`. When a
click lands on (or bubbles through) an element carrying `data-cmp-id`, the bridge looks up its
`SemanticsNode` in `ExtractedSemantics.nodesById`, reads `SemanticsActions.OnClick` via
`getOrElseNullable`, and invokes `action.action?.invoke()`.

- When an action ran, `preventDefault()` and `stopPropagation()` prevent duplicate browser
  navigation on `<a href>`.
- When no `OnClick` action is registered, the event is left untouched so plain `<a href>` links
  keep native navigation.
- Keyboard activation needs no separate handler because native `<button>` and `<a href>` elements
  dispatch `click` on Enter and Space.

### Accessible-overlay layout

The document keeps `#semantic-root` in normal document flow alongside `<canvas id="ComposeTarget">`:
the canvas renders the visual Compose UI over the page while `#semantic-root` remains visible to
parsers, search crawlers, screen readers, and keyboard navigation — never hidden via
`display: none`, `visibility: hidden`, `aria-hidden="true"`, or off-screen traps.

### Zero-canvas DOM-First mode

Canvas-hybrid is one of two supported runtime layouts, not the only one. With
`HtmlRenderOptions(includeCanvasMount = false)` the SSG writes no `<canvas>`, and
`attachSemanticFoundationDomRenderer` (`:semantic-runtime-wasm`) runs the same `@Composable` tree
headlessly and reconciles the live semantic DOM into `#semantic-root` itself — the visible UI and the
crawler-visible document are then the same elements. `:sample-app` and the deployed demo run this
mode, so `/`, `/about/`, `/dashboard/`, and `/guides/` contain zero `<canvas>` and zero Shadow Root;
`:semantic-dom-renderer`'s `CanvasIsland` remains the escape hatch for surfaces that genuinely need
Skia/WebGL.

### Verified Compose 1.12.1 `wasmJs` limits

Verified directly via `klib dump-metadata` on `org.jetbrains.compose.ui:ui-wasm-js:1.12.1`:

- `SemanticsOwner.unmergedRootSemanticsNode` is **public**.
- `SemanticsOwner.listeners` is **internal** — the runtime cannot subscribe to push notifications
  when semantics change, so `attachSemanticRuntime` runs a signature-guarded `requestAnimationFrame`
  loop and exposes `syncNow()`.
- `androidx.compose.ui.node.Owner` is **internal**, so `LayoutNode.requireOwner()` is unusable.
- `ComposeViewport(...)` returns `Unit` and exposes no scene or `SemanticsOwner`; its
  `ComposeViewportConfiguration` only exposes `isA11YEnabled` and `isClearFocusOnMouseDownEnabled`.
- `ComposeScene` is public but exposes no `SemanticsOwner`.
- `ImageComposeScene` is **public on `wasmJs`** and exposes `semanticsOwners: List<SemanticsOwner>`.
  It is the only public way to obtain a `SemanticsOwner` on Wasm today.
- `SemanticsConfiguration` has no `getOrNull`; properties are read with `getOrElseNullable(key) { null }`.
- `SemanticsActions.OnClick` is `AccessibilityAction<() -> Boolean>`, invoked via `action.action?.invoke()`.

Because `ComposeViewport` cannot hand over its `SemanticsOwner`, `:semantic-runtime-wasm` does not
hook `ComposeViewport`. Instead, the host creates or owns a scene that exposes a `SemanticsOwner`
(such as `ImageComposeScene`) and passes that owner to `attachSemanticRuntime(owner, ...)`.

## 7. SEO and site generation

Full static-site builds combine pure-Kotlin SEO generators in `:semantic-core`, the site writer
and CLI in `:semantic-ssg`, and the standalone Gradle plugin in `:semantic-gradle-plugin`:

- **Canonical and Open Graph defaults.** When `SemanticSiteGenerator.generate(site, outputDirectory)`
  renders a `SemanticSiteSpec`, it defaults missing `canonical` to
  `SitemapGenerator.absoluteUrl(baseUrl, route.path)` and missing `og:url` to that canonical URL.
  `og:type` is never invented automatically: authors declare it explicitly via `PageMetadata.ogType`.
  The low-level `SemanticHtmlRenderer` remains pure and leaves metadata untouched.
- **Typed social and structured data.** `PageMetadata` supports `ogType`, `ogUrl`, `ogImage`,
  `ogSiteName`, `TwitterCard`, and typed `JsonLd` builders (`WebSite`, `WebPage`, `Article`,
  `BreadcrumbList`). `JsonLd.toJson()` emits compact deterministic JSON with JSON string escaping
  (`"`, `\`, and control characters `< 0x20` as `\u00XX`), while `SemanticHtmlRenderer` neutralizes
  `<`, `>`, `&`, U+2028, and U+2029 at the `<script type="application/ld+json">` boundary so a
  `</script>` sequence can never break out. URL-bearing meta values (`og:url`, `og:image`,
  `twitter:image`) pass `SafeUrl.sanitize`.
- **Deterministic `sitemap.xml`.** `SitemapGenerator` validates `baseUrl` (`http`/`https`, host
  present, no query/fragment), site-relative paths (leading `/`, no `.`/`..` segments or whitespace),
  ISO-8601 `lastModified`, and `priority` in `0.0..1.0` (formatted half-up to one decimal without
  platform `Locale`), rejects duplicate resolved URLs, XML-escapes emitted values, and preserves
  entry order. `SitemapOptions.lastModified` is always explicit and never seeded from the current
  clock.
- **Deterministic `robots.txt`.** `RobotsTxtGenerator` validates crawler tokens, path prefixes,
  non-negative `crawlDelaySeconds`, `sitemapUrl`, and `host`. In `SemanticSiteGenerator.generate`,
  a non-null `RobotsTxtConfig` defaults `sitemapUrl` to `<baseUrl>/sitemap.xml` when unset; passing
  `robots = null` disables `robots.txt`.
- **Plugin / CLI / provider subprocess boundary.** `:semantic-gradle-plugin` is a standalone
  included build (`pluginManagement { includeBuild("semantic-gradle-plugin") }`) that never links
  `:semantic-ssg`, Compose UI, Skiko, or the Kotlin Gradle Plugin API. Instead,
  `GenerateSemanticHtmlTask` (`generateSemanticHtml`) forks a JVM subprocess via injected
  `ExecOperations.javaexec` against the application's configured `siteClasspath`, launching
  `run.thespot.semantic.ssg.cli.SemanticSiteCli`, which reflectively instantiates the app's
  `SemanticSiteProvider` and writes the site into a clean `@OutputDirectory`. This keeps Gradle's
  plugin classloader isolated from Compose/Skiko and runs the exact route code compiled by the app.
- **Wasm distribution merge ordering.** `mergeSemanticSiteIntoWasmDist` (`MergeSemanticSiteTask`)
  overlays the generated HTML, `sitemap.xml`, and `robots.txt` into `wasmDistDirectory` using
  `FileSystemOperations.copy` so existing `.js`/`.wasm` bundles are never deleted. When
  `mergeIntoWasmDist` is enabled, `wasmJsBrowserProductionWebpack` is `finalizedBy`
  `mergeSemanticSiteIntoWasmDist`, ensuring the generated semantic `index.html` lands after webpack
  writes its own placeholder `index.html`.

## 8. Boundaries and risks

- **Build-time data is the initial state.** `remember` blocks that wait on the network produce the
  loading state in the static HTML. M2 patches the real content on the client; routes that must ship
  live data in the first response need M4 server rendering.
- **Semantic granularity is a design decision.** Tagging every layout container bloats the document and
  dilutes the signal. Declare landmarks and content, leave layout containers untagged.
- **Virtualised lists.** Items outside the composition are absent from both the semantics tree and
  the document. SEO-relevant lists must be plain containers, or the SSG must emit list links
  separately.
- **Plugin subprocess classpath.** The Gradle plugin runs a JVM subprocess with the application's
  own JVM runtime classpath (`siteClasspath`), so applications must expose a JVM target containing
  their `SemanticSiteProvider` and `:semantic-ssg` dependency.
- **Verification.** Byte-identical repeat renders, Gradle TestKit plugin wiring, multi-route
  `:sample-app` static HTML/sitemap/robots/JSON-LD validation, real build-time SSG markup
  hydration in headless Chrome, K2 compiler plugin end-to-end compilation, and DOM-first SSR +
  hydration tests are all asserted in automated tests. Lighthouse and Google Rich Results scores are
  not claimed unless measured on a deployed build.

## 9. Push-based `ComposeViewport` runtime & coordinate-synced overlays

Because Compose Multiplatform 1.12.1's `ComposeViewport` does not expose `SemanticsOwner` and
`SemanticsOwner.listeners` is internal, `Modifier.htmlSemantic(...)` combines
`Modifier.semantics(mergeDescendants = false)` with `HtmlSemanticPushElement`, a `Modifier.Node`
implementing `TraversableNode`, `LayoutAwareModifierNode`, and
`CompositionLocalConsumerModifierNode`:

- **Direct `ComposeViewport` integration (`SemanticWebHost`).** Wrapping `ComposeViewport` content
  in `SemanticWebHost` provides a `LocalSemanticRegistry` and attaches `attachSemanticRegistry`.
  Nodes push attach, detach (handling both top-down and bottom-up `UiApplier` attachment via
  `findNearestAncestor` + `traverseDescendants`), spec changes, click handlers, and native input
  bindings directly into `SemanticRegistry`.
- **Zero idle polling.** Structural DOM diffs run only when `registry.isDirty` is set, coalesced
  into a single `requestAnimationFrame` pass.
- **Fast-path coordinate overlays (`SemanticOverlayController`).** `LayoutAwareModifierNode.onPlaced`
  pushes `boundsInWindow()` updates through `registry.addBoundsChangeListener`, updating
  `transform: translate3d(x, y, 0)` and box dimensions without running `SemanticDomDiff`. Supports
  `TransparentText` (enabling `Ctrl+F` and native text selection), `InteractiveInput`, and
  `PointerPassThrough` while enforcing the zero-cloaking rule.
- **IME-safe native inputs (`SemanticInputOverlay`).** `Modifier.htmlSemanticInput(...)` binds
  Compose state bidirectionally to live `<input>` / `<textarea>` elements, tracking
  `compositionstart` / `compositionend` per element so Korean/CJK IME compositions are never
  overwritten mid-composition.

## 10. Critical CSS SSG, async Suspense capture, and JVM SSR (`:semantic-ssg`)

- **Critical CSS (`SemanticCssExtractor`).** When `HtmlRenderOptions(includeCriticalCss = true)` is
  enabled, `:semantic-ssg` extracts layout geometry (`HtmlSemanticNode.bounds` from
  `SemanticsNode.boundsInRoot`) and `SemanticStyleHint` into a deterministic, sanitized
  `<style id="semantic-critical-css">` block with `</style>` breakout neutralization and zero
  cloaking.
- **Async Suspense boundary (`captureSuspended`).** `rememberSemanticAsyncState` registers pending
  tasks with `LocalSemanticAsyncCoordinator`. `HeadlessSemanticComposition.captureSuspended` pumps
  frames while awaiting `coordinator.awaitIdle(timeoutMillis)` so routes with async loaders serialize
  resolved content instead of loading placeholders.
- **Framework-agnostic SSR (`SemanticSsrEngine`).** Supports static and parameterized routes
  (`/posts/{id}`), deterministic SHA-256 `ETag` with conditional `304 Not Modified`, `Semaphore`
  concurrency throttling, and LRU caching with TTL and per-key deduplicated background
  `StaleWhileRevalidate` refresh.

## 11. Kotlin K2 compiler plugin (`:semantic-compiler-plugin`)

`SemanticCompilerPluginRegistrar` (`supportsK2 = true`) registers `SemanticIrGenerationExtension`
and `SemanticIrTransformer`:

- Inspects `@AutoHtmlSemantic`-annotated composables and (when `autoTagStandard = true`) standard
  Compose UI calls (`BasicText`, `BasicTextField`, `Image`).
- Computes deterministic compile-time stable keys (`SemanticStableKeyGenerator`, UTF-8 FNV-1a hex
  over file path + fqName + startOffset) and chains `Modifier.htmlSemanticAuto(...)` onto the
  callee's `modifier` argument (or synthesizes `Modifier` when omitted).
- Detects existing `htmlSemantic` / `htmlSemanticAuto` / `htmlSemanticInput` calls in the modifier
  chain to prevent double-tagging.

## 12. DOM-first hybrid renderer (`:semantic-dom-renderer`)

For web surfaces where native DOM performance, bundle minimalism, scrolling, and IME outweigh
full-page Skia canvas fidelity, `:semantic-dom-renderer` implements a `react-native-web`-style
Compose Runtime (`AbstractApplier<DomNode>`) backend:

- **Compose-idiomatic Flexbox primitives (`commonMain`).** `DomColumn`, `DomRow`, `DomBox`, semantic
  landmarks, `DomHeading`, `DomText`, `DomLink`, `DomButton`, `DomImage`, `DomList`, `DomTextField`,
  and `DomModifier` with strict `CssSanitizer`, `HtmlAttributePolicy`, and `SafeUrl` enforcement.
- **Canvas islands (`CanvasIsland`).** Embeds scoped `<canvas data-cmp-island="...">` mount points
  only where rich Skia/WebGL graphics are needed inside an otherwise DOM-first page.
- **Skia-free JVM SSR (`DomSsrRenderer`).** Runs `Recomposer` + `DomNodeApplier` directly on the JVM
  with zero Skiko/AWT overhead for sub-millisecond HTML5 + SEO serialization.
- **Live Wasm hydration (`hydrateDomApp` / `renderDomApp`).** Reuses SSR DOM elements in place by
  `data-cmp-id` + tag name without `innerHTML`/`outerHTML`, reconciles Compose state changes on
  `requestAnimationFrame`, preserves Korean/CJK IME composition, and invokes `CanvasIsland.onMount`.
