@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package run.thespot.semantic.sample

import androidx.compose.ui.ImageComposeScene
import kotlinx.browser.document
import org.w3c.dom.Element
import org.w3c.dom.HTMLElement
import org.w3c.dom.events.Event
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.MouseEventInit
import run.thespot.semantic.runtime.wasm.SemanticRuntimeHandle
import run.thespot.semantic.runtime.wasm.attachSemanticRuntime
import kotlin.js.JsAny
import kotlin.js.Promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Browser hydration tests against the real HTML generated at build time by `:semantic-gradle-plugin`
 * and `:semantic-ssg` (`GeneratedSiteMarkup.HOME_HTML` and `GeneratedSiteMarkup.ABOUT_HTML`).
 */
class SampleHydrationBrowserTest {
    @Test
    fun hydratesRealGeneratedHomeHtmlReusesEveryNodeAndDispatchesNavClick(): Promise<JsAny?> = withSkikoReady {
        // Fixture setup only: load the real build-time SSG document into the test page body.
        document.body!!.innerHTML = GeneratedSiteMarkup.HOME_HTML

        val semanticRoot = document.getElementById("semantic-root") as? HTMLElement
        assertNotNull(semanticRoot, "Expected #semantic-root from generated Home HTML")

        val beforeById = collectElementsByCmpId(semanticRoot)
        assertTrue(beforeById.isNotEmpty(), "Generated Home HTML must contain data-cmp-id elements")

        val headingBefore = semanticRoot.querySelector("h1[data-cmp-id]") as? HTMLElement
        val aboutHref = SampleSiteLinks.href("/about")
        val aboutLinkBefore = semanticRoot.querySelector("a[href='$aboutHref']") as? HTMLElement
        assertNotNull(headingBefore, "Expected <h1> in generated Home HTML")
        assertNotNull(aboutLinkBefore, "Expected <a href='$aboutHref'> in generated Home HTML")

        var navigatedTo: String? = null
        val scene = ImageComposeScene(width = 800, height = 600) {
            HomePage(onNavigate = { navigatedTo = it })
        }

        var handle: SemanticRuntimeHandle? = null
        try {
            scene.render(0L).close()
            val owner = scene.semanticsOwners.first()

            handle = attachSemanticRuntime(owner = owner, document = document)

            val afterById = collectElementsByCmpId(semanticRoot)
            assertEquals(beforeById.keys, afterById.keys, "Hydration must preserve all data-cmp-id keys")
            for ((id, elementBefore) in beforeById) {
                assertSame(
                    elementBefore,
                    afterById[id],
                    "Hydration must reuse existing DOM element for data-cmp-id='$id'",
                )
            }
            assertSame(headingBefore, semanticRoot.querySelector("h1[data-cmp-id]"))
            assertSame(aboutLinkBefore, semanticRoot.querySelector("a[href='$aboutHref']"))

            val clickEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
            aboutLinkBefore.dispatchEvent(clickEvent)
            assertEquals("/about", navigatedTo, "Click on hydrated nav link must invoke Compose OnClick")
            assertTrue(clickEvent.defaultPrevented, "Handled click must prevent duplicate browser navigation")

            // Closing the handle detaches both the click listener and the rAF update loop.
            // Guard Karma's iframe from following the nav href once the bridge stops preventing default.
            handle.close()
            navigatedTo = null
            var defaultPreventedByBridge = true
            val preventKarmaNavigation: (Event) -> Unit = { event ->
                defaultPreventedByBridge = event.defaultPrevented
                event.preventDefault()
            }
            document.addEventListener("click", preventKarmaNavigation)
            try {
                val postCloseEvent = MouseEvent("click", MouseEventInit(bubbles = true, cancelable = true))
                aboutLinkBefore.dispatchEvent(postCloseEvent)
            } finally {
                document.removeEventListener("click", preventKarmaNavigation)
            }
            assertFalse(defaultPreventedByBridge, "Closed runtime handle must not intercept clicks")
            assertNull(navigatedTo, "Closed runtime handle must not dispatch further clicks")
        } finally {
            handle?.close()
            scene.close()
            document.body?.innerHTML = ""
        }
    }

    @Test
    fun hydratesRealGeneratedAboutHtmlAndReusesEveryNode(): Promise<JsAny?> = withSkikoReady {
        document.body!!.innerHTML = GeneratedSiteMarkup.ABOUT_HTML

        val semanticRoot = document.getElementById("semantic-root") as? HTMLElement
        assertNotNull(semanticRoot, "Expected #semantic-root from generated About HTML")

        val beforeById = collectElementsByCmpId(semanticRoot)
        assertTrue(beforeById.isNotEmpty(), "Generated About HTML must contain data-cmp-id elements")

        val scene = ImageComposeScene(width = 800, height = 600) {
            AboutPage()
        }

        var handle: SemanticRuntimeHandle? = null
        try {
            scene.render(0L).close()
            val owner = scene.semanticsOwners.first()

            handle = attachSemanticRuntime(owner = owner, document = document)

            val afterById = collectElementsByCmpId(semanticRoot)
            assertEquals(beforeById.keys, afterById.keys, "Hydration must preserve all data-cmp-id keys")
            for ((id, elementBefore) in beforeById) {
                assertSame(
                    elementBefore,
                    afterById[id],
                    "Hydration must reuse existing DOM element for data-cmp-id='$id'",
                )
            }
        } finally {
            handle?.close()
            scene.close()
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
