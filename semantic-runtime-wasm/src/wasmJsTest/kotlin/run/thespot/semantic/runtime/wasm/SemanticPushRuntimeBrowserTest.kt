@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.runtime.wasm

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.HTMLTextAreaElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import run.thespot.semantic.core.HtmlSemanticNode
import run.thespot.semantic.core.HtmlSemanticSpec
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.RegisteredSemanticSnapshot
import run.thespot.semantic.core.SemanticBounds
import run.thespot.semantic.core.SemanticId
import run.thespot.semantic.core.SemanticInputBinding
import run.thespot.semantic.core.SemanticOverlayMode
import run.thespot.semantic.core.SemanticRegistry
import run.thespot.semantic.core.SemanticRegistryProvider
import run.thespot.semantic.core.SemanticStyleHint
import run.thespot.semantic.core.htmlSemantic
import run.thespot.semantic.core.htmlSemanticInput
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SemanticPushRuntimeBrowserTest {
    private fun mountRoot(id: String): HTMLElement {
        val el = document.createElement("div") as HTMLElement
        el.id = id
        document.body!!.appendChild(el)
        return el
    }

    @Test
    fun attachSemanticRegistryHydratesStaticMarkupInPlaceAndReusesNodes(): Promise<JsAny?> = withSkikoReady {
        val root = mountRoot("semantic-root-push-hydrate")
        val seedTree = HtmlSemanticNode(spec = null).apply {
            val main = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Main))
            main.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.H1, text = "Welcome")))
            val nav = HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.Nav, ariaLabel = "Primary"))
            nav.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.A, text = "Home", href = "/")))
            nav.children.add(HtmlSemanticNode(HtmlSemanticSpec(HtmlTag.A, text = "About", href = "/about")))
            main.children.add(nav)
            children.add(main)
            SemanticId.assign(this)
        }
        SemanticDomPatcher(document, root).render(seedTree, LinkedHashMap())
        // Simulate SSG pretty-printed indentation whitespace around elements.
        root.insertBefore(document.createTextNode("\n  "), root.firstChild)
        root.appendChild(document.createTextNode("\n"))

        val beforeMain = root.querySelector("""[data-cmp-id="c-0"]""")
        val beforeH1 = root.querySelector("""[data-cmp-id="c-0-0"]""")
        val beforeNav = root.querySelector("""[data-cmp-id="c-0-1"]""")
        val beforeHome = root.querySelector("""[data-cmp-id="c-0-1-0"]""")
        val beforeAbout = root.querySelector("""[data-cmp-id="c-0-1-1"]""")
        assertNotNull(beforeMain)
        assertNotNull(beforeH1)
        assertNotNull(beforeNav)
        assertNotNull(beforeHome)
        assertNotNull(beforeAbout)

        val registry = SemanticRegistry()
        val scene = ImageComposeScene(width = 400, height = 300, density = Density(1f)) {
            SemanticRegistryProvider(registry) {
                Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                    Box(Modifier.htmlSemantic(HtmlTag.H1, text = "Welcome"))
                    Column(Modifier.htmlSemantic(HtmlTag.Nav, ariaLabel = "Primary")) {
                        Box(Modifier.htmlSemantic(HtmlTag.A, text = "Home", href = "/"))
                        Box(Modifier.htmlSemantic(HtmlTag.A, text = "About", href = "/about"))
                    }
                }
            }
        }

        var handle: SemanticRegistryHandle? = null
        try {
            scene.render(0L).close()
            handle = attachSemanticRegistry(
                registry = registry,
                document = document,
                options = SemanticRuntimeOptions(rootElementId = root.id),
            )

            assertEquals(1, handle.syncCount)
            assertFalse(registry.isDirty)
            assertSame(beforeMain, root.querySelector("""[data-cmp-id="c-0"]"""))
            assertSame(beforeH1, root.querySelector("""[data-cmp-id="c-0-0"]"""))
            assertSame(beforeNav, root.querySelector("""[data-cmp-id="c-0-1"]"""))
            assertSame(beforeHome, root.querySelector("""[data-cmp-id="c-0-1-0"]"""))
            assertSame(beforeAbout, root.querySelector("""[data-cmp-id="c-0-1-1"]"""))
            assertEquals("Welcome", beforeH1.textContent)

            // No-op when not dirty.
            val idleResult = handle.syncNow()
            assertEquals(emptyList(), idleResult.operations)
            assertEquals(1, handle.syncCount)
        } finally {
            handle?.close()
            scene.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun pushRuntimeOnlyPatchesWhenDirtyAndUpdatesBoundsOnFastPath(): Promise<JsAny?> = withSkikoReadyAsync {
        val root = mountRoot("semantic-root-push-bounds")
        var title by mutableStateOf("Initial Title")
        var topPadding by mutableStateOf(12)

        val registry = SemanticRegistry()
        val scene = ImageComposeScene(width = 400, height = 300, density = Density(1f)) {
            SemanticRegistryProvider(registry) {
                Column(
                    Modifier.htmlSemantic(
                        tag = HtmlTag.Main,
                        style = SemanticStyleHint(overlayMode = SemanticOverlayMode.PointerPassThrough),
                    ),
                ) {
                    Box(Modifier.padding(top = topPadding.dp, start = 20.dp)) {
                        Box(
                            Modifier
                                .size(width = 160.dp, height = 40.dp)
                                .htmlSemantic(
                                    tag = HtmlTag.H1,
                                    text = title,
                                    style = SemanticStyleHint(overlayMode = SemanticOverlayMode.TransparentText),
                                ),
                        )
                    }
                }
            }
        }

        scene.render(0L).close()
        val handle = attachSemanticRegistry(
            registry = registry,
            document = document,
            options = SemanticRuntimeOptions(
                rootElementId = root.id,
                syncOverlayCoordinates = true,
            ),
        )

        val mainElement = root.querySelector("main[data-cmp-id]") as? HTMLElement
        val headingElement = root.querySelector("h1[data-cmp-id]") as? HTMLElement
        assertNotNull(mainElement)
        assertNotNull(headingElement)
        assertEquals(1, handle.syncCount)
        assertEquals("Initial Title", headingElement.textContent)

        // Verify overlay mode styles and zero-cloaking guarantees.
        assertEquals("none", mainElement.style.getPropertyValue("pointer-events"))
        assertEquals("transparent", headingElement.style.getPropertyValue("color"))
        assertEquals("text", headingElement.style.getPropertyValue("user-select"))
        assertEquals("auto", headingElement.style.getPropertyValue("pointer-events"))
        assertNotEquals("none", headingElement.style.getPropertyValue("display"))
        assertNotEquals("hidden", headingElement.style.getPropertyValue("visibility"))
        assertEquals(null, headingElement.getAttribute("aria-hidden"))

        val initialTransform = headingElement.style.getPropertyValue("transform")
        assertTrue(
            initialTransform.contains("translate3d(20px, 12px, 0"),
            "Expected initial translate3d(20px, 12px, 0), got: '$initialTransform'",
        )
        assertEquals("160px", headingElement.style.getPropertyValue("width"))
        assertEquals("40px", headingElement.style.getPropertyValue("height"))

        Promise { resolve, reject ->
            fun waitFrames(count: Int, onDone: () -> Unit) {
                if (count <= 0) {
                    onDone()
                } else {
                    window.requestAnimationFrame {
                        waitFrames(count - 1, onDone)
                    }
                }
            }

            // Wait two idle frames to confirm zero polling when clean.
            waitFrames(2) {
                try {
                    assertEquals(1, handle.syncCount, "Idle frames must not trigger structural syncs")

                    // Pure layout coordinate change: fast-path CSS transform without DOM diff.
                    topPadding = 72
                    scene.render(16_000_000L).close()

                    assertFalse(registry.isDirty, "Pure bounds update must not mark registry dirty")
                    assertEquals(1, handle.syncCount, "Fast-path bounds update must not trigger DOM diff")
                    assertSame(headingElement, root.querySelector("h1[data-cmp-id]"))
                    val movedTransform = headingElement.style.getPropertyValue("transform")
                    assertNotEquals(initialTransform, movedTransform)
                    assertTrue(
                        movedTransform.contains("translate3d(20px, 72px, 0"),
                        "Expected updated translate3d(20px, 72px, 0), got: '$movedTransform'",
                    )

                    // Structural/text mutation: coalesced push update on next animation frame.
                    title = "Updated Title"
                    scene.render(32_000_000L).close()

                    waitFrames(2) {
                        try {
                            assertEquals(2, handle.syncCount)
                            assertSame(headingElement, root.querySelector("h1[data-cmp-id]"))
                            assertEquals("Updated Title", headingElement.textContent)
                            resolve(null)
                        } catch (t: Throwable) {
                            reject(t.toJsReference())
                        } finally {
                            handle.close()
                            scene.close()
                            root.parentNode?.removeChild(root)
                        }
                    }
                } catch (t: Throwable) {
                    handle.close()
                    scene.close()
                    root.parentNode?.removeChild(root)
                    reject(t.toJsReference())
                }
            }
        }
    }

    @Test
    fun overlayControllerFastPathUpdateBoundsMutatesTransformWithoutRecreatingNode() {
        val root = mountRoot("semantic-root-overlay-direct")
        val controller = SemanticOverlayController(root)
        try {
            val tree = HtmlSemanticNode(spec = null).apply {
                val p = HtmlSemanticNode(
                    spec = HtmlSemanticSpec(
                        tag = HtmlTag.P,
                        text = "Selectable text",
                        style = SemanticStyleHint(overlayMode = SemanticOverlayMode.TransparentText),
                    ),
                    bounds = SemanticBounds(left = 10f, top = 20f, width = 100f, height = 24f),
                )
                children.add(p)
                SemanticId.assign(this)
            }
            val index = LinkedHashMap<String, Element>()
            SemanticDomPatcher(document, root).render(tree, index)

            val paragraph = index["c-0"] as? HTMLElement
            assertNotNull(paragraph)

            val snapshot = RegisteredSemanticSnapshot(
                tree = tree,
                boundsById = mapOf("c-0" to SemanticBounds(10f, 20f, 100f, 24f)),
                clickHandlersById = emptyMap(),
                inputBindingsById = emptyMap(),
                version = 1L,
            )
            controller.syncAll(snapshot, index)
            assertTrue(paragraph.style.getPropertyValue("transform").contains("translate3d(10px, 20px, 0"))
            assertEquals("transparent", paragraph.style.getPropertyValue("color"))

            val updated = controller.updateBounds("c-0", SemanticBounds(45.5f, 90f, 180f, 32f))
            assertTrue(updated)
            assertSame(paragraph, root.querySelector("""[data-cmp-id="c-0"]"""))
            assertTrue(
                paragraph.style.getPropertyValue("transform").contains("translate3d(45.5px, 90px, 0"),
                "Unexpected transform: ${paragraph.style.getPropertyValue("transform")}",
            )
            assertEquals("180px", paragraph.style.getPropertyValue("width"))
            assertEquals("32px", paragraph.style.getPropertyValue("height"))

            // Unknown id returns false cleanly without throwing.
            assertFalse(controller.updateBounds("missing", SemanticBounds(1f, 2f, 3f, 4f)))
        } finally {
            controller.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun highDpiDensityConvertsComposePhysicalPixelsToCssPixels(): Promise<JsAny?> = withSkikoReady {
        val root = mountRoot("semantic-root-push-retina")
        val registry = SemanticRegistry()
        val scene = ImageComposeScene(width = 800, height = 600, density = Density(2f)) {
            SemanticRegistryProvider(registry) {
                Box(
                    Modifier
                        .padding(start = 20.dp, top = 12.dp)
                        .htmlSemantic(
                            tag = HtmlTag.H1,
                            text = "Retina Heading",
                            style = SemanticStyleHint(overlayMode = SemanticOverlayMode.TransparentText),
                        )
                        .size(width = 160.dp, height = 40.dp),
                )
            }
        }

        var handle: SemanticRegistryHandle? = null
        try {
            scene.render(0L).close()
            handle = attachSemanticRegistry(
                registry = registry,
                document = document,
                options = SemanticRuntimeOptions(
                    rootElementId = root.id,
                    syncOverlayCoordinates = true,
                ),
            )
            val heading = root.querySelector("h1[data-cmp-id]") as? HTMLElement
            assertNotNull(heading)
            assertTrue(
                heading.style.getPropertyValue("transform").contains("translate3d(20px, 12px, 0"),
                "Expected CSS px translate3d(20px, 12px, 0) at 2x density, got: ${heading.style.getPropertyValue("transform")}",
            )
            assertEquals("160px", heading.style.getPropertyValue("width"))
            assertEquals("40px", heading.style.getPropertyValue("height"))
        } finally {
            handle?.close()
            scene.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun inputOverlayHandlesNormalInputKoreanImeCompositionAndProgrammaticSync() {
        val root = mountRoot("semantic-root-input-overlay")
        val overlay = SemanticInputOverlay()
        try {
            val input = document.createElement("input") as HTMLInputElement
            input.setAttribute("data-cmp-id", "c-0-0")
            val textArea = document.createElement("textarea") as HTMLTextAreaElement
            textArea.setAttribute("data-cmp-id", "c-0-1")
            root.appendChild(input)
            root.appendChild(textArea)

            val inputChanges = mutableListOf<String>()
            val textAreaChanges = mutableListOf<String>()

            val elementsById = mapOf<String, Element>(
                "c-0-0" to input,
                "c-0-1" to textArea,
            )
            val initialBindings = mapOf(
                "c-0-0" to SemanticInputBinding(
                    value = "initial",
                    onValueChange = { inputChanges.add(it) },
                    placeholder = "Search...",
                    inputType = "search",
                    isReadOnly = false,
                    autocomplete = "off",
                ),
                "c-0-1" to SemanticInputBinding(
                    value = "notes",
                    onValueChange = { textAreaChanges.add(it) },
                    placeholder = "Write notes",
                    isMultiline = true,
                    isReadOnly = false,
                    autocomplete = "on",
                ),
            )

            overlay.sync(initialBindings, elementsById)
            assertEquals(2, overlay.boundCount)
            assertEquals("initial", input.value)
            assertEquals("Search...", input.placeholder)
            assertEquals("search", input.type)
            assertFalse(input.readOnly)
            assertEquals("off", input.getAttribute("autocomplete"))
            assertEquals("notes", textArea.value)
            assertEquals("Write notes", textArea.placeholder)
            assertEquals("on", textArea.getAttribute("autocomplete"))

            // Standard non-IME input dispatches immediately.
            input.value = "hello"
            input.dispatchEvent(bubblingEvent("input"))
            assertEquals(listOf("hello"), inputChanges)

            // Korean/CJK IME composition: input events suppressed while composing, and Compose
            // state updates must NOT overwrite the in-progress composition buffer.
            input.dispatchEvent(bubblingEvent("compositionstart"))
            assertTrue(overlay.isComposing("c-0-0"))

            // Intermediate Hangul jamo and syllable updates during IME composition.
            input.value = "\u314E"
            input.dispatchEvent(bubblingEvent("input"))
            input.value = "\uD558"
            input.dispatchEvent(bubblingEvent("input"))
            assertEquals(listOf("hello"), inputChanges, "Intermediate IME inputs must be suppressed")

            // Simulate a Compose recomposition syncing stale pre-IME value while composing.
            overlay.sync(
                bindingsById = mapOf(
                    "c-0-0" to initialBindings.getValue("c-0-0").copy(value = "hello"),
                    "c-0-1" to initialBindings.getValue("c-0-1"),
                ),
                elementsById = elementsById,
            )
            assertEquals(
                "\uD558",
                input.value,
                "Compose state sync must never clobber an active IME composition",
            )

            // Committing the Hangul word fires compositionend and dispatches the final string.
            input.value = "\uD55C\uAE00"
            input.dispatchEvent(bubblingEvent("compositionend"))
            assertFalse(overlay.isComposing("c-0-0"))
            assertEquals(listOf("hello", "\uD55C\uAE00"), inputChanges)

            // Programmatic value and property sync after composition ends.
            overlay.sync(
                bindingsById = mapOf(
                    "c-0-0" to initialBindings.getValue("c-0-0").copy(
                        value = "cleared",
                        placeholder = "Updated placeholder",
                        isReadOnly = true,
                        autocomplete = "username",
                    ),
                    "c-0-1" to initialBindings.getValue("c-0-1"),
                ),
                elementsById = elementsById,
            )
            assertEquals("cleared", input.value)
            assertEquals("Updated placeholder", input.placeholder)
            assertTrue(input.readOnly)
            assertEquals("username", input.getAttribute("autocomplete"))

            // Multiline textarea input + IME protection.
            textArea.value = "line 1\nline 2"
            textArea.dispatchEvent(bubblingEvent("input"))
            assertEquals(listOf("line 1\nline 2"), textAreaChanges)

            // Removing an element detaches its listener.
            overlay.sync(
                bindingsById = mapOf("c-0-0" to initialBindings.getValue("c-0-0")),
                elementsById = elementsById,
            )
            assertEquals(1, overlay.boundCount)
            textArea.value = "ignored after detach"
            textArea.dispatchEvent(bubblingEvent("input"))
            assertEquals(listOf("line 1\nline 2"), textAreaChanges)

            // Closing detaches all remaining listeners.
            overlay.close()
            assertEquals(0, overlay.boundCount)
            input.value = "ignored after close"
            input.dispatchEvent(bubblingEvent("input"))
            assertEquals(listOf("hello", "\uD55C\uAE00"), inputChanges)
        } finally {
            overlay.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun htmlSemanticInputSyncsBidirectionallyThroughSemanticRegistry(): Promise<JsAny?> = withSkikoReady {
        val root = mountRoot("semantic-root-push-input-e2e")
        var text by mutableStateOf("start")
        val registry = SemanticRegistry()
        val scene = ImageComposeScene(width = 400, height = 200, density = Density(1f)) {
            SemanticRegistryProvider(registry) {
                Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                    Box(
                        Modifier
                            .size(width = 200.dp, height = 36.dp)
                            .htmlSemanticInput(
                                value = text,
                                onValueChange = { text = it },
                                placeholder = "Enter name",
                                autocomplete = "name",
                            ),
                    )
                }
            }
        }

        var handle: SemanticRegistryHandle? = null
        try {
            scene.render(0L).close()
            handle = attachSemanticRegistry(
                registry = registry,
                document = document,
                options = SemanticRuntimeOptions(
                    rootElementId = root.id,
                    syncOverlayCoordinates = true,
                ),
            )

            val input = root.querySelector("input[data-cmp-id]") as? HTMLInputElement
            assertNotNull(input)
            assertEquals("start", input.value)
            assertEquals("Enter name", input.placeholder)
            assertEquals("name", input.getAttribute("autocomplete"))
            assertEquals("auto", input.style.getPropertyValue("pointer-events"))

            // DOM -> Compose
            input.value = "Alice"
            input.dispatchEvent(bubblingEvent("input"))
            assertEquals("Alice", text)

            // Compose -> DOM
            text = "Bob"
            scene.render(16_000_000L).close()
            handle.syncNow()
            assertEquals("Bob", input.value)
        } finally {
            handle?.close()
            scene.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun delegatedClickBridgeDispatchesRegistryOnClickAndPreservesPlainLinks(): Promise<JsAny?> = withSkikoReady {
        val root = mountRoot("semantic-root-push-click")
        var clicks = 0
        val registry = SemanticRegistry()
        val scene = ImageComposeScene(width = 400, height = 200, density = Density(1f)) {
            SemanticRegistryProvider(registry) {
                Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                    Box(
                        Modifier.htmlSemantic(
                            tag = HtmlTag.Button,
                            text = "Save",
                            onClick = { clicks++ },
                        ),
                    )
                    Box(
                        Modifier.htmlSemantic(
                            tag = HtmlTag.A,
                            text = "Docs",
                            href = "/docs",
                        ),
                    )
                }
            }
        }

        var handle: SemanticRegistryHandle? = null
        try {
            scene.render(0L).close()
            handle = attachSemanticRegistry(
                registry = registry,
                document = document,
                options = SemanticRuntimeOptions(rootElementId = root.id),
            )

            val button = root.querySelector("button[data-cmp-id]") as? HTMLElement
            val link = root.querySelector("a[data-cmp-id]") as? HTMLElement
            assertNotNull(button)
            assertNotNull(link)

            val buttonEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
            button.dispatchEvent(buttonEvent)
            assertEquals(1, clicks)
            assertTrue(buttonEvent.defaultPrevented, "Handled click must prevent default")

            // Plain link without an onClick handler must leave native navigation intact.
            var defaultPreventedByBridge = true
            val guardKarmaNavigation: (Event) -> Unit = { event ->
                defaultPreventedByBridge = event.defaultPrevented
                event.preventDefault()
            }
            document.addEventListener("click", guardKarmaNavigation)
            try {
                val linkEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
                link.dispatchEvent(linkEvent)
            } finally {
                document.removeEventListener("click", guardKarmaNavigation)
            }
            assertFalse(defaultPreventedByBridge, "Plain link without onClick must not be prevented")
            assertEquals(1, clicks)

            handle.close()
            button.click()
            assertEquals(1, clicks, "Closed handle must detach delegated click listener")
        } finally {
            handle?.close()
            scene.close()
            root.parentNode?.removeChild(root)
        }
    }

    @Test
    fun attachSemanticRegistryEnforcesZeroCloakingAndSemanticWebHostMountsCleanly(): Promise<JsAny?> = withSkikoReady {
        val registry = SemanticRegistry()
        val hiddenRoot = mountRoot("semantic-root-push-hidden")
        try {
            assertFailsWith<IllegalStateException> {
                attachSemanticRegistry(
                    registry = registry,
                    document = document,
                    options = SemanticRuntimeOptions(rootElementId = "missing-push-root"),
                )
            }

            hiddenRoot.style.display = "none"
            assertFailsWith<IllegalStateException> {
                attachSemanticRegistry(
                    registry = registry,
                    document = document,
                    options = SemanticRuntimeOptions(rootElementId = hiddenRoot.id),
                )
            }

            hiddenRoot.style.display = "block"
            hiddenRoot.style.visibility = "hidden"
            assertFailsWith<IllegalStateException> {
                attachSemanticRegistry(
                    registry = registry,
                    document = document,
                    options = SemanticRuntimeOptions(rootElementId = hiddenRoot.id),
                )
            }

            hiddenRoot.style.visibility = "visible"
            hiddenRoot.setAttribute("aria-hidden", "true")
            assertFailsWith<IllegalStateException> {
                attachSemanticRegistry(
                    registry = registry,
                    document = document,
                    options = SemanticRuntimeOptions(rootElementId = hiddenRoot.id),
                )
            }
        } finally {
            hiddenRoot.parentNode?.removeChild(hiddenRoot)
        }

        // Verify SemanticWebHost attaches on composition and detaches on scene disposal.
        val hostRoot = mountRoot("semantic-root-web-host")
        var hostClicks = 0
        val scene = ImageComposeScene(width = 400, height = 200, density = Density(1f)) {
            SemanticWebHost(
                options = SemanticRuntimeOptions(
                    rootElementId = hostRoot.id,
                    syncOverlayCoordinates = true,
                ),
            ) {
                Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                    Box(
                        Modifier
                            .size(width = 120.dp, height = 40.dp)
                            .htmlSemantic(
                                tag = HtmlTag.Button,
                                text = "Host Action",
                                onClick = { hostClicks++ },
                            ),
                    )
                }
            }
        }

        var sceneClosed = false
        try {
            scene.render(0L).close()
            val button = hostRoot.querySelector("button[data-cmp-id]") as? HTMLElement
            assertNotNull(button)
            assertEquals("Host Action", button.textContent)
            button.click()
            assertEquals(1, hostClicks)

            scene.close()
            sceneClosed = true
            button.click()
            assertEquals(1, hostClicks, "Disposing SemanticWebHost must detach click bridge")
        } finally {
            if (!sceneClosed) {
                scene.close()
            }
            hostRoot.parentNode?.removeChild(hostRoot)
        }
    }
}

private fun bubblingEvent(type: String): Event =
    js("new Event(type, { bubbles: true })")
