@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.runtime.wasm

import kotlin.js.JsAny
import kotlin.js.JsModule
import kotlin.js.Promise

@JsModule("./skiko.mjs")
private external object SkikoRuntimeModule {
    val awaitSkiko: Promise<JsAny?>
}

/**
 * Runs [block] once Skiko's WebAssembly runtime (`skiko.wasm`) has finished loading, returning a
 * [Promise] so Karma waits for the assertion to settle before completing the test.
 */
internal fun withSkikoReady(block: () -> Unit): Promise<JsAny?> =
    SkikoRuntimeModule.awaitSkiko.then {
        block()
        null
    }

/**
 * Runs an asynchronous [block] returning a [Promise] once Skiko's WebAssembly runtime has finished
 * loading.
 */
internal fun withSkikoReadyAsync(block: () -> Promise<JsAny?>): Promise<JsAny?> =
    SkikoRuntimeModule.awaitSkiko.then {
        block()
    }
