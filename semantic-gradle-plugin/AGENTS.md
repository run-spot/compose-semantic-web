# `:semantic-gradle-plugin`

## Role

`semantic-gradle-plugin` is a standalone included Gradle build (`pluginManagement { includeBuild("semantic-gradle-plugin") }`)
that exposes the `run.thespot.compose.semantic` plugin. It wires build-time static site generation
(`generateSemanticHtml`) and Wasm distribution merging (`mergeSemanticSiteIntoWasmDist`) into
Compose Multiplatform applications.

## Entry points

- `SemanticWebPlugin.kt` — applies the `semanticWeb` extension, registers `generateSemanticHtml`
  and `mergeSemanticSiteIntoWasmDist` in task group `semantic`, applies optional `jvmRuntimeClasspath`
  + `compileKotlinJvm` fallback conventions when `siteClasspath` is unset, and hooks
  `wasmJsBrowserProductionWebpack` with `finalizedBy(mergeSemanticSiteIntoWasmDist)` when
  `mergeIntoWasmDist` is enabled.
- `SemanticWebExtension.kt` — DSL properties (`providerClass`, `baseUrl`, `outputDirectory`,
  `lang`, `scriptSrc`, `generatorMainClass`, `siteClasspath`, `mergeIntoWasmDist`,
  `wasmDistDirectory`).
- `GenerateSemanticHtmlTask.kt` — executes `generatorMainClass` (default
  `run.thespot.semantic.ssg.cli.SemanticSiteCli`) via injected `ExecOperations.javaexec` with
  `--provider`, `--base-url`, `--output`, `--lang`, and `--script-src`.
- `MergeSemanticSiteTask.kt` — overlays generated site files into `wasmDistDirectory` via
  `FileSystemOperations.copy` without deleting existing webpack `.js`/`.wasm` bundles.

## Process boundary and invariants

- **Process isolation.** The plugin never depends on `:semantic-ssg`, Compose UI, Skiko, or the
  Kotlin Gradle Plugin API. Instead, `GenerateSemanticHtmlTask` forks a JVM subprocess using the
  application's own `siteClasspath`, so the plugin stays decoupled from the host build's Kotlin and
  Compose classloaders and runs the application's own `SemanticSiteProvider`.
- **Clean, declared output directory.** `outputDirectory` is declared with `@OutputDirectory` and
  recreated before each run so deleted routes cannot leave stale files behind while unchanged inputs
  stay `UP-TO-DATE`.
- **Merge ordering.** Webpack writes its own `index.html` into the Wasm distribution directory;
  when `mergeIntoWasmDist` is true, `wasmJsBrowserProductionWebpack` is `finalizedBy`
  `mergeSemanticSiteIntoWasmDist` so generated semantic HTML, `sitemap.xml`, and `robots.txt` land
  afterwards without deleting `.js`/`.wasm` bundles.
- **Deterministic builds.** The plugin passes only declared inputs to the generator and never
  injects timestamps or random values.

## Verification

~~~bash
./gradlew :semantic-gradle-plugin:test
~~~

The Gradle TestKit functional suite tests task registration and defaults, validation of missing
`providerClass`/`baseUrl` and empty `siteClasspath`, end-to-end subprocess execution and `UP-TO-DATE`
caching with a fake Java generator, custom `outputDirectory`/`lang` argument forwarding, and
`mergeSemanticSiteIntoWasmDist` copying into a configured `wasmDistDirectory`.
