@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.Element
import org.w3c.dom.HTMLButtonElement
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import run.thespot.semantic.dom.web.DomAppHandle
import run.thespot.semantic.dom.web.hydrateDomApp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Browser hydration tests against the real DOM-first HTML generated at build time by
 * `:semantic-gradle-plugin` + `DomSiteCli` (`GeneratedSiteMarkup.HOME_HTML` and `ABOUT_HTML`).
 */
class SampleHydrationBrowserTest {
    @Test
    fun hydratesRealGeneratedHomeHtmlInPlaceSupportsLiveDevToolsStylingAndInteractivity() {
        document.body!!.innerHTML = GeneratedSiteMarkup.HOME_HTML

        val domRoot = document.getElementById("dom-root") as? HTMLElement
        assertNotNull(domRoot, "Expected #dom-root from generated Home HTML")

        val beforeById = collectElementsByCmpId(domRoot)
        assertTrue(beforeById.isNotEmpty(), "Generated Home HTML must contain data-cmp-id elements")

        val headingBefore = domRoot.querySelector("h1[data-cmp-id]") as? HTMLElement
        val aboutHref = SampleSiteLinks.href("/about")
        val aboutLinkBefore = domRoot.querySelector("a[href='$aboutHref']") as? HTMLElement
        val counterButtonBefore = domRoot.querySelector("button[data-cmp-id]") as? HTMLButtonElement
        val inputBefore = domRoot.querySelector("input[data-cmp-id]") as? HTMLInputElement
        val canvasBefore = domRoot.querySelector("canvas[data-cmp-island='click-sparkline']") as? HTMLCanvasElement
        assertNotNull(headingBefore, "Expected <h1> in generated Home HTML")
        assertNotNull(aboutLinkBefore, "Expected <a href='$aboutHref'> in generated Home HTML")
        assertNotNull(counterButtonBefore, "Expected counter <button> in generated Home HTML")
        assertNotNull(inputBefore, "Expected <input> in generated Home HTML")
        assertNotNull(canvasBefore, "Expected CanvasIsland <canvas> in generated Home HTML")

        var navigatedTo: String? = null
        var canvasRenderClicks: Int? = null
        var handle: DomAppHandle? = null
        try {
            handle = hydrateDomApp(container = domRoot, document = document) {
                HomePage(
                    onNavigate = { navigatedTo = it },
                    onCanvasRender = { _, clicks -> canvasRenderClicks = clicks },
                )
            }

            // 1. Every SSR element must be reused in place with zero rebuilds.
            assertEquals(0, handle.hydrationStats.createdCount, "Hydration must not create replacement nodes")
            assertEquals(0, handle.hydrationStats.replacedCount, "Hydration must not replace SSR tags")
            assertEquals(0, handle.hydrationStats.removedCount, "Hydration must not drop SSR elements")
            assertEquals(beforeById.size, handle.hydrationStats.reusedCount, "Every SSR element must be reused")

            val afterById = collectElementsByCmpId(domRoot)
            assertEquals(beforeById.keys, afterById.keys, "Hydration must preserve all data-cmp-id keys")
            for ((id, elementBefore) in beforeById) {
                assertSame(elementBefore, afterById[id], "Hydration must reuse element for data-cmp-id='$id'")
            }
            assertSame(headingBefore, domRoot.querySelector("h1[data-cmp-id]"))
            assertSame(aboutLinkBefore, domRoot.querySelector("a[href='$aboutHref']"))
            assertSame(canvasBefore, domRoot.querySelector("canvas[data-cmp-island='click-sparkline']"))
            assertEquals(0, canvasRenderClicks, "CanvasIsland must mount and render initial clicks")

            // 2. Live DevTools CSS edit must apply immediately to computed styles and survive recomposition.
            headingBefore.style.fontSize = "48px"
            headingBefore.style.color = "rgb(220, 38, 38)"
            assertEquals("48px", window.getComputedStyle(headingBefore).fontSize)
            assertEquals("rgb(220, 38, 38)", window.getComputedStyle(headingBefore).color)

            // 3. Clicking the counter button updates Compose state, DOM text, and CanvasIsland without clobbering DevTools edits.
            counterButtonBefore.click()
            handle.flushNow()
            assertEquals("Increment count (1)", counterButtonBefore.textContent)
            assertEquals(1, canvasRenderClicks)
            assertEquals("48px", headingBefore.style.fontSize)
            assertEquals("rgb(220, 38, 38)", headingBefore.style.color)

            // 4. Native IME-safe input updates Compose state and renders synced echo text.
            inputBefore.value = "한글 테스트"
            inputBefore.dispatchEvent(bubblingEvent("input"))
            handle.flushNow()
            assertTrue(domRoot.textContent?.contains("Synced Compose state: 한글 테스트") == true)

            // 5. Clicking a hydrated navigation link invokes Compose routing and prevents browser reload.
            val clickEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
            aboutLinkBefore.dispatchEvent(clickEvent)
            assertEquals("/about", navigatedTo, "Click on hydrated nav link must invoke onNavigate")
            assertTrue(clickEvent.defaultPrevented, "Handled nav click must prevent full-page reload")

            // 6. Closing the handle detaches delegated listeners cleanly.
            handle.close()
            navigatedTo = null
            var defaultPreventedAfterClose = true
            val guardNav: (Event) -> Unit = { event ->
                defaultPreventedAfterClose = event.defaultPrevented
                event.preventDefault()
            }
            document.addEventListener("click", guardNav)
            try {
                val postCloseEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
                aboutLinkBefore.dispatchEvent(postCloseEvent)
            } finally {
                document.removeEventListener("click", guardNav)
            }
            assertFalse(defaultPreventedAfterClose, "Closed handle must not intercept clicks")
            assertNull(navigatedTo, "Closed handle must not dispatch clicks")
        } finally {
            handle?.close()
            document.body?.innerHTML = ""
        }
    }

    @Test
    fun hydratesRealGeneratedAboutHtmlAndReusesEveryNode() {
        document.body!!.innerHTML = GeneratedSiteMarkup.ABOUT_HTML

        val domRoot = document.getElementById("dom-root") as? HTMLElement
        assertNotNull(domRoot, "Expected #dom-root from generated About HTML")

        val beforeById = collectElementsByCmpId(domRoot)
        assertTrue(beforeById.isNotEmpty(), "Generated About HTML must contain data-cmp-id elements")

        var handle: DomAppHandle? = null
        try {
            handle = hydrateDomApp(container = domRoot, document = document) {
                AboutPage()
            }

            assertEquals(0, handle.hydrationStats.createdCount)
            assertEquals(0, handle.hydrationStats.replacedCount)
            assertEquals(0, handle.hydrationStats.removedCount)
            assertEquals(beforeById.size, handle.hydrationStats.reusedCount)

            val afterById = collectElementsByCmpId(domRoot)
            assertEquals(beforeById.keys, afterById.keys)
            for ((id, elementBefore) in beforeById) {
                assertSame(elementBefore, afterById[id], "Hydration must reuse element for data-cmp-id='$id'")
            }
        } finally {
            handle?.close()
            document.body?.innerHTML = ""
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
