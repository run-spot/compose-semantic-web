@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.runtime.wasm

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLElement
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.htmlSemantic
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame

class SemanticRuntimeLoopBrowserTest {
    @Test
    fun requestAnimationFrameLoopPatchesDomAfterStateMutation(): Promise<JsAny?> = withSkikoReadyAsync {
        val root = document.createElement("div") as HTMLElement
        root.id = "semantic-root-loop-test"
        document.body!!.appendChild(root)

        var label by mutableStateOf("Initial count: 0")
        val scene = ImageComposeScene(width = 400, height = 200) {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText(label, Modifier.htmlSemantic(HtmlTag.H1))
            }
        }

        scene.render(0L).close()
        val owner = scene.semanticsOwners.first()
        val handle = attachSemanticRuntime(
            owner = owner,
            document = document,
            options = SemanticRuntimeOptions(rootElementId = root.id),
        )

        val headingBefore = root.querySelector("h1[data-cmp-id]")
        assertNotNull(headingBefore)
        assertEquals("Initial count: 0", headingBefore.textContent)

        label = "Updated count: 1"
        scene.render(16_000_000L).close()

        Promise { resolve, reject ->
            fun waitFrames(remaining: Int) {
                if (remaining <= 0) {
                    try {
                        val headingAfter = root.querySelector("h1[data-cmp-id]")
                        assertNotNull(headingAfter)
                        assertSame(headingBefore, headingAfter)
                        assertEquals("Updated count: 1", headingAfter.textContent)
                        resolve(null)
                    } catch (t: Throwable) {
                        reject(t.toJsReference())
                    } finally {
                        handle.close()
                        scene.close()
                        root.parentNode?.removeChild(root)
                    }
                } else {
                    window.requestAnimationFrame {
                        waitFrames(remaining - 1)
                    }
                }
            }
            waitFrames(3)
        }
    }

    @Test
    fun syncNowPatchesImmediatelyAndNoOpsAfterClose(): Promise<JsAny?> = withSkikoReady {
        val root = document.createElement("div") as HTMLElement
        root.id = "semantic-root-syncnow-test"
        document.body!!.appendChild(root)

        var label by mutableStateOf("Step 1")
        val scene = ImageComposeScene(width = 400, height = 200) {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText(label, Modifier.htmlSemantic(HtmlTag.P))
            }
        }

        var handle: SemanticRuntimeHandle? = null
        try {
            scene.render(0L).close()
            handle = attachSemanticRuntime(
                owner = scene.semanticsOwners.first(),
                document = document,
                options = SemanticRuntimeOptions(rootElementId = root.id),
            )
            val paragraph = root.querySelector("p[data-cmp-id]")
            assertNotNull(paragraph)
            assertEquals("Step 1", paragraph.textContent)

            label = "Step 2"
            scene.render(16_000_000L).close()
            val patchResult = handle.syncNow()
            assertEquals(1, patchResult.operations.size)
            assertSame(paragraph, root.querySelector("p[data-cmp-id]"))
            assertEquals("Step 2", paragraph.textContent)

            handle.close()
            label = "Step 3"
            scene.render(32_000_000L).close()
            val afterClose = handle.syncNow()
            assertEquals(emptyList(), afterClose.operations)
            assertEquals("Step 2", paragraph.textContent)
        } finally {
            handle?.close()
            scene.close()
            root.parentNode?.removeChild(root)
        }
    }
}
