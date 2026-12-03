@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.runtime.wasm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.SemanticId
import run.thespot.semantic.core.SemanticsTreeExtractor
import run.thespot.semantic.core.htmlSemantic
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SemanticActivationBrowserTest {
    @Test
    fun clickOnHydratedElementInvokesComposeOnClickAndIgnoresPlainNodes(): Promise<JsAny?> = withSkikoReady {
        val root = document.createElement("div") as HTMLElement
        root.id = "semantic-root-activation-test"
        document.body!!.appendChild(root)

        var clicks = 0
        val scene = ImageComposeScene(width = 400, height = 200) {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                BasicText(
                    "Go",
                    Modifier.htmlSemantic(HtmlTag.Button).clickable { clicks++ },
                )
                BasicText(
                    "Plain text",
                    Modifier.htmlSemantic(HtmlTag.P),
                )
            }
        }

        var handle: SemanticRuntimeHandle? = null
        try {
            scene.render(0L).close()
            val owner = scene.semanticsOwners.first()
            val extracted = SemanticsTreeExtractor.extractWithIndex(owner)
            assertFalse(SemanticId.ROOT_ID in extracted.nodesById, "Synthetic root must not be indexed")
            assertEquals(setOf("c-0", "c-0-0", "c-0-1"), extracted.nodesById.keys)

            handle = attachSemanticRuntime(
                owner = owner,
                document = document,
                options = SemanticRuntimeOptions(rootElementId = root.id),
            )

            val button = root.querySelector("button[data-cmp-id]") as? HTMLElement
            val paragraph = root.querySelector("p[data-cmp-id]") as? HTMLElement
            assertNotNull(button)
            assertNotNull(paragraph)
            assertEquals("Go", button.textContent)

            val buttonEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
            button.dispatchEvent(buttonEvent)
            assertEquals(1, clicks)
            assertTrue(buttonEvent.defaultPrevented, "Handled click must prevent default navigation")

            val plainEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
            paragraph.dispatchEvent(plainEvent)
            assertEquals(1, clicks)
            assertFalse(plainEvent.defaultPrevented, "Unhandled node must leave default behavior intact")

            // Closing the handle must detach the click listener.
            handle.close()
            button.click()
            assertEquals(1, clicks)
        } finally {
            handle?.close()
            scene.close()
            root.parentNode?.removeChild(root)
        }
    }
}
