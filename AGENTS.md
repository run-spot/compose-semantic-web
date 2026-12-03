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
  root (`c`, `c-0`, `c-0-2`). The same composition shape must produce the same ids at build time and
  in the runtime, because hydration matches nodes by that value. Never seed an id from time,
  randomness, object identity, or iteration order of a hash map.
- **Zero cloaking.** The semantic DOM is the document. Never hide `#semantic-root` with
  `display: none`, `visibility: hidden`, `aria-hidden="true"`, or off-screen traps, and never strip its
  text or links. The canvas may cover it visually; parsers and assistive technology must still read it.
  `attachSemanticRuntime` enforces this check at attach time.
- **Shared DOM model and attribute policy.** Both `:semantic-ssg` and `:semantic-runtime-wasm` derive
  attributes and children from `:semantic-core`'s `HtmlSemanticAttributes`, `HtmlSemanticDomModel`,
  and `HtmlAttributePolicy`, so build-time serialization and runtime patching cannot drift apart.
- **Host supplies `SemanticsOwner`.** In Compose Multiplatform 1.12.1 on `wasmJs`, `ComposeViewport`
  and `ComposeScene` do not expose `SemanticsOwner`, and `SemanticsOwner.listeners` is internal. The
  runtime is installed by the host with a `SemanticsOwner` (`attachSemanticRuntime(owner, ...)`).
- **Declarations live in Compose's semantics tree.** `Modifier.htmlSemantic(...)` writes an
  `HtmlSemanticSpec` into a single `SemanticsPropertyKey` (`HtmlSemanticPropertyKey`) with
  `mergeDescendants = false`. There is no custom applier and no wrapper composable hierarchy;
  `SemanticsTreeExtractor` is a pure function of `SemanticsNode` / `SemanticsOwner`.
- **Headless rendering uses the real Compose UI runtime.** `:semantic-ssg` composes routes inside
  `androidx.compose.ui.ImageComposeScene`, renders into an off-screen CPU Skia surface until
  invalidations settle (at least one frame), extracts from `SemanticsOwner.unmergedRootSemanticsNode`,
  assigns ids, snapshots the tree, and always closes the scene in `finally`.
- **Deterministic serialization.** Identical input renders byte-identical HTML: no timestamps, no
  random ids, no map-iteration-dependent attribute order. Attributes have a fixed order and custom
  attributes are sorted by key.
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

- `:semantic-core` — the multiplatform declaration contract, pure semantics-tree extractor, shared
  DOM projection/attribute policy, diffing, and hydration planning: `HtmlTag`, `HtmlSemanticSpec`,
  `HtmlSemanticPropertyKey`, `Modifier.htmlSemantic`, `SemanticsTreeExtractor` (`extract`,
  `extractWithIndex`), `HtmlSemanticNode` (`signature`) with deterministic `SemanticId`,
  `HtmlAttributePolicy`, `HtmlSemanticAttributes`, `HtmlSemanticDomModel`, `SemanticDomDiff`,
  `SemanticHydration`, `SemanticRoute`/`PageMetadata`, and `SafeUrl`. Depends on the Compose runtime
  and Compose UI only; no renderer, no DOM, and no Gradle API.
- `:semantic-ssg` — KMP module with a single `jvm()` target for build-time rendering: headless
  `ImageComposeScene` capture (`HeadlessSemanticComposition`), HTML5 serialization with `<head>`
  metadata (`SemanticHtmlRenderer`), escaping and safe URLs, and a directory writer for per-route
  static pages (`SemanticSiteGenerator`). Depends on `:semantic-core` and `compose.desktop.currentOs`.
- `:semantic-runtime-wasm` — `wasmJs` browser library for hydration and incremental DOM patching:
  `SemanticDomTreeReader`, `SemanticDomPatcher`, `SemanticActivationBridge`, `SemanticWebRuntime`,
  and `attachSemanticRuntime` (`SemanticRuntimeHandle`). Depends on `:semantic-core`,
  `kotlinx-browser`, and `kotlinx-coroutines-core`.
- `:semantic-gradle-plugin` (M3, not created yet) — route discovery and `generateSemanticHtml`
  wired into the Wasm distribution output.

## Validation

~~~bash
./gradlew :semantic-core:jvmTest :semantic-ssg:jvmTest   # focused JVM loop
./gradlew :semantic-runtime-wasm:wasmJsBrowserTest       # Wasm browser tests (Chrome)
./gradlew check                                          # everything CI runs
~~~

`check` runs the `commonTest` and `jvmTest` suites of `:semantic-core` (on the JVM and on the Android
host), the `jvmTest` suite of `:semantic-ssg` (including the end-to-end page asserting exact HTML and
deterministic `data-cmp-id` values), and the `wasmJsBrowserTest` suite of `:semantic-runtime-wasm` in
headless Chrome (hydration reuse, incremental patching, attribute/URL security, `OnClick` activation
dispatch, and the `requestAnimationFrame` update loop). CI (`verify.yml`, Ubuntu, JDK 17) runs the
same command: Apple targets compile there but their simulator tests are skipped.

## Toolchain

Kotlin 2.4.21, Compose Multiplatform 1.12.1 (runtime, UI, and desktop Skiko for `:semantic-ssg`),
AGP 9.3.1 with `com.android.kotlin.multiplatform.library`, Gradle 9.7.0, JDK 17, `compileSdk` 37,
`minSdk` 24. Versions live in `gradle/libs.versions.toml`; do not hard-code a version in a module
build file. Recheck the official Kotlin/Compose/AGP compatibility notes before changing a version.
