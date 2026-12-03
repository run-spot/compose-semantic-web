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
 commonMain (app code)                  build time (JVM)                    runtime (wasmJs, M2)
 ─────────────────────                  ────────────────                    ────────────────────
 Standard Compose UI +         ──►      ImageComposeScene (Skiko)   ──►     Compose Wasm app
 Modifier.htmlSemantic(...)             SemanticsOwner                      SemanticsOwner
         │                              SemanticsTreeExtractor              Hydration by data-cmp-id
         ▼                              HtmlSemanticNode tree               Incremental DOM patches
 Compose semantics tree                 SemanticHtmlRenderer                Event bridge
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
- **Attributes** — a custom attribute name must be a plain attribute name: an invalid name, an `on*`
  event handler, or `srcdoc` is dropped entirely, and a URL-bearing name (`formaction`, `poster`,
  `srcset`, …) has its value sanitized like `href`. The attribute map is a data channel for authors,
  and it must not become a script surface.

The same rules are reused by the Wasm runtime in M2, which is why `SafeUrl` lives in `:semantic-core`.

## 5. The zero-cloaking rule

A static semantic tree is worthless if it is a decoy. The rule is absolute:

- `#semantic-root` is never hidden with `display: none`, `visibility: hidden`, `aria-hidden="true"`, or
  an off-screen trap, and its text and links are never removed after hydration.
- The canvas covers the semantic tree visually; the tree stays in the document flow and stays
  reachable for parsers, screen readers, and keyboard focus.
- Hydration reuses the existing nodes. Deleting and rebuilding the subtree at boot would flash the
  document and defeat the crawler-visible state.

Code that hides the root, or that drops text to keep the DOM small, is a bug, not an optimisation.

## 6. Runtime stage (M2, designed here, not implemented)

Hydration and patching are the next milestone and the module `:semantic-runtime-wasm` does not exist
yet. The design the two implemented stages must stay compatible with:

1. **Hydration** — on boot, the runtime scans `#semantic-root`, builds an id → element map, extracts
   the initial `HtmlSemanticNode` tree from the browser's `SemanticsOwner` using the exact same
   `SemanticsTreeExtractor`, and attaches to existing nodes by `data-cmp-id` instead of recreating
   them.
2. **Patching** — on semantics updates from the browser's `SemanticsOwner`, the runtime diffs the
   previous and next `HtmlSemanticNode` trees and applies minimal DOM mutations (`INSERT`,
   `UPDATE_TEXT`, `UPDATE_ATTR`, `MOVE`, `REMOVE`) with the same escaping and `SafeUrl` rules.
3. **Interaction bridge** — focus, `Tab`, and pointer events that land on a hydrated `<a href>` or
   `<button>` are forwarded to the Compose semantics action or the app router, so keyboard and screen
   reader users operate the real app.

## 7. Boundaries and risks

- **Build-time data is the initial state.** `remember` blocks that wait on the network produce the
  loading state in the static HTML. M2 patches the real content on the client; routes that must ship
  live data in the first response need M4 server rendering.
- **Semantic granularity is a design decision.** Tagging every layout container bloats the document and
  dilutes the signal. Declare landmarks and content, leave layout containers untagged.
- **Virtualised lists.** Items outside the composition are absent from both the semantics tree and
  the document. SEO-relevant lists must be plain containers, or the SSG must emit list links
  separately.
- **Verification.** Byte-identical repeat renders are asserted in tests; a real Lighthouse and Rich
  Results pass on a deployed sample app is part of M3 and not claimed here.
