package run.thespot.semantic.ssg

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import run.thespot.semantic.core.HeadLink
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.htmlFieldA11y
import run.thespot.semantic.core.htmlSemantic
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * M5 accessibility fixes covered by this suite:
 *
 * - D2/D3 — a third-party text field (Montage `WantedTextField`, Material `OutlinedTextField`)
 *   exposes no accessible name, invalid state, or error reference on its inner `<input>`.
 *   `Modifier.htmlFieldA11y` on the component's own `Modifier` now reaches that field.
 * - D5 — selection state on a plain `<button>` must be `aria-pressed`, not `aria-selected`
 *   (which is invalid on `role=button`).
 * - D6 — site-wide icon links are emitted in `<head>` and unsafe hrefs are dropped.
 */
class FieldA11yAndHeadLinkTest {
    private fun renderWith(
        options: HtmlRenderOptions = HtmlRenderOptions(
            extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
        ),
        content: @androidx.compose.runtime.Composable () -> Unit,
    ): String = SemanticHtmlRenderer(options).renderRoute(
        SemanticRoute(path = "/form", metadata = PageMetadata(title = "Field a11y"), content = content),
    )

    private fun tag(html: String, name: String): String =
        Regex("<$name\\b[^>]*>").find(html)?.value
            ?: error("Expected a <$name> element in:\n$html")

    @Test
    fun inferredFieldInheritsAccessibleNameInvalidStateAndDescriptionFromItsComponentWrapper() {
        val html = renderWith {
            Column {
                Column(
                    modifier = Modifier.htmlFieldA11y(
                        label = "Service name (required)",
                        invalid = true,
                        describedBy = "dash-form-error",
                    ),
                ) {
                    BasicText("Service Name")
                    Box(
                        modifier = Modifier.semantics {
                            editableText = AnnotatedString("checkout-api")
                            setText { true }
                        },
                    )
                }
            }
        }

        val input = tag(html, "input")
        assertTrue(input.contains("""aria-label="Service name (required)""""), input)
        assertTrue(input.contains("""aria-invalid="true""""), input)
        assertTrue(input.contains("""aria-describedby="dash-form-error""""), input)
        assertTrue(input.contains("""value="checkout-api""""), input)
    }

    @Test
    fun fieldWrapperEmitsNoElementAndNeverDropsItsVisibleTitle() {
        val html = renderWith {
            Column(
                modifier = Modifier.htmlFieldA11y(label = "Owner name (required)"),
            ) {
                BasicText("Owner")
                Box(
                    modifier = Modifier.semantics {
                        editableText = AnnotatedString("")
                        setText { true }
                    },
                )
            }
        }

        assertTrue(tag(html, "input").contains("""aria-label="Owner name (required)""""), html)
        // The visible Montage title stays in the document as ordinary text.
        assertTrue(html.contains("Owner"), html)
        // No wrapper element: the field annotation is metadata, not markup.
        assertFalse(html.contains("aria-label=\"Owner name (required)\">Owner<"), html)
    }

    @Test
    fun validationMessageIsALiveRegionReferencedByTheInvalidField() {
        val html = renderWith {
            Column {
                Column(
                    modifier = Modifier.htmlFieldA11y(
                        label = "Service name (required)",
                        invalid = true,
                        describedBy = "dash-form-error",
                    ),
                ) {
                    BasicText("Service Name")
                    Box(
                        modifier = Modifier.semantics {
                            editableText = AnnotatedString("")
                            setText { true }
                        },
                    )
                }
                BasicText(
                    text = "Service name is required.",
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.P,
                        role = "alert",
                        key = "dash-form-error",
                        attributes = mapOf("id" to "dash-form-error", "aria-live" to "assertive"),
                    ),
                )
            }
        }

        val alert = Regex("""<p[^>]*role="alert"[^>]*>""").find(html)?.value
            ?: error("Expected a <p role=\"alert\"> in:\n$html")
        assertTrue(alert.contains("""role="alert""""), alert)
        assertTrue(alert.contains("""id="dash-form-error""""), alert)
        assertTrue(alert.contains("""aria-live="assertive""""), alert)
        assertTrue(html.contains("Service name is required."), html)
        assertTrue(tag(html, "input").contains("""aria-describedby="dash-form-error""""), html)
    }

    @Test
    fun selectionOnAPlainButtonIsAriaPressedNotAriaSelected() {
        val html = renderWith {
            Column {
                Box(
                    modifier = Modifier
                        .size(80.dp, 32.dp)
                        .semantics {
                            testTag = "chip-all"
                            role = Role.Button
                            selected = true
                        },
                ) {
                    BasicText("All")
                }
                Box(
                    modifier = Modifier
                        .size(80.dp, 32.dp)
                        .semantics {
                            testTag = "tab-profile"
                            role = Role.Tab
                            selected = true
                        },
                ) {
                    BasicText("Profile")
                }
            }
        }

        val chip = tag(html, "button")
        assertTrue(chip.contains("""aria-pressed="true""""), chip)
        assertFalse(chip.contains("aria-selected"), chip)

        val tab = Regex("""<button[^>]*role="tab"[^>]*>""").find(html)?.value
            ?: error("Expected a role=tab button in:\n$html")
        assertTrue(tab.contains("""aria-selected="true""""), tab)
        assertFalse(tab.contains("aria-pressed"), tab)
    }

    @Test
    fun rendersIconLinksInTheHeadAndDropsUnsafeOrIncompleteOnes() {
        val html = renderWith(
            options = HtmlRenderOptions(
                extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
                iconLinks = listOf(
                    HeadLink("icon", "/compose-semantic-web/favicon.svg", type = "image/svg+xml"),
                    HeadLink("icon", "/compose-semantic-web/favicon.png", type = "image/png", sizes = "32x32"),
                    HeadLink("apple-touch-icon", "/compose-semantic-web/apple-touch-icon.png", sizes = "180x180"),
                    HeadLink("icon", "javascript:alert(1)"),
                    HeadLink("  ", "/ignored.png"),
                    HeadLink("icon", ""),
                ),
            ),
        ) {
            Column { BasicText("Head links") }
        }

        assertTrue(
            html.contains("""<link rel="icon" href="/compose-semantic-web/favicon.svg" type="image/svg+xml">"""),
            html,
        )
        assertTrue(
            html.contains("""<link rel="icon" href="/compose-semantic-web/favicon.png" type="image/png" sizes="32x32">"""),
            html,
        )
        assertTrue(
            html.contains("""<link rel="apple-touch-icon" href="/compose-semantic-web/apple-touch-icon.png" sizes="180x180">"""),
            html,
        )
        assertFalse(html.contains("javascript:"), html)
        assertFalse(html.contains("/ignored.png"), html)
    }
}
