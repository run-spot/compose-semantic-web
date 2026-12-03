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
HTML tree that says the same thing, at the same time, without maintaining a second page by hand.

## 2. The three stages

```text
 commonMain (app code)                 build time (JVM)                 runtime (wasmJs, M2)
 ────────────────────                  ─────────────────                ─────────────────────
 Modifier.htmlSemantic(...)   ──►      Headless Recomposer       ──►    Hydration by data-cmp-id
 semantic primitives                   SemanticApplier                  Incremental DOM patches
        │                              HtmlSemanticNode tree            Event bridge
        ▼                              SemanticHtmlRenderer                    │
 HtmlSemanticSpec                             │                                ▼
 (inert on every platform)                    ▼                        live document matches
                                      dist/index.html                  the composed tree
```

### Stage 1 — declaration (`:semantic-core`, `commonMain`)

The app marks meaning where it already writes UI:

```kotlin
Main {
    H1(post.title)
    Nav { A(href = "/", text = "Home") }
    Section(modifier = Modifier.htmlSemantic(HtmlTag.Section, ariaLabel = "Comments")) {
        P(post.summary)
    }
}
```

Two equivalent surfaces exist:

- **Primitives** — `Main`, `Header`, `Nav`, `Section`, `Article`, `Footer`, `H1`–`H3`, `P`, `Span`,
  `Ul`, `Li`, `A`, `Button`, `Img`, `Input`. Each builds an `HtmlSemanticSpec` and composes a node.
- **`Modifier.htmlSemantic(...)`** — attaches a spec to any layout, so an existing `Box`/`Column` can
  become a `<section>`, and a primitive can receive `role`, `aria-label`, or extra attributes. The
  nearest declaration in the modifier chain wins, and attributes merge.

On Android, iOS, desktop, and Wasm the declarations are data. They do not measure, draw, or change the
semantics tree; a Composable that only marks meaning behaves exactly as before.

### Stage 2 — extraction (`:semantic-ssg`, build time)

The SSG composes a route without a window:

1. A root `HtmlSemanticNode` and a `SemanticApplier` (`AbstractApplier<HtmlSemanticNode>`) are created.
2. A `Recomposer` is created on a `BroadcastFrameClock`; `runRecomposeAndApplyChanges()` runs in a
   background scope, and `Composition(applier, recomposer).setContent { route.content() }` composes
   the route once.
3. Frames are pumped until the recomposer reports no pending work, so `LaunchedEffect`s that only take
   a frame have settled.
4. `SemanticId.assign(root)` gives every node its structural path, then the tree is returned and the
   composition is disposed.

The applier is the entire reason the app code does not need a Compose UI `Owner`: nodes are inserted
into a plain tree instead of a layout tree, so no measure or draw pass is needed and no Skia, view
system, or browser is involved.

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

`SemanticSiteGenerator` maps routes to files (`/` → `index.html`, `/about` → `about/index.html`) so the
output can be copied straight into the Wasm distribution directory.

## 3. Node identity

`data-cmp-id` is a **structural path**: the root is `c`, its children are `c-0`, `c-1`, and a
grandchild is `c-0-2`. The rules:

- The path is computed from composition order only, never from time, randomness, or object identity,
  so the same build produces the same ids and hydration can match nodes one by one.
- Ids are recomputed after every composition pass. An insertion or reorder shifts the paths of its
  later siblings, which is correct for the static build but not yet sufficient for animated lists;
  M2 adds app-level `key` support so a moving item keeps its id.
- Untagged containers take part in the path but serialize to nothing, so the visible document stays
  flat while the ids still describe the composition.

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

1. **Hydration** — on boot, the runtime scans `#semantic-root`, builds an id → element map, and attaches
   the composed tree to the existing nodes instead of recreating them.
2. **Patching** — `Modifier.Node` attach/update/detach events and `onGloballyPositioned` are queued per
   frame; at the end of the frame the runtime applies only the differences
   (`INSERT`, `UPDATE_TEXT`, `UPDATE_ATTR`, `MOVE`, `REMOVE`) with the same escaping rules.
3. **Interaction bridge** — focus, `Tab`, and pointer events that land on a hydrated `<a href>` or
   `<button>` are forwarded to the Compose semantics action or the app router, so keyboard and screen
   reader users operate the real app.

## 7. Boundaries and risks

- **Build-time data is the initial state.** `remember` blocks that wait on the network produce the
  loading state in the static HTML. M2 patches the real content on the client; routes that must ship
  live data in the first response need M4 server rendering.
- **Semantic granularity is a design decision.** Tagging every layout container bloats the document and
  dilutes the signal. Declare landmarks and content, leave layout containers untagged.
- **Virtualised lists.** Items outside the composition are absent from both the tree and the document.
  SEO-relevant lists must be plain containers, or the SSG must emit list links separately.
- **Verification.** Byte-identical repeat renders are asserted in tests; a real Lighthouse and Rich
  Results pass on a deployed sample app is part of M3 and not claimed here.
