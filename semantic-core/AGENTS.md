# `:semantic-core`

## Role

`semantic-core` owns the multiplatform declaration contract shared by every consumer of this
repository: the tags a composable can serialize to, the spec that carries its meaning, the modifier
that attaches a spec to any layout, the node model the SSG collects, deterministic node identity, the
route and page-metadata types, and safe URL handling. It is the only module an app's `commonMain`
depends on.

Nothing here renders, measures, draws, or touches a DOM or a platform framework. On Android, iOS,
desktop, and Wasm the whole module is inert data: the primitives compose nodes only when a headless
applier is installed, and the modifier is a plain `Modifier.Element` anywhere else.

## Entry points

- `HtmlTag.kt` — the element a node serializes to (`htmlName`, `isVoid`).
- `HtmlSemanticSpec.kt` — tag, text, `href`, `alt`, `role`, `aria-label`, and extra attributes.
- `HtmlSemanticModifier.kt` — `Modifier.htmlSemantic(...)` (declaration), `htmlSemanticSpecOrNull()`
  (nearest declaration wins), `withoutHtmlSemantic()` (strip before handing a modifier elsewhere).
- `HtmlSemanticNode.kt` and `SemanticId.kt` — the tree model, `walk()`, and the structural id
  (`c`, `c-0`, `c-0-2`) that becomes `data-cmp-id`.
- `SemanticRoute.kt` — `SemanticRoute(path, metadata, content)` and `PageMetadata` with
  `openGraph()` defaults.
- `SemanticScope.kt` — the primitives (`Group`, `Main`, `Header`, `Nav`, `Section`, `Article`,
  `Footer`, `H1`–`H3`, `P`, `Span`, `Ul`, `Li`, `A`, `Button`, `Img`, `Input`) and `SemanticApplier`.
- `SafeUrl.kt` — `SafeUrl.sanitize`, the only place that decides whether a URL may be serialized.

## Dependencies

- Depends on: the Compose runtime and Compose UI (`androidx.compose.ui.Modifier`), from the version
  catalog. No platform types, no coroutines, no serialization, no DOM.
- Depended on by: `:semantic-ssg` (build-time extraction) and, at M2, `:semantic-runtime-wasm`.

## Module rules

- Public API stays small and documented; anything a renderer does not need is `internal`.
- A primitive builds its own spec and then merges the caller's `Modifier.htmlSemantic(...)` over it:
  non-null modifier fields win, attributes are unioned with the modifier winning conflicts.
- `Group` is the structural container and carries no tag unless the caller's modifier provides one.
- Node identity is assigned by `SemanticId.assign` from tree position only. Never make an id depend on
  time, hash iteration order, or object identity.
- `Button(onClick)` must not run its lambda during composition. Click and focus bridging is M2 work.

## Verification

~~~bash
./gradlew :semantic-core:jvmTest        # JVM targets of the shared suites
./gradlew :semantic-core:allTests       # every host-runnable target (macOS for Apple targets)
~~~

`commonTest` covers tag names, modifier reading and stripping, spec merging, id assignment, safe URLs,
and OpenGraph defaults. Add a test next to the contract you change.
