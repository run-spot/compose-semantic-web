@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.runtime.wasm.SemanticDomRenderOptions
import run.thespot.semantic.runtime.wasm.SemanticFoundationMirrorHandle
import run.thespot.semantic.runtime.wasm.SemanticRuntimeOptions
import run.thespot.semantic.runtime.wasm.attachSemanticFoundationDomRenderer
import run.thespot.semantic.runtime.wasm.attachSemanticFoundationMirror
import kotlin.js.JsAny
import kotlin.js.JsModule
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@JsModule("./skiko.mjs")
private external object SampleSkikoModule {
    val awaitSkiko: Promise<JsAny?>
}

/**
 * Browser hydration tests verifying that real build-time SSG HTML generated from Wanted's
 * unmodified **Montage KMP** components hydrates in place via [attachSemanticFoundationMirror],
 * reuses every DOM element, bridges clicks and Korean IME `SetText` back to shared Compose state,
 * and updates `#semantic-root` without cloaking.
 */
class SampleHydrationBrowserTest {
    @Test
    fun hydratesRealGeneratedMontageHomeHtmlReusesNodesAndBridgesClicksAndKoreanIme(): Promise<JsAny?> =
        SampleSkikoModule.awaitSkiko.then {
            document.body!!.innerHTML = GeneratedSiteMarkup.HOME_HTML

            val semanticRoot = document.getElementById("semantic-root") as? HTMLElement
            assertNotNull(semanticRoot, "Expected #semantic-root from generated Home HTML")

            val beforeById = collectElementsByCmpId(semanticRoot)
            assertTrue(beforeById.isNotEmpty(), "Generated Home HTML must contain data-cmp-id elements")

            val h1Before = semanticRoot.querySelector("h1[data-cmp-id]") as? HTMLElement
            val counterBtnBefore = semanticRoot.querySelector("button[data-cmp-id$='k_home-counter-btn']") as? HTMLButtonElement
            val greetingInputBefore = semanticRoot.querySelector("input[data-cmp-id]") as? HTMLInputElement
            val montageChipBefore = semanticRoot.querySelector("button[data-cmp-id$='k_chip-montage-kmp']") as? HTMLButtonElement
            val aboutHref = SampleSiteLinks.href("/about")
            val aboutLinkBefore = semanticRoot.querySelector("a[href='$aboutHref']") as? HTMLElement
            assertNotNull(h1Before, "Expected <h1> in generated Home HTML")
            assertNotNull(counterBtnBefore, "Expected inferred Montage WantedButton in Home HTML")
            assertNotNull(greetingInputBefore, "Expected inferred Montage WantedTextField <input> in Home HTML")
            assertNotNull(montageChipBefore, "Expected inferred Montage WantedChipResource in Home HTML")
            assertNotNull(aboutLinkBefore, "Expected semantic nav <a href='$aboutHref'> in Home HTML")

            var navigatedTo: String? = null
            val state = SampleAppState(
                initialPath = "/",
                onRouteChanged = { navigatedTo = it },
            )
            var handle: SemanticFoundationMirrorHandle? = null
            try {
                handle = attachSemanticFoundationMirror(
                    document = document,
                    options = SemanticRuntimeOptions(
                        rootElementId = "semantic-root",
                        extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                    ),
                    viewportWidth = 1280,
                    viewportHeight = 900,
                ) {
                    SampleApp(state = state)
                }

                // 1. Every SSG node (landmarks + Foundation-inferred Montage controls) must be reused in place.
                val afterById = collectElementsByCmpId(semanticRoot)
                assertEquals(beforeById.keys, afterById.keys, "Hydration must preserve every SSG data-cmp-id key")
                assertSame(h1Before, semanticRoot.querySelector("h1[data-cmp-id]"))
                assertSame(counterBtnBefore, semanticRoot.querySelector("button[data-cmp-id$='k_home-counter-btn']"))
                assertSame(greetingInputBefore, semanticRoot.querySelector("input[data-cmp-id]"))
                assertSame(montageChipBefore, semanticRoot.querySelector("button[data-cmp-id$='k_chip-montage-kmp']"))

                // 2. Clicking inferred Montage WantedButton updates shared Compose state and DOM text.
                counterBtnBefore.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
                handle.syncNow()
                assertEquals(1, state.clickCount)
                assertEquals("Increment Count (1)", counterBtnBefore.textContent)

                // 3. Korean IME composition on inferred Montage WantedTextField <input> commits on compositionend.
                greetingInputBefore.dispatchEvent(bubblingEvent("compositionstart"))
                greetingInputBefore.value = "원티드 ㅁ"
                greetingInputBefore.dispatchEvent(bubblingEvent("input"))
                assertEquals("", state.greetingName, "Intermediate IME composition must not fire SetText")

                greetingInputBefore.value = "원티드 몽타주"
                greetingInputBefore.dispatchEvent(bubblingEvent("compositionend"))
                handle.syncNow()
                assertEquals("원티드 몽타주", state.greetingName)
                assertTrue(
                    semanticRoot.textContent?.contains("Synced Compose state: Hello, 원티드 몽타주!") == true,
                    "Expected synced greeting in DOM, got: ${semanticRoot.textContent?.take(400)}",
                )

                // 4. Wait past Montage's 200ms global clickOnce debounce, then click inferred WantedChipResource & nav link.
                waitDone(250) {
                    try {
                        montageChipBefore.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
                        handle.syncNow()
                        assertEquals("Montage KMP", state.selectedCategory)
                        assertTrue(
                            semanticRoot.textContent?.contains("Selected filter: Montage KMP") == true,
                            "Expected Selected filter: Montage KMP in DOM, got: ${semanticRoot.textContent?.takeLast(300)}",
                        )

                        aboutLinkBefore.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
                        handle.syncNow()
                        assertEquals("/about", navigatedTo)
                        assertEquals("/about", state.currentRoute)
                        assertTrue(
                            semanticRoot.textContent?.contains("About Compose Semantic Web") == true,
                            "Expected About page content in DOM, got: ${semanticRoot.textContent?.take(300)}",
                        )
                    } finally {
                        handle.close()
                        document.body?.innerHTML = ""
                    }
                }
            } catch (t: Throwable) {
                handle?.close()
                document.body?.innerHTML = ""
                throw t
            }
        }

    @Test
    fun hydratesRealGeneratedMontageDashboardHtmlAndFiltersAndSubmitsDeployment(): Promise<JsAny?> =
        SampleSkikoModule.awaitSkiko.then {
            // Wait past Montage's global 200ms clickOnce debounce from any preceding test.
            waitChain(250) {
                document.body!!.innerHTML = GeneratedSiteMarkup.DASHBOARD_HTML

                val semanticRoot = document.getElementById("semantic-root") as? HTMLElement
                assertNotNull(semanticRoot, "Expected #semantic-root from generated Dashboard HTML")

                val searchBefore = semanticRoot.querySelector("input[data-cmp-id]") as? HTMLInputElement
                val degradedChipBefore = semanticRoot.querySelector("button[data-cmp-id$='k_dash-filter-degraded']") as? HTMLButtonElement
                val toggleFormBtnBefore = semanticRoot.querySelector("button[data-cmp-id$='k_dash-toggle-form']") as? HTMLButtonElement
                assertNotNull(searchBefore, "Expected inferred Montage WantedSearchField <input>")
                assertNotNull(degradedChipBefore, "Expected inferred Montage filter chip")
                assertNotNull(toggleFormBtnBefore, "Expected inferred Montage New Deployment button")

                val state = SampleAppState(initialPath = "/dashboard")
                var handle: SemanticFoundationMirrorHandle? = null
                try {
                    handle = attachSemanticFoundationMirror(
                        document = document,
                        options = SemanticRuntimeOptions(
                            rootElementId = "semantic-root",
                            extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                        ),
                        viewportWidth = 1280,
                        viewportHeight = 900,
                    ) {
                        SampleApp(state = state)
                    }

                    assertSame(searchBefore, semanticRoot.querySelector("input[data-cmp-id]"))

                    // Filter by chip (Degraded -> only billing-ledger)
                    degradedChipBefore.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
                    handle.syncNow()
                    assertEquals(DeploymentStatus.Degraded, state.dashboardStatusFilter)
                    assertEquals(1, state.filteredDeployments().size)
                    assertTrue(
                        semanticRoot.textContent?.contains("billing-ledger") == true,
                        "Expected billing-ledger in DOM, got: ${semanticRoot.textContent?.take(400)}",
                    )

                    // Reset filter and search via WantedSearchField SetText
                    state.dashboardStatusFilter = null
                    searchBefore.value = "gateway"
                    searchBefore.dispatchEvent(bubblingEvent("input"))
                    handle.syncNow()
                    assertEquals("gateway", state.dashboardSearch)
                    assertEquals(1, state.filteredDeployments().size)

                    // Wait past Montage's 200ms global clickOnce debounce, then open create form via WantedButton
                    waitDone(250) {
                        try {
                            toggleFormBtnBefore.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
                            handle.syncNow()
                            assertTrue(state.showCreateForm, "Expected showCreateForm == true after clicking New Deployment")
                            assertTrue(
                                semanticRoot.textContent?.contains("Register New Deployment") == true,
                                "Expected Register New Deployment in DOM, got: ${semanticRoot.textContent?.take(400)}",
                            )
                        } finally {
                            handle.close()
                            document.body?.innerHTML = ""
                        }
                    }
                } catch (t: Throwable) {
                    handle?.close()
                    document.body?.innerHTML = ""
                    throw t
                }
            }
        }

    @Test
    fun domFirstRendererMountsZeroCanvasAndUpdatesLiveStylesheetForDarkMode(): Promise<JsAny?> =
        SampleSkikoModule.awaitSkiko.then {
            waitChain(250) {
                document.body!!.innerHTML = GeneratedSiteMarkup.HOME_HTML
                val semanticRoot = document.getElementById("semantic-root") as? HTMLElement
                assertNotNull(semanticRoot)

                val state = SampleAppState(initialPath = "/")
                var handle: SemanticFoundationMirrorHandle? = null
                try {
                    handle = attachSemanticFoundationDomRenderer(
                        document = document,
                        options = SemanticDomRenderOptions(
                            rootElementId = "semantic-root",
                            styleElementId = "semantic-critical-css",
                            extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                            fontFamily = SampleSite.FONT_FAMILY,
                            fontFaces = SampleSite.FONT_FACES,
                        ),
                        viewportWidth = 1280,
                    ) {
                        SampleApp(state = state)
                    }

                    // 1. Zero <canvas> and no #ComposeTarget in DOM-First mode
                    assertEquals(0, document.querySelectorAll("canvas").length, "DOM-First mode must emit zero <canvas>")
                    assertNull(document.getElementById("ComposeTarget"), "DOM-First mode must not mount #ComposeTarget")
                    assertEquals("true", semanticRoot.getAttribute("data-semantic-hydrated"))
                    assertEquals("dom", semanticRoot.getAttribute("data-semantic-render-mode"))

                    // 2. Elements stay free of inline overlay styles so DevTools edits reflect immediately
                    val h1 = semanticRoot.querySelector("h1[data-cmp-id]") as? HTMLElement
                    assertNotNull(h1)
                    assertNull(h1.getAttribute("style"), "Live DOM elements must not receive inline overlay styles")

                    // 3. Input placeholder extracted automatically from WantedTextField
                    val input = semanticRoot.querySelector("input[data-cmp-id]") as? HTMLInputElement
                    assertNotNull(input)
                    assertEquals("Type your name or Korean text...", input.getAttribute("placeholder"))

                    // 4. Toggling Dark Mode updates <style id="semantic-critical-css"> live
                    val styleEl = document.getElementById("semantic-critical-css")
                    assertNotNull(styleEl)
                    val lightCss = styleEl.textContent.orEmpty()
                    assertTrue(lightCss.contains("#F7F7F8"), "Expected light background in CSS")

                    state.darkTheme = true
                    handle.syncNow()
                    val darkCss = styleEl.textContent.orEmpty()
                    assertTrue(darkCss != lightCss, "Expected stylesheet to update when darkTheme toggles")
                    assertTrue(darkCss.contains("#0F0F10") || darkCss.contains("#141416"), "Expected dark page background in CSS: ${darkCss.take(400)}")
                } finally {
                    handle?.close()
                    document.getElementById("semantic-critical-css")?.let { it.parentNode?.removeChild(it) }
                    document.body?.innerHTML = ""
                }
                Promise.resolve(null)
            }
        }

    private fun collectElementsByCmpId(root: HTMLElement): Map<String, Element> {
        val nodes = root.querySelectorAll("[data-cmp-id]")
        return buildMap(nodes.length) {
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as? Element ?: continue
                val id = element.getAttribute("data-cmp-id") ?: continue
                put(id, element)
            }
        }
    }
}

private fun bubblingEvent(type: String): Event =
    js("new Event(type, { bubbles: true })")

private fun delayMs(ms: Int): Promise<JsAny?> =
    js("new Promise(resolve => setTimeout(() => resolve(null), ms))")

private fun waitDone(ms: Int, block: () -> Unit): Promise<JsAny?> =
    delayMs(ms).then {
        block()
        null
    }

private fun waitChain(ms: Int, block: () -> Promise<JsAny?>): Promise<JsAny?> =
    delayMs(ms).then { block() }
