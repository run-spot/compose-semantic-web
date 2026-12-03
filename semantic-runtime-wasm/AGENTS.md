# `:semantic-runtime-wasm`

## Role

`semantic-runtime-wasm` is the browser-side runtime of `compose-semantic-web`. It targets `wasmJs`
and keeps the live `#semantic-root` DOM synchronized with Compose's own semantics tree:

1. **Hydration** — reads the static HTML emitted by `:semantic-ssg`, matches existing elements by
   `data-cmp-id`, reuses matching elements in place without recreating them, replaces mismatched
   tags in place, creates missing nodes, and removes stale nodes.
2. **Incremental patching** — diffs consecutive `HtmlSemanticNode` trees with `SemanticDomDiff`
   and applies minimal DOM mutations (`SemanticDomPatcher`) guarded by `HtmlSemanticNode.signature()`.
3. **Activation bridge** — delegates browser `click` events (including keyboard Enter/Space
   activations on native `<button>` and `<a href>` elements) back to Compose's
   `SemanticsActions.OnClick` callbacks.

## Entry points

- `SemanticDomTreeReader.kt` — `read(root)` converts `#semantic-root`'s live DOM back into an
  `HtmlSemanticNode` tree keyed by `data-cmp-id`.
- `SemanticDomPatcher.kt` — `apply(operations, index)` and `render(tree, index)` mutate the DOM
  through strict DOM node APIs (`createElement`, `createTextNode`, `setAttribute`, `removeAttribute`).
- `SemanticActivationBridge.kt` — single delegated `click` listener on `#semantic-root` dispatching
  `SemanticsActions.OnClick` and leaving plain `<a href>` navigation intact when no action exists.
- `SemanticWebRuntime.kt` — `SemanticRuntimeOptions`, `SemanticPatchResult`, and
  `SemanticWebRuntime` (`hydrate`, `update`, `close`) with signature-based no-op detection.
- `SemanticRuntime.kt` — `SemanticRuntimeHandle` and `attachSemanticRuntime(owner, document, options)`,
  enforcing zero-cloaking and driving `syncNow()` on a `requestAnimationFrame` loop.

## Verified Compose 1.12.1 `wasmJs` boundary

Verified via `klib dump-metadata` on `org.jetbrains.compose.ui:ui-wasm-js:1.12.1`:

- `SemanticsOwner.unmergedRootSemanticsNode` is **public**.
- `SemanticsOwner.listeners` is **internal**; the runtime cannot subscribe to semantics change
  callbacks and therefore synchronizes via a signature-guarded `requestAnimationFrame` loop and
  explicit `syncNow()`.
- `androidx.compose.ui.node.Owner` is **internal** (`LayoutNode.requireOwner()` is unusable).
- `ComposeViewport(...)` returns `Unit` and exposes no scene or `SemanticsOwner`; its
  `ComposeViewportConfiguration` only carries `isA11YEnabled` and `isClearFocusOnMouseDownEnabled`.
- `ComposeScene` is public but exposes no `SemanticsOwner`.
- `ImageComposeScene` is **public on `wasmJs`** and exposes `semanticsOwners: List<SemanticsOwner>`.
  It is the only public way to obtain a `SemanticsOwner` on Wasm today.
- `SemanticsConfiguration` has no `getOrNull`; read properties with `getOrElseNullable(key) { null }`.
- `SemanticsActions.OnClick` is `AccessibilityAction<() -> Boolean>`; invoke via `action.action?.invoke()`.

Because of this boundary, the runtime never pretends to hook `ComposeViewport`. The host must
supply a `SemanticsOwner` it owns to `attachSemanticRuntime(owner, ...)`.

## Invariants

- **No raw HTML sinks.** Never use `innerHTML`, `outerHTML`, or `insertAdjacentHTML`. Create elements
  with `document.createElement(tag.htmlName)` and text with `document.createTextNode` / `textContent`.
- **Policy-shared attributes.** Attributes come from `HtmlSemanticAttributes.of` and every write
  passes `HtmlAttributePolicy.sanitizeValue`, so `on*`, `srcdoc`, malformed names, and unsafe URLs
  never reach the DOM.
- **Reuse over recreate.** Hydration and updates preserve existing DOM element instances for matched
  `data-cmp-id` values and matching tags.
- **Zero cloaking enforced.** `attachSemanticRuntime` throws `IllegalStateException` if
  `#semantic-root` is missing or if it or an ancestor is hidden with `display: none`,
  `visibility: hidden`, or `aria-hidden="true"`.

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
`SemanticsTreeExtractor.extractWithIndex` and `OnClick` activation dispatch, and the
`requestAnimationFrame` / `syncNow()` update loop.
