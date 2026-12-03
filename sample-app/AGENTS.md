# `:sample-app`

## Role

`sample-app` is a multi-route Compose Multiplatform (`jvm` + `wasmJs`) reference application wired
end-to-end with `run.thespot.compose.semantic` (`:semantic-gradle-plugin`), `:semantic-core`,
`:semantic-ssg`, and `:semantic-runtime-wasm`. It proves the full pipeline from shared Compose UI
composables to generated static HTML, `sitemap.xml`, `robots.txt`, and live Wasm hydration.

## Entry points

- `commonMain/.../SampleSite.kt` — `SampleSite.routes` (`/`, `/about`, `/guides`), shared
  `SiteChrome`, route pages (`HomePage`, `AboutPage`, `GuidesPage`), `SampleApp`, and per-route
  Open Graph, Twitter Card, and schema.org JSON-LD metadata.
- `jvmMain/.../SampleSiteProvider.kt` — `SemanticSiteProvider` implementation invoked by
  `generateSemanticHtml` to produce the static site spec.
- `wasmJsMain/.../Main.kt` — browser `main()` that swaps `<canvas id="ComposeTarget">` for
  `<div id="ComposeTarget">` and mounts `ComposeViewport` with `SampleApp`.

## Generation and test pipeline

1. `./gradlew :sample-app:generateSemanticHtml` executes `SemanticSiteCli` on `:sample-app`'s JVM
   runtime classpath, invoking `SampleSiteProvider` and writing `index.html`, `about/index.html`,
   `guides/index.html`, `sitemap.xml`, and `robots.txt` into `sample-app/build/semantic-site/`.
2. `:sample-app:jvmTest` (`GeneratedSiteTest`) depends on `generateSemanticHtml` and validates the
   generated HTML landmarks, single `<h1>` per page, canonical/Open Graph/Twitter metadata, valid
   JSON-LD blocks, namespace-aware `sitemap.xml`, and `robots.txt`.
3. `generateSampleMarkupSource` turns the generated `index.html` and `about/index.html` into
   `build/generated/sample-markup/wasmJsTest/kotlin/run/thespot/semantic/sample/GeneratedSiteMarkup.kt`.
4. `:sample-app:wasmJsBrowserTest` (`SampleHydrationBrowserTest`) loads `GeneratedSiteMarkup.HOME_HTML`
   into headless Chrome, composes `HomePage` inside `ImageComposeScene`, attaches
   `attachSemanticRuntime`, verifies every existing `data-cmp-id` element is reused in place, and
   verifies `OnClick` activation on a nav link and clean `close()` teardown.

## Verification

~~~bash
export JAVA_HOME=/Library/Java/JavaVirtualMachines/temurin-17.jdk/Contents/Home
export CHROME_BIN="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"

./gradlew :sample-app:jvmTest
./gradlew :sample-app:wasmJsBrowserTest
~~~
