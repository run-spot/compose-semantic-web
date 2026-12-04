@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.dom.web

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.browser.document
import kotlinx.browser.window
import org.w3c.dom.HTMLCanvasElement
import org.w3c.dom.HTMLElement
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import run.thespot.semantic.dom.CanvasIsland
import run.thespot.semantic.dom.DomButton
import run.thespot.semantic.dom.DomColumn
import run.thespot.semantic.dom.DomHeading
import run.thespot.semantic.dom.DomLink
import run.thespot.semantic.dom.DomList
import run.thespot.semantic.dom.DomListItem
import run.thespot.semantic.dom.DomMain
import run.thespot.semantic.dom.DomModifier
import run.thespot.semantic.dom.DomNav
import run.thespot.semantic.dom.DomText
import run.thespot.semantic.dom.DomTextField
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class DomWebHydrationBrowserTest {
    private fun mountContainer(id: String): HTMLElement {
        val el = document.createElement("div") as HTMLElement
        el.id = id
        document.body!!.appendChild(el)
        return el
    }

    @Test
    fun hydratesSsrHtmlInPlaceReusingExistingDomElements() {
        val container = mountContainer("dom-root-hydrate-reuse")
        // Fixture setup only: simulates SSR output parsed by the browser before Wasm loads.
        container.innerHTML = """
            <main data-cmp-id="c-0">
              <h1 data-cmp-id="c-0-0">DOM-First Compose</h1>
              <nav data-cmp-id="c-0-1" aria-label="Primary">
                <a data-cmp-id="c-0-1-0" href="/">Home</a>
                <a data-cmp-id="c-0-1-1" href="/about">About</a>
              </nav>
            </main>
        """.trimIndent()

        val mainBefore = container.querySelector("""main[data-cmp-id="c-0"]""")
        val h1Before = container.querySelector("""h1[data-cmp-id="c-0-0"]""")
        val navBefore = container.querySelector("""nav[data-cmp-id="c-0-1"]""")
        val homeBefore = container.querySelector("""a[data-cmp-id="c-0-1-0"]""")
        val aboutBefore = container.querySelector("""a[data-cmp-id="c-0-1-1"]""")
        assertNotNull(mainBefore)
        assertNotNull(h1Before)
        assertNotNull(navBefore)
        assertNotNull(homeBefore)
        assertNotNull(aboutBefore)

        val handle = hydrateDomApp(container) {
            DomMain {
                DomHeading(level = 1, text = "DOM-First Compose")
                DomNav(ariaLabel = "Primary") {
                    DomLink(href = "/", text = "Home")
                    DomLink(href = "/about", text = "About")
                }
            }
        }
        try {
            assertEquals(5, handle.hydrationStats.reusedCount)
            assertEquals(0, handle.hydrationStats.createdCount)
            assertEquals(0, handle.hydrationStats.replacedCount)
            assertEquals(0, handle.hydrationStats.removedCount)

            assertSame(mainBefore, container.querySelector("""main[data-cmp-id="c-0"]"""))
            assertSame(h1Before, container.querySelector("""h1[data-cmp-id="c-0-0"]"""))
            assertSame(navBefore, container.querySelector("""nav[data-cmp-id="c-0-1"]"""))
            assertSame(homeBefore, container.querySelector("""a[data-cmp-id="c-0-1-0"]"""))
            assertSame(aboutBefore, container.querySelector("""a[data-cmp-id="c-0-1-1"]"""))
        } finally {
            handle.close()
            container.parentNode?.removeChild(container)
        }
    }

    @Test
    fun hydrateReplacesMismatchedTagAndRemovesStaleElements() {
        val container = mountContainer("dom-root-hydrate-diff")
        container.innerHTML = """
            <main data-cmp-id="c-0">
              <h1 data-cmp-id="c-0-0">Old Heading</h1>
              <footer data-cmp-id="c-0-1">Stale Footer</footer>
            </main>
        """.trimIndent()
        val mainBefore = container.querySelector("""main[data-cmp-id="c-0"]""")
        assertNotNull(mainBefore)

        val handle = hydrateDomApp(container) {
            DomMain {
                DomHeading(level = 2, text = "New Heading")
            }
        }
        try {
            assertEquals(1, handle.hydrationStats.reusedCount)
            assertEquals(1, handle.hydrationStats.replacedCount)
            assertEquals(1, handle.hydrationStats.removedCount)
            assertSame(mainBefore, container.querySelector("""main[data-cmp-id="c-0"]"""))
            val h2 = container.querySelector("""h2[data-cmp-id="c-0-0"]""")
            assertNotNull(h2)
            assertEquals("New Heading", h2.textContent)
            assertNull(container.querySelector("""[data-cmp-id="c-0-1"]"""))
        } finally {
            handle.close()
            container.parentNode?.removeChild(container)
        }
    }

    @Test
    fun reactiveCounterUpdatesPatchDomInPlaceOnClickAndFlushNow() {
        val container = mountContainer("dom-root-counter-sync")
        var count by mutableStateOf(0)

        val handle = renderDomApp(container) {
            DomMain {
                DomColumn(gapPx = 8) {
                    DomText(text = "Count: $count")
                    DomButton(text = "Increment", onClick = { count++ })
                }
            }
        }
        try {
            val paragraph = container.querySelector("p[data-cmp-id]") as? HTMLElement
            val button = container.querySelector("button[data-cmp-id]") as? HTMLElement
            assertNotNull(paragraph)
            assertNotNull(button)
            assertEquals("Count: 0", paragraph.textContent)

            button.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
            handle.flushNow()
            assertEquals(1, count)
            val paragraphAfter = container.querySelector("p[data-cmp-id]")
            assertNotNull(paragraphAfter)
            assertSame(paragraph, paragraphAfter)
            assertEquals("Count: 1", paragraph.textContent)

            button.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
            handle.flushNow()
            assertEquals(2, count)
            assertEquals("Count: 2", paragraph.textContent)

            // After close, clicks must no longer update state.
            handle.close()
            button.dispatchEvent(MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true)))
            assertEquals(2, count)
        } finally {
            handle.close()
            container.parentNode?.removeChild(container)
        }
    }

    @Test
    fun reactiveStateMutationPatchesDomAutomaticallyViaAnimationFrame(): Promise<JsAny?> {
        val container = mountContainer("dom-root-counter-raf")
        var label by mutableStateOf("Initial")

        val handle = renderDomApp(container) {
            DomMain {
                DomHeading(level = 1, text = label)
            }
        }
        val headingBefore = container.querySelector("h1[data-cmp-id]")
        assertNotNull(headingBefore)
        assertEquals("Initial", headingBefore.textContent)

        label = "Updated via rAF"

        return Promise { resolve, reject ->
            fun waitFrames(remaining: Int) {
                if (remaining <= 0) {
                    try {
                        val headingAfter = container.querySelector("h1[data-cmp-id]")
                        assertNotNull(headingAfter)
                        assertSame(headingBefore, headingAfter)
                        assertEquals("Updated via rAF", headingAfter.textContent)
                        resolve(null)
                    } catch (t: Throwable) {
                        reject(t.toJsReference())
                    } finally {
                        handle.close()
                        container.parentNode?.removeChild(container)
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
    fun keyedListItemsPreserveDomIdentityOnReorder() {
        val container = mountContainer("dom-root-keyed-list")
        var items by mutableStateOf(listOf("alpha", "beta", "gamma"))

        val handle = renderDomApp(container) {
            DomList {
                for (item in items) {
                    DomListItem(text = item, modifier = DomModifier.key(item))
                }
            }
        }
        try {
            val alphaEl = container.querySelector("""li[data-cmp-id="c-0-k_alpha"]""")
            val gammaEl = container.querySelector("""li[data-cmp-id="c-0-k_gamma"]""")
            assertNotNull(alphaEl)
            assertNotNull(gammaEl)

            items = listOf("gamma", "alpha", "beta")
            handle.flushNow()

            val firstLi = container.querySelector("ul")?.firstChild
            assertNotNull(firstLi)
            assertSame(gammaEl, firstLi)
            assertSame(alphaEl, container.querySelector("""li[data-cmp-id="c-0-k_alpha"]"""))
            assertSame(gammaEl, container.querySelector("""li[data-cmp-id="c-0-k_gamma"]"""))
        } finally {
            handle.close()
            container.parentNode?.removeChild(container)
        }
    }

    @Test
    fun domTextFieldSupportsNormalTypingAndImeSafeComposition() {
        val container = mountContainer("dom-root-ime-textfield")
        var query by mutableStateOf("")
        var tick by mutableStateOf(0)
        val received = mutableListOf<String>()

        val handle = renderDomApp(container) {
            DomMain {
                DomText(text = "Tick: $tick")
                DomTextField(
                    value = query,
                    onValueChange = { next ->
                        received.add(next)
                        query = next
                    },
                    placeholder = "Search",
                )
            }
        }
        try {
            val input = container.querySelector("input[data-cmp-id]") as? HTMLInputElement
            assertNotNull(input)
            assertEquals("Search", input.getAttribute("placeholder"))

            // 1. Standard non-IME typing dispatches immediately.
            input.value = "hello"
            input.dispatchEvent(bubblingEvent("input"))
            handle.flushNow()
            assertEquals("hello", query)
            assertEquals(listOf("hello"), received)

            // 2. IME composition: intermediate input events do not fire premature updates or clobber value.
            input.dispatchEvent(bubblingEvent("compositionstart"))
            input.value = "hello ㅎ"
            input.dispatchEvent(bubblingEvent("input"))

            // Trigger an unrelated recomposition mid-composition; DOM input value must remain intact!
            tick = 1
            handle.flushNow()
            assertEquals("hello", query, "State must not update prematurely during IME composition")
            assertEquals("hello ㅎ", input.value, "Live IME buffer must not be overwritten by recomposition")

            // 3. Finalize IME composition: compositionend commits finalized text.
            input.value = "hello 한글"
            input.dispatchEvent(bubblingEvent("compositionend"))
            handle.flushNow()
            assertEquals("hello 한글", query)
            assertEquals(listOf("hello", "hello 한글"), received)
            assertEquals("hello 한글", input.value)
        } finally {
            handle.close()
            container.parentNode?.removeChild(container)
        }
    }

    @Test
    fun canvasIslandMountsRealCanvasElementAndInvokesOnMountOnce() {
        val container = mountContainer("dom-root-canvas-island")
        var tick by mutableStateOf(0)
        val mountedCanvases = mutableListOf<HTMLCanvasElement>()
        val mountedIds = mutableListOf<String>()

        val handle = renderDomApp(container) {
            DomMain {
                DomText(text = "Frame $tick")
                CanvasIsland(
                    islandId = "skia-chart",
                    widthPx = 320,
                    heightPx = 180,
                    fallbackText = "Chart fallback",
                    onMount = { mounted ->
                        if (mounted is BrowserCanvasElement) {
                            mountedIds.add(mounted.islandId)
                            mountedCanvases.add(mounted.element)
                        }
                    },
                )
            }
        }
        try {
            val canvas = container.querySelector("""canvas[data-cmp-island="skia-chart"]""") as? HTMLCanvasElement
            assertNotNull(canvas)
            assertEquals(320, canvas.width)
            assertEquals(180, canvas.height)
            assertEquals("Chart fallback", canvas.textContent)
            assertEquals(listOf("skia-chart"), mountedIds)
            assertEquals(1, mountedCanvases.size)
            assertSame(canvas, mountedCanvases[0])

            // Subsequent unrelated recomposition must keep the same canvas and not re-fire onMount.
            tick = 1
            handle.flushNow()
            assertSame(canvas, container.querySelector("""canvas[data-cmp-island="skia-chart"]"""))
            assertEquals(1, mountedCanvases.size)
            assertTrue(container.textContent?.contains("Frame 1") == true)
        } finally {
            handle.close()
            container.parentNode?.removeChild(container)
        }
    }

    @Test
    fun preservesExternalDevToolsStyleEditsAcrossUnrelatedRecompositions() {
        val container = mountContainer("dom-root-devtools-styles")
        var count by mutableStateOf(0)

        val handle = renderDomApp(container) {
            DomMain {
                DomHeading(
                    level = 1,
                    text = "Editable Heading",
                    modifier = DomModifier.fontSizePx(32).color("#0F172A"),
                )
                DomButton(
                    text = "Clicks: $count",
                    onClick = { count++ },
                )
            }
        }
        try {
            val heading = container.querySelector("h1") as? org.w3c.dom.HTMLElement
            val button = container.querySelector("button") as? org.w3c.dom.HTMLElement
            assertNotNull(heading)
            assertNotNull(button)

            // Simulate a developer editing font-size and color live in Chrome DevTools.
            heading.style.fontSize = "48px"
            heading.style.color = "rgb(220, 38, 38)"

            // Trigger an unrelated Compose recomposition by clicking the button.
            button.click()
            handle.flushNow()

            assertEquals("Clicks: 1", button.textContent)
            assertEquals("48px", heading.style.fontSize, "DevTools font-size edit must survive recomposition")
            assertEquals("rgb(220, 38, 38)", heading.style.color, "DevTools color edit must survive recomposition")
        } finally {
            handle.close()
            container.parentNode?.removeChild(container)
        }
    }
}

private fun bubblingEvent(type: String): Event =
    js("new Event(type, { bubbles: true })")
