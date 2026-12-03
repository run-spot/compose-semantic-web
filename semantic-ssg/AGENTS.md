# `:semantic-ssg`

## Role

`semantic-ssg` is the build-time half of the pipeline. It composes a route's root `@Composable`
exactly once with no UI present, collects the `HtmlSemanticNode` tree `:semantic-core` produces,
assigns deterministic ids, and serializes the result into a complete HTML5 document: `<head>`
metadata, the semantic tree inside `#semantic-root`, and the canvas element the Wasm app boots into.

It runs on the JVM at build time (and, from M4, inside a Ktor server). It never runs in the browser.

## Entry points

- `HeadlessSemanticComposition.kt` — `capture(content)` creates a `Recomposer` on a
  `BroadcastFrameClock`, installs `SemanticApplier`, composes one pass, pumps frames until idle,
  assigns ids, and returns the tree before disposing the composition.
- `SemanticHtmlRenderer.kt` — `render(tree, metadata)` and `renderRoute(route)` produce the document;
  `HtmlRenderOptions` carries `lang`, element ids, and the app script source.
- `SemanticSiteGenerator.kt` — `generate(routes, outputDirectory)` writes `index.html`,
  `about/index.html`, `posts/1/index.html`, and so on.

## Dependencies

- Depends on: `:semantic-core` (api), kotlinx-coroutines (the Recomposer loop).
- Depended on by: applications' build scripts, and at M3 the Gradle plugin that wires rendered routes
  into the Wasm distribution.

## Module rules

- One composition pass per render. Dispose the composition and cancel the scope before returning;
  the returned tree must not be mutated by a later applier callback.
- Serialization is pure and repeatable: fixed attribute order (`data-cmp-id`, `role`, `aria-label`,
  `href`/`src`, `alt`, `type`, `placeholder`, `value`, then sorted custom attributes), two-space
  indentation, untagged containers spliced into their parent, trailing newline.
- Every value that reaches the document is escaped. JSON-LD escapes `<`, `>`, `&`, U+2028, and U+2029.
- `href` and `src` go through `SafeUrl.sanitize`; an unsafe URL drops the attribute and keeps the
  element. Custom attributes are filtered the same way: an invalid name, an `on*` handler, or `srcdoc`
  is dropped, and a URL-bearing name (`formaction`, `poster`, `srcset`, …) is sanitized.
- Rendering must not depend on the machine: no time, locale, or path data in the output.

## Verification

~~~bash
./gradlew :semantic-ssg:test
~~~

The suite covers tree capture and ids, the exact rendered document for a small page, escaping and URL
filtering, JSON-LD neutralisation, byte-identical repeat renders, and `SemanticSiteGenerator` writing
`index.html` and `about/index.html` into a temporary directory.
