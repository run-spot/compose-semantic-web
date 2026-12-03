# compose-semantic-web contributor and agent guide

## Purpose

`compose-semantic-web` gives Compose Multiplatform Web (Wasm) apps semantic HTML, SEO, and
accessibility without rewriting their UI code. A declaration API in `commonMain` marks the meaning of
composables; a headless build-time renderer turns a composed route into a real HTML5 document; the
Wasm runtime (M2) will hydrate that document and patch it incrementally. This repository is not part
of Weft: it is an independent library with its own Gradle build and release cadence.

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
- **Inert declaration API.** `Modifier.htmlSemantic(...)` and the semantic primitives must change
  nothing on Android, iOS, desktop, or Wasm: no layout, no drawing, no semantics tree pollution. The
  only consumer that reads the declarations is the headless SSG (and, from M2, the Wasm runtime).
- **Deterministic serialization.** Identical input renders byte-identical HTML: no timestamps, no
  random ids, no map-iteration-dependent attribute order. Attributes have a fixed order and custom
  attributes are sorted by key.
- **Escape everything, trust no URL.** Text and attribute values are escaped before serialization;
  JSON-LD escapes `<`, `>`, `&`, U+2028, and U+2029 so a `</script>` sequence can never break out. Any
  `href`/`src` passes `SafeUrl`; `javascript:`, `vbscript:`, `data:`, and `file:` are dropped. A custom
  attribute map is filtered too: invalid names, `on*` event handlers, and `srcdoc` never reach the
  document, and URL-bearing attributes such as `formaction` or `poster` pass `SafeUrl`.
- **One composition pass.** The SSG composes a route once, assigns ids, keeps the tree, and then
  disposes the composition. Never leave a Recomposer loop running after a render.
- **`wasmJs()` only.** The web target is declared with the plain `wasmJs()` target; do not add
  `wasmJs { }` DSL blocks, repo-specific browser policy, or extra test runners to it. Web runtime work
  arrives in its own module at M2.
- **Section-level semantics, not every box.** Tagging every `Group` bloats the document. Documented
  guidance is to declare landmarks and content (`Main`, `Nav`, `Article`, `H1`–`H3`, `A`, `Button`,
  `Ul`/`Li`) and leave layout containers untagged.

## Module map

- `:semantic-core` — the multiplatform declaration contract and the node model the SSG builds:
  `HtmlTag`, `HtmlSemanticSpec`, `Modifier.htmlSemantic`, `HtmlSemanticNode` with deterministic ids,
  `SemanticRoute`/`PageMetadata`, `SafeUrl`, and the semantic primitives that emit nodes. Depends on the
  Compose runtime and Compose UI (`Modifier`) only; it has no renderer, no DOM, and no Gradle API.
- `:semantic-ssg` — the build-time renderer: headless `Recomposer` capture, HTML5 serialization with
  `<head>` metadata, escaping and safe URLs, and a directory writer for per-route static pages. Depends
  on `:semantic-core`; JVM only.
- `:semantic-runtime-wasm` (M2, not created yet) — hydration and incremental DOM patching in the
  browser: `data-cmp-id` matching against `#semantic-root`, diff-driven patches, and the click/focus
  bridge.
- `:semantic-gradle-plugin` (M3, not created yet) — route discovery and `generateSemanticHtml`
  wired into the Wasm distribution output.

## Validation

~~~bash
./gradlew :semantic-core:jvmTest :semantic-ssg:test   # focused loop
./gradlew check                                       # everything CI runs
~~~

`check` runs the `commonTest` and `jvmTest` suites of `:semantic-core` (on the JVM and on the Android
host), and the `test` suite of `:semantic-ssg`, which includes the end-to-end page (nested layout,
`h1`, `nav`, `a`, `button`, `ul`/`li`, `img`, `footer`) that asserts the exact HTML string and the
deterministic `data-cmp-id` values. CI (`verify.yml`, Ubuntu, JDK 17) runs the same command: Apple
targets compile there but their simulator tests are skipped, and the wasm target declares no JavaScript
test environment, so `wasmJsTest` has no source to run.

## Toolchain

Kotlin 2.4.21, Compose Multiplatform 1.12.1 (runtime and UI), AGP 9.3.1 with
`com.android.kotlin.multiplatform.library`, Gradle 9.7.0, JDK 17, `compileSdk` 37, `minSdk` 24. Versions
live in `gradle/libs.versions.toml`; do not hard-code a version in a module build file. Recheck the
official Kotlin/Compose/AGP compatibility notes before changing a version.
