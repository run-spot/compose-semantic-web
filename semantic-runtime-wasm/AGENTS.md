# `:semantic-runtime-wasm`

## Role

`semantic-runtime-wasm` is the browser-side runtime of `compose-semantic-web`. It targets `wasmJs`
and keeps the live `#semantic-root` DOM synchronized with Compose:

1. **Hydration** — reads the static HTML emitted by `:semantic-ssg`, matches existing elements by
   `data-cmp-id`, reuses matching elements in place without recreating them, replaces mismatched
   tags in place, creates missing nodes, and removes stale nodes.
2. **Incremental patching** — diffs consecutive `HtmlSemanticNode` trees with `SemanticDomDiff`
   and applies minimal DOM mutations (`SemanticDomPatcher`) guarded by `HtmlSemanticNode.signature()`.
3. **Push-based live hydration (`SemanticRegistry`)** — attaches directly to `:semantic-core`'s
   `SemanticRegistry` inside any Compose host (including `ComposeViewport` via `SemanticWebHost`),
   coalescing dirty structural mutations into a single `requestAnimationFrame` callback with zero
   idle 60fps polling.
4. **Coordinate-synced overlays (`SemanticOverlayController`)** — aligns hydrated elements over the
   Compose canvas using `position: absolute` + `transform: translate3d(...)` and
   `SemanticOverlayMode` (`Auto`, `TransparentText`, `InteractiveInput`, `PointerPassThrough`),
   with fast-path `updateBounds(id, bounds)` updates that bypass `SemanticDomDiff`.
5. **Native input overlay (`SemanticInputOverlay`)** — bidirectionally binds Compose
   `SemanticInputBinding` state to native `<input>` / `<textarea>` elements with per-element IME
   composition tracking (`compositionstart` / `compositionend`) so Korean/CJK IME input is never
   overwritten mid-composition.
6. **Activation bridge** — delegates browser `click` events (including keyboard Enter/Space
   activations on native `<button>` and `<a href>` elements) back to Compose `onClick` callbacks
   (via `SemanticRegistry` or `SemanticsActions.OnClick`).

## Entry points

- `SemanticDomTreeReader.kt` — `read(root)` converts `#semantic-root`'s live DOM back into an
  `HtmlSemanticNode` tree keyed by `data-cmp-id`.
- `SemanticDomPatcher.kt` — `apply(operations, index)` and `render(tree, index)` mutate the DOM
  through strict DOM node APIs (`createElement`, `createTextNode`, `setAttribute`, `removeAttribute`).
- `SemanticOverlayController.kt` — `syncAll(snapshot, elementsById)` and fast-path
  `updateBounds(id, bounds)` synchronize viewport layout bounds (`transform: translate3d(...)`) and
  `SemanticOverlayMode` styles without DOM diffs or cloaking.
- `SemanticInputOverlay.kt` — bidirectional `<input>` / `<textarea>` binding for
  `SemanticInputBinding` with Korean/CJK IME composition protection and safe property syncing
  (`value`, `placeholder`, `readOnly`, `type`, `autocomplete`).
- `SemanticRegistryRuntime.kt` — push-based `attachSemanticRegistry(registry, document, options)`
  (`SemanticRegistryHandle`) and `@Composable fun SemanticWebHost(...)` for zero-polling live
  hydration directly inside `ComposeViewport` (as well as `ImageComposeScene`).
- `SemanticActivationBridge.kt` — single delegated `click` listener on `#semantic-root` dispatching
  `SemanticsActions.OnClick` and leaving plain `<a href>` navigation intact when no action exists.
- `SemanticWebRuntime.kt` — `SemanticRuntimeOptions` (including `syncOverlayCoordinates`),
  `SemanticPatchResult`, and `SemanticWebRuntime` (`hydrate`, `update`, `close`) with
  signature-based no-op detection.
- `SemanticRuntime.kt` — legacy `SemanticsOwner`-based `SemanticRuntimeHandle` and
  `attachSemanticRuntime(owner, document, options)`, enforcing zero-cloaking and driving `syncNow()`
  on a `requestAnimationFrame` loop.

## Verified Compose 1.12.1 `wasmJs` boundary

Verified via `klib dump-metadata` on `org.jetbrains.compose.ui:ui-wasm-js:1.12.1`:

- `SemanticsOwner.unmergedRootSemanticsNode` is **public**.
- `SemanticsOwner.listeners` is **internal**; the legacy `attachSemanticRuntime(owner, ...)` path
  therefore synchronizes via a signature-guarded `requestAnimationFrame` loop and explicit
  `syncNow()`.
- `androidx.compose.ui.node.Owner` is **internal** (`LayoutNode.requireOwner()` is unusable).
- `ComposeViewport(...)` returns `Unit` and exposes no scene or `SemanticsOwner`; its
  `ComposeViewportConfiguration` only carries `isA11YEnabled` and `isClearFocusOnMouseDownEnabled`.
- `ComposeScene` is public but exposes no `SemanticsOwner`.
- `ImageComposeScene` is **public on `wasmJs`** and exposes `semanticsOwners: List<SemanticsOwner>`.
- `SemanticsConfiguration` has no `getOrNull`; read properties with `getOrElseNullable(key) { null }`.
- `SemanticsActions.OnClick` is `AccessibilityAction<() -> Boolean>`; invoke via `action.action?.invoke()`.

Because `ComposeViewport` does not expose `SemanticsOwner`, live apps should wrap their root
composable in `SemanticWebHost` (backed by `Modifier.Node` pushes into `SemanticRegistry`) for
zero-polling hydration directly inside `ComposeViewport`. Hosts with an explicit `SemanticsOwner`
can continue using `attachSemanticRuntime(owner, ...)`.

## Invariants

- **No raw HTML sinks.** Never use `innerHTML`, `outerHTML`, or `insertAdjacentHTML`. Create elements
  with `document.createElement(tag.htmlName)` and text with `document.createTextNode` / `textContent`.
- **Policy-shared attributes.** Attributes come from `HtmlSemanticAttributes.of` and every write
  passes `HtmlAttributePolicy.sanitizeValue`, so `on*`, `srcdoc`, malformed names, and unsafe URLs
  never reach the DOM.
- **Reuse over recreate.** Hydration, structural updates, and fast-path bounds updates preserve
  existing DOM element instances for matched `data-cmp-id` values and matching tags.
- **Zero cloaking enforced.** Both `attachSemanticRuntime` and `attachSemanticRegistry` throw
  `IllegalStateException` if `#semantic-root` is missing or if it or an ancestor is hidden with
  `display: none`, `visibility: hidden`, or `aria-hidden="true"`. `SemanticOverlayController` never
  applies `display: none`, `visibility: hidden`, or `aria-hidden="true"`.
- **IME composition safety.** `SemanticInputOverlay` never overwrites an element's `.value` while
  `compositionstart`..`compositionend` is active, and suppresses intermediate `input` callbacks
  until `compositionend` commits.

## Dependencies and module rules

- Depends on: `:semantic-core` (`api`), `kotlinx-browser`, and `kotlinx-coroutines-core`.
- Test dependencies: `kotlin("test")` and `compose.foundation`.
- Declares `wasmJs { browser(); binaries.executable() }`. `binaries.executable()` exists only so
  the Compose Multiplatform plugin bundles the Skiko Wasm runtime for Karma browser tests; the
  module still ships as a library.
- Browser tests that construct `ImageComposeScene` must await Skiko's `awaitSkiko` promise before
  rendering (`SkikoTestSupport.kt`), clean up their test root element from `document.body`, and
  close every scene and runtime handle in `finally`.

## Verification

~~~bash
export CHROME_BIN="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
./gradlew :semantic-runtime-wasm:wasmJsBrowserTest
~~~

The browser suite runs in real headless Chrome and covers SSG hydration and element reuse against
markup exactly as `:semantic-ssg` pretty-prints it, incremental patching (text, attributes, tags,
insertions, removals, and stable-id reordering), attribute/URL security filtering,
`SemanticsTreeExtractor.extractWithIndex` and `OnClick` activation dispatch, the legacy
`requestAnimationFrame` / `syncNow()` loop, and the push-based `SemanticRegistry` runtime
(zero-polling dirty coalescing, fast-path `translate3d` bounds updates, `SemanticOverlayController`
modes, Korean/CJK IME-safe `SemanticInputOverlay`, delegated click bridging, and `SemanticWebHost`).
