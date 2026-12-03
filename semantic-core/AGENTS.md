# `:semantic-core`

## Role

`semantic-core` owns the multiplatform declaration contract and pure semantics extractor shared by
every consumer of this repository: the tags a composable can serialize to, the spec that carries its
meaning, the `SemanticsPropertyKey` and modifier that attach a spec to any standard Compose UI
composable, the pure extractor that reads Compose's semantics tree, the `HtmlSemanticNode` model,
deterministic node identity, the route and page-metadata types, and safe URL handling. It is the
only module an app's `commonMain` depends on.

Declarations live in Compose's own semantics tree rather than a parallel wrapper hierarchy, so
Android, iOS, desktop, and Wasm accessibility as well as headless extraction all observe the same
nodes. There is no custom applier and no HTML wrapper composable set.

## Entry points

- `HtmlTag.kt` — the element a node serializes to (`htmlName`, `isVoid`).
- `HtmlSemanticSpec.kt` — immutable tag, text, `href`, `src`, `alt`, `role`, `aria-label`, and extra
  attributes.
- `HtmlSemanticModifier.kt` — `HtmlSemanticPropertyKey`, `SemanticsPropertyReceiver.htmlSemanticSpec`,
  and `Modifier.htmlSemantic(...)` (uses `Modifier.semantics(mergeDescendants = false)`).
- `HtmlSemanticNode.kt` and `SemanticId.kt` — the three-kind tree model (tagged, bare text,
  transparent root), `snapshot()`, `walk()`, `signature()`, and the structural id (`c`, `c-0`,
  `c-0-2`) that becomes `data-cmp-id`.
- `HtmlAttributePolicy.kt` — shared attribute safety rules (`reservedAttributeNames`,
  `urlAttributeNames`, `isSafeName`, `sanitizeValue`) used by both `:semantic-ssg` and
  `:semantic-runtime-wasm`.
- `HtmlSemanticDomModel.kt` — `HtmlSemanticDomChild`, `HtmlSemanticAttributes.of`, and
  `HtmlSemanticDomModel.childrenOf` defining the canonical DOM representation of any node.
- `SemanticDomDiff.kt` — `SemanticDomOperation` and `SemanticDomDiff.diff(previous, next)` computing
  deterministic DOM patch operations.
- `SemanticHydration.kt` — `SemanticElementDescriptor`, `HydrationPlan`, and
  `SemanticHydration.plan` matching target elements against existing DOM descriptors.
- `SemanticsTreeExtractor.kt` — pure `extract(owner)`, `extract(root)`, and `extractWithIndex(owner)`
  returning `ExtractedSemantics(tree, nodesById)`.
- `SemanticRoute.kt` — `SemanticRoute(path, metadata, content)` and `PageMetadata` (with
  `ogType`, `ogUrl`, `ogImage`, `ogSiteName`, `twitter`, `structuredData`, and ordered `openGraph()`
  defaults).
- `Sitemap.kt` — `SitemapChangeFrequency`, `SitemapEntry`, and `SitemapGenerator` (`generate`,
  `absoluteUrl`) for deterministic Sitemaps 0.9 XML serialization.
- `RobotsTxt.kt` — `RobotsRule`, `RobotsTxtConfig`, and `RobotsTxtGenerator` for deterministic
  `robots.txt` serialization.
- `SeoMetadata.kt` — `OpenGraphType`, `TwitterCardType`, `MetaTag`, and `TwitterCard`.
- `JsonLd.kt` — typed schema.org JSON-LD builders (`WebSite`, `WebPage`, `Article`,
  `BreadcrumbList`, `BreadcrumbItem`) with deterministic compact JSON serialization.
- `SafeUrl.kt` — `SafeUrl.sanitize`, the only place that decides whether a URL may be serialized.

## Dependencies

- Depends on: the Compose runtime and Compose UI (`androidx.compose.ui.Modifier`,
  `androidx.compose.ui.semantics.*`), from the version catalog. No platform types, no coroutines, no
  serialization, no DOM.
- Depended on by: `:semantic-ssg` (build-time extraction) and `:semantic-runtime-wasm` (Wasm
  hydration and patching).

## Module rules

- Public API stays small and documented; anything a renderer does not need is `internal`.
- `Modifier.htmlSemantic(...)` sets `mergeDescendants = false` so element boundaries remain visible
  to `SemanticsTreeExtractor`. Compose keeps one `SemanticsConfiguration` per layout node, so a later
  `htmlSemantic` call in the same modifier chain replaces the earlier value on that node.
- `SemanticsConfiguration` has no `getOrNull` extension in Compose Multiplatform 1.12.1; always read
  properties with `config.getOrElseNullable(key) { null }`.
- `SemanticsTreeExtractor` reads `owner.unmergedRootSemanticsNode` and extracts visible text with
  precedence `SemanticsProperties.Text` → `SemanticsProperties.EditableText` →
  `SemanticsProperties.ContentDescription` (ignoring blank strings), never includes the scene root's
  own configuration, and preserves child order without sorting.
- Node identity is assigned by `SemanticId.assign` from tree position only. Never make an id depend on
  time, hash iteration order, or object identity.

## Verification

~~~bash
./gradlew :semantic-core:jvmTest        # JVM targets of the shared suites
./gradlew :semantic-core:allTests       # every host-runnable target (macOS for Apple targets)
~~~

`commonTest` covers tag names, `SemanticsConfiguration` round-trip and replacement for
`HtmlSemanticPropertyKey`, `HtmlSemanticNode.snapshot()` preserving bare text, `signature()`, id
assignment, safe URLs, attribute policy, canonical DOM projection, DOM diffing and replay,
hydration planning, and OpenGraph defaults. Add a test next to the contract you change.
