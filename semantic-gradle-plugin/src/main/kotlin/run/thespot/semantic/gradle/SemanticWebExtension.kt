package run.thespot.semantic.gradle

import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.model.ObjectFactory
import org.gradle.api.provider.Property
import javax.inject.Inject

/**
 * Gradle DSL extension (`semanticWeb { ... }`) configuring static semantic site generation and
 * optional Wasm distribution merging.
 */
abstract class SemanticWebExtension @Inject constructor(objects: ObjectFactory) {
    /** Fully-qualified name of the application class implementing `SemanticSiteProvider`. Required. */
    abstract val providerClass: Property<String>

    /** Absolute `http` or `https` base URL of the published site. Required. */
    abstract val baseUrl: Property<String>

    /** Output directory for generated HTML, `sitemap.xml`, and `robots.txt`. Defaults to `build/semantic-site`. */
    abstract val outputDirectory: DirectoryProperty

    /** BCP 47 language tag passed as `--lang` to the generator CLI. Defaults to `"en"`. */
    abstract val lang: Property<String>

    /** Hydration script source passed as `--script-src` to the generator CLI. Defaults to `"/app.js"`. */
    abstract val scriptSrc: Property<String>

    /** Main class invoked via `javaexec`. Defaults to `run.thespot.semantic.ssg.cli.SemanticSiteCli`. */
    abstract val generatorMainClass: Property<String>

    /** Application JVM compiled classes and runtime dependencies used to run the generator subprocess. */
    val siteClasspath: ConfigurableFileCollection = objects.fileCollection()

    /**
     * When true, `wasmJsBrowserProductionWebpack` (if present) is finalized by
     * `mergeSemanticSiteIntoWasmDist` so the generated `index.html` overwrites webpack's shell.
     * Defaults to `false`.
     */
    abstract val mergeIntoWasmDist: Property<Boolean>

    /**
     * Destination directory for `mergeSemanticSiteIntoWasmDist`. Defaults to
     * `build/dist/wasmJs/productionExecutable`.
     */
    abstract val wasmDistDirectory: DirectoryProperty
}
