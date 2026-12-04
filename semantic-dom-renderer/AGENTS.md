# `:semantic-dom-renderer` agent guide

## Purpose

`:semantic-dom-renderer` implements the **DOM-First Hybrid Renderer** (`react-native-web` model) for
Compose Multiplatform Web:

- Uses pure Compose Runtime (`androidx.compose.runtime.AbstractApplier`, `ComposeNode`,
  `Recomposer`, `Composition`) with **zero Skiko and zero Compose UI Canvas dependency**.
- Provides Compose-idiomatic semantic primitives (`DomColumn`, `DomRow`, `DomBox`, `DomText`,
  `DomHeading`, `DomLink`, `DomButton`, `DomTextField`, `DomImage`, `DomList`, `DomListItem`,
  `DomForm`, landmark composables `DomHeader`/`DomNav`/`DomMain`/`DomSection`/`DomArticle`/
  `DomAside`/`DomFooter`) plus `CanvasIsland` as an explicit escape hatch for mounting optional
  Skia/2D/WebGL `<canvas>` islands inside a DOM-first document.
- Renders complete, deterministic HTML5 documents with SEO metadata on the JVM (`DomSsrRenderer` and
  `DomSsrSiteGenerator`) without Skiko, AWT, or a GPU, and hydrates/patches the live browser DOM in
  WasmJS (`hydrateDomApp` / `renderDomApp`).

## Key invariants

- **Zero Skiko / zero Compose UI dependency.** Do not apply `compose.multiplatform` and do not
  import `androidx.compose.ui.*` anywhere in this module. Only `androidx.compose.runtime.*` and
  `:semantic-core`'s pure HTML/SEO/security types (`HtmlTag`, `HtmlAttributePolicy`, `SafeUrl`,
  `SemanticId`, `PageMetadata`, `JsonLd`, `SitemapGenerator`, `RobotsTxtGenerator`) may be used.
- **Deterministic `data-cmp-id` matching `SemanticId`.** `DomRootNode.assignIds()` assigns `"c"` at
  the root, `"${parent.id}-k_<sanitizedKey>"` for keyed nodes (with `_<count>` disambiguation for
  duplicate sibling keys), and `"${parent.id}-<elementIndex>"` for unkeyed elements. Both JVM SSR
  and WasmJS hydration run the exact same `DomNodeApplier` and `assignIds()`.
- **Shared attribute and CSS security policy.** `DomElementNode.effectiveAttributes()` and
  `DomCanvasIslandNode.effectiveAttributes()` live in `commonMain` and enforce `HtmlAttributePolicy`,
  `SafeUrl`, and `CssSanitizer` before emitting attributes in either `DomHtmlSerializer` or
  `DomWebRenderer`. Inline event handlers (`on*`), `srcdoc`, unsafe URL schemes (`javascript:`,
  `vbscript:`, `data:`, `file:`), and CSS injection payloads (`{`, `}`, `;`, `<`, `>`, `\`, `url(`,
  `expression(`, `@import`, control chars) are dropped.
- **No raw HTML sinks in browser code.** `DomWebRenderer` uses strict DOM APIs (`createElement`,
  `createTextNode`, `setAttribute`, `removeAttribute`, `insertBefore`, `removeChild`) and never
  writes `innerHTML`, `outerHTML`, or `insertAdjacentHTML`.
- **IME-safe input handling.** `DomWebRenderer` tracks active IME composition (`compositionstart` /
  `compositionend`) per element ID so Korean/Japanese/Chinese composition is never interrupted by
  recomposition writes, and finalized text is dispatched on `compositionend`.
- **Kotlin/Wasm `Any` vs `JsAny` boundary.** Browser DOM objects (`org.w3c.dom.*`) are `JsAny` and
  not subtypes of `kotlin.Any`. `CanvasIsland.onMount` receives a `BrowserCanvasElement` (a Kotlin
  subclass of `DomMountedCanvas`) wrapping the live `HTMLCanvasElement`, and Wasm lookup maps are
  keyed by `String` (`data-cmp-id`) rather than DOM node references.

## Package map

- `run.thespot.semantic.dom` (`commonMain`): `DomModifier`, `CssSanitizer`, `DomNode` hierarchy,
  `DomNodeApplier`, `DomPrimitives` (`DomColumn`, `DomRow`, `DomBox`, landmarks, content,
  `DomTextField`, `CanvasIsland`), `DomMountedCanvas`, `DomHtmlRenderOptions`, `DomHtmlSerializer`.
- `run.thespot.semantic.dom.ssr` (`jvmMain`): `DomSsrRenderer`, `DomSsrSiteGenerator`,
  `DomSsrSiteSpec`, `DomSsrSitemapOptions`, `DomSsrSiteResult`.
- `run.thespot.semantic.dom.web` (`wasmJsMain`): `hydrateDomApp`, `renderDomApp`, `DomAppHandle`,
  `DomHydrationStats`, `BrowserCanvasElement`, `asHtmlCanvasElementOrNull`.

## Validation

~~~bash
./gradlew :semantic-dom-renderer:jvmTest
./gradlew :semantic-dom-renderer:wasmJsBrowserTest
~~~
