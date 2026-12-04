@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.runtime.wasm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.browser.document
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import run.thespot.semantic.core.SemanticExtractionPolicy
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Verifies design-system-agnostic Foundation semantics inference on WasmJS:
 * zero `Modifier.htmlSemantic` calls are used anywhere in the composed tree, yet interactive
 * buttons, switches, and IME-safe text fields hydrate and bridge events directly back to Compose.
 */
class FoundationInferenceHydrationBrowserTest {
    @Test
    fun hydratesZeroTagFoundationUiBridgesOnClickAndImeSafeSetText(): Promise<JsAny?> = withSkikoReady {
        val root = document.createElement("div") as HTMLElement
        root.id = "semantic-root-foundation-inference"
        document.body!!.appendChild(root)

        var clicks by mutableIntStateOf(0)
        var darkMode by mutableStateOf(false)
        var query by mutableStateOf("")

        val scene = ImageComposeScene(width = 480, height = 360) {
            Column {
                BasicText(
                    text = "Settings",
                    modifier = Modifier.semantics { heading() },
                )
                Box(
                    modifier = Modifier
                        .size(140.dp, 40.dp)
                        .semantics { testTag = "action-btn" }
                        .clickable(role = Role.Button) { clicks++ },
                ) {
                    BasicText("Count: $clicks")
                }
                Box(
                    modifier = Modifier
                        .size(64.dp, 32.dp)
                        .semantics {
                            testTag = "dark-switch"
                            role = Role.Switch
                            contentDescription = "Dark mode"
                            toggleableState = if (darkMode) ToggleableState.On else ToggleableState.Off
                        }
                        .clickable(role = Role.Switch) { darkMode = !darkMode },
                )
                Box(
                    modifier = Modifier
                        .size(220.dp, 40.dp)
                        .semantics {
                            testTag = "query-field"
                            contentDescription = "Query"
                            editableText = AnnotatedString(query)
                            setText { next ->
                                query = next.text
                                true
                            }
                        },
                )
            }
        }

        var handle: SemanticRuntimeHandle? = null
        try {
            scene.render(0L).close()
            val owner = scene.semanticsOwners.first()

            handle = attachSemanticRuntime(
                owner = owner,
                document = document,
                options = SemanticRuntimeOptions(
                    rootElementId = root.id,
                    extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                ),
            )

            val heading = root.querySelector("h2[data-cmp-id]") as? HTMLElement
            val button = root.querySelector("button[data-cmp-id='c-k_action-btn']") as? HTMLElement
            val switchEl = root.querySelector("button[data-cmp-id='c-k_dark-switch']") as? HTMLElement
            val inputEl = root.querySelector("input[data-cmp-id='c-k_query-field']") as? HTMLInputElement
            assertNotNull(heading)
            assertNotNull(button)
            assertNotNull(switchEl)
            assertNotNull(inputEl)

            assertEquals("Settings", heading.textContent)
            assertEquals("Count: 0", button.textContent)
            assertEquals("switch", switchEl.getAttribute("role"))
            assertEquals("false", switchEl.getAttribute("aria-checked"))

            // 1. Click inferred button & switch -> updates Compose state & patches DOM
            button.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
            switchEl.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
            scene.render(16_000_000L).close()
            handle.syncNow()

            assertEquals(1, clicks)
            assertEquals(true, darkMode)
            assertEquals("Count: 1", button.textContent)
            assertEquals("true", switchEl.getAttribute("aria-checked"))

            // 2. Standard typing invokes SemanticsActions.SetText
            inputEl.value = "montage"
            inputEl.dispatchEvent(foundationBubblingEvent("input"))
            assertEquals("montage", query)

            // 3. IME composition defers SetText until compositionend
            inputEl.dispatchEvent(foundationBubblingEvent("compositionstart"))
            inputEl.value = "montage ㅎ"
            inputEl.dispatchEvent(foundationBubblingEvent("input"))
            assertEquals("montage", query, "Intermediate IME input must not fire SetText prematurely")

            inputEl.value = "montage 한글"
            inputEl.dispatchEvent(foundationBubblingEvent("compositionend"))
            assertEquals("montage 한글", query, "compositionend must commit finalized IME text via SetText")
        } finally {
            handle?.close()
            scene.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun foundationMirrorSyncsSharedStateWithoutDrawingSkia(): Promise<JsAny?> = withSkikoReady {
        val root = document.createElement("div") as HTMLElement
        root.id = "semantic-root-foundation-mirror"
        document.body!!.appendChild(root)

        var counter by mutableIntStateOf(0)
        var text by mutableStateOf("hello")

        val handle = attachSemanticFoundationMirror(
            document = document,
            options = SemanticRuntimeOptions(
                rootElementId = root.id,
                extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
            ),
            viewportWidth = 480,
            viewportHeight = 320,
        ) {
            Column {
                Box(
                    modifier = Modifier
                        .size(140.dp, 40.dp)
                        .semantics { testTag = "mirror-btn" }
                        .clickable(role = Role.Button) { counter++ },
                ) {
                    BasicText("Counter: $counter")
                }
                Box(
                    modifier = Modifier
                        .size(200.dp, 40.dp)
                        .semantics {
                            testTag = "mirror-input"
                            editableText = AnnotatedString(text)
                            setText { next ->
                                text = next.text
                                true
                            }
                        },
                )
            }
        }

        try {
            val btn = root.querySelector("button[data-cmp-id='c-k_mirror-btn']") as? HTMLElement
            val input = root.querySelector("input[data-cmp-id='c-k_mirror-input']") as? HTMLInputElement
            assertNotNull(btn)
            assertNotNull(input)
            assertEquals("Counter: 0", btn.textContent)
            assertEquals("hello", input.value)

            // Mutate shared state (as ComposeViewport would) and verify mirror patches DOM
            counter = 5
            handle.syncNow()
            assertEquals("Counter: 5", btn.textContent)

            // Click DOM button -> updates shared Compose state back!
            btn.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
            handle.syncNow()
            assertEquals(6, counter)
            assertEquals("Counter: 6", btn.textContent)

            // IME-safe SetText via mirror bridge
            input.dispatchEvent(foundationBubblingEvent("compositionstart"))
            input.value = "원티드 ㅁ"
            input.dispatchEvent(foundationBubblingEvent("input"))
            assertEquals("hello", text)
            input.value = "원티드 몽타주"
            input.dispatchEvent(foundationBubblingEvent("compositionend"))
            assertEquals("원티드 몽타주", text)
        } finally {
            handle.close()
            root.parentNode?.removeChild(root)
        }
    }
}

private fun foundationBubblingEvent(type: String): Event =
    js("new Event(type, { bubbles: true })")
