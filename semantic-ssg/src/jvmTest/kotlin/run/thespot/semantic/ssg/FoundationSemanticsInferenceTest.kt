package run.thespot.semantic.ssg

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.password
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticExtractionPolicy
import run.thespot.semantic.core.SemanticOverlayMode
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.htmlSemantic
import run.thespot.semantic.core.walk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class FoundationSemanticsInferenceTest {
    @Test
    fun infersSemanticHtml5AndAriaUniversallyFromStandardFoundationSemanticsWithoutHtmlSemanticCalls() {
        val renderer = SemanticHtmlRenderer(
            HtmlRenderOptions(
                extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
            ),
        )

        val html = renderer.renderRoute(
            SemanticRoute(
                path = "/foundation-demo",
                metadata = PageMetadata(title = "Universal Foundation Semantics"),
                content = {
                    Column {
                        BasicText(
                            text = "Account Settings",
                            modifier = Modifier.semantics { heading() },
                        )
                        BasicText(
                            text = "Managed by any Compose design system (Material 3, Montage KMP, Foundation).",
                        )
                        // Simulates Material 3 Button / Montage WantedButton (Role.Button + child BasicText)
                        Box(
                            modifier = Modifier
                                .size(120.dp, 40.dp)
                                .semantics { testTag = "save-btn" }
                                .clickable(role = Role.Button) {},
                        ) {
                            BasicText("Save Changes")
                        }
                        // Simulates Material 3 Tab / Montage Tab
                        Box(
                            modifier = Modifier
                                .size(80.dp, 36.dp)
                                .semantics {
                                    role = Role.Tab
                                    selected = true
                                    testTag = "tab-profile"
                                },
                        ) {
                            BasicText("Profile")
                        }
                        // Simulates Checkbox & Switch & RadioButton
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .semantics {
                                    role = Role.Checkbox
                                    toggleableState = ToggleableState.Indeterminate
                                    contentDescription = "Select all"
                                },
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp, 28.dp)
                                .semantics {
                                    role = Role.Switch
                                    toggleableState = ToggleableState.On
                                    contentDescription = "Dark mode"
                                },
                        )
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .semantics {
                                    role = Role.RadioButton
                                    selected = true
                                    contentDescription = "Monthly billing"
                                },
                        )
                        // Simulates Disabled Button
                        Box(
                            modifier = Modifier
                                .size(100.dp, 40.dp)
                                .semantics {
                                    role = Role.Button
                                    disabled()
                                },
                        ) {
                            BasicText("Locked")
                        }
                        // Simulates Material 3 TextField / Montage WantedTextField (EditableText + SetText)
                        Box(
                            modifier = Modifier
                                .size(240.dp, 44.dp)
                                .semantics {
                                    testTag = "search-input"
                                    contentDescription = "Search services"
                                    editableText = AnnotatedString("gateway")
                                    setText { true }
                                },
                        )
                        // Simulates Password field with validation error
                        Box(
                            modifier = Modifier
                                .size(240.dp, 44.dp)
                                .semantics {
                                    contentDescription = "Password"
                                    editableText = AnnotatedString("123")
                                    password()
                                    error("Too short")
                                    setText { true }
                                },
                        )
                        // Simulates ProgressBar
                        Box(
                            modifier = Modifier
                                .size(200.dp, 8.dp)
                                .semantics {
                                    contentDescription = "Upload progress"
                                    progressBarRangeInfo = ProgressBarRangeInfo(0.5f, 0f..1f)
                                },
                        )
                        // Simulates Accessible Image
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .semantics {
                                    role = Role.Image
                                    contentDescription = "Company logo"
                                },
                        )
                        // Simulates List CollectionInfo + CollectionItemInfo
                        Column(
                            modifier = Modifier.semantics {
                                collectionInfo = CollectionInfo(rowCount = 2, columnCount = 1)
                            },
                        ) {
                            BasicText(
                                text = "First item",
                                modifier = Modifier.semantics {
                                    collectionItemInfo = CollectionItemInfo(0, 1, 0, 1)
                                },
                            )
                            BasicText(
                                text = "Second item",
                                modifier = Modifier.semantics {
                                    collectionItemInfo = CollectionItemInfo(1, 1, 0, 1)
                                },
                            )
                        }
                        // Simulates LiveRegion status toast
                        BasicText(
                            text = "Saved successfully",
                            modifier = Modifier.semantics {
                                liveRegion = LiveRegionMode.Polite
                            },
                        )
                        // Decorative hidden node must be omitted
                        BasicText(
                            text = "Decorative hidden",
                            modifier = Modifier.semantics { hideFromAccessibility() },
                        )
                    }
                },
            ),
        )

        assertTrue(html.contains("""<h2 data-cmp-id="c-0">Account Settings</h2>"""), html)
        assertTrue(
            html.contains("""<p data-cmp-id="c-1">Managed by any Compose design system (Material 3, Montage KMP, Foundation).</p>"""),
            html,
        )
        // Button uses TestTag as stable key and absorbs child text inline without nested <p>
        assertTrue(
            html.contains("""<button data-cmp-id="c-k_save-btn" type="button">Save Changes</button>"""),
            html,
        )
        assertFalse(html.contains("<button") && html.contains("<p>Save Changes</p>"), html)

        assertTrue(
            html.contains("""<button data-cmp-id="c-k_tab-profile" role="tab" type="button" aria-selected="true">Profile</button>"""),
            html,
        )
        assertTrue(
            html.contains("""role="checkbox" aria-label="Select all" type="button" aria-checked="mixed""""),
            html,
        )
        assertTrue(
            html.contains("""role="switch" aria-label="Dark mode" type="button" aria-checked="true""""),
            html,
        )
        assertTrue(
            html.contains("""role="radio" aria-label="Monthly billing" type="button" aria-checked="true""""),
            html,
        )
        assertTrue(
            html.contains("""type="button" aria-disabled="true" disabled="disabled">Locked</button>"""),
            html,
        )
        assertTrue(
            html.contains("""<input data-cmp-id="c-k_search-input" aria-label="Search services" type="text" value="gateway">"""),
            html,
        )
        assertTrue(
            html.contains("""aria-label="Password" type="password" value="123" aria-invalid="true">"""),
            html,
        )
        assertTrue(
            html.contains("""role="progressbar" aria-label="Upload progress" aria-valuemax="1" aria-valuemin="0" aria-valuenow="0.5""""),
            html,
        )
        assertTrue(
            html.contains("""<span data-cmp-id="c-11" role="img" aria-label="Company logo"></span>"""),
            html,
        )
        assertTrue(html.contains("<ul data-cmp-id="), html)
        assertTrue(html.contains(">First item</li>"), html)
        assertTrue(html.contains(">Second item</li>"), html)
        assertTrue(html.contains("""aria-live="polite">Saved successfully</p>"""), html)
        assertFalse(html.contains("Decorative hidden"), "Hidden nodes must be excluded from inferred HTML")
    }

    @Test
    fun explicitHtmlSemanticTakesPrecedenceAndMergesStandardAriaState() {
        val renderer = SemanticHtmlRenderer(
            HtmlRenderOptions(
                extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
            ),
        )

        val html = renderer.renderRoute(
            SemanticRoute(
                path = "/",
                metadata = PageMetadata(title = "Mixed explicit and inferred"),
                content = {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText(
                            text = "Hero Title",
                            modifier = Modifier
                                .htmlSemantic(HtmlTag.H1)
                                .semantics { heading() },
                        )
                        Box(
                            modifier = Modifier
                                .size(100.dp, 36.dp)
                                .htmlSemantic(HtmlTag.A, href = "/docs")
                                .semantics { selected = true },
                        ) {
                            BasicText("Docs")
                        }
                    }
                },
            ),
        )

        assertTrue(html.contains("""<main data-cmp-id="c-0">"""), html)
        assertTrue(html.contains("""<h1 data-cmp-id="c-0-0">Hero Title</h1>"""), html)
        assertTrue(html.contains("""<a data-cmp-id="c-0-1" href="/docs" aria-selected="true">Docs</a>"""), html)
    }

    @Test
    fun extractsTypographyAndSkiaSurfacesAndCollapsesTouchOverlaySiblings() {
        val tree = HeadlessSemanticComposition(
            width = 600,
            height = 400,
            extractionPolicy = SemanticExtractionPolicy.FoundationInferred,
        ).capture {
            Column(
                modifier = Modifier
                    .background(Color(0xFFF7F7F8))
                    .padding(20.dp),
            ) {
                // Card with sampled white surface, border, and rounded corners
                Column(
                    modifier = Modifier
                        .htmlSemantic(HtmlTag.Section, key = "card")
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFFFFFFFF))
                        .border(1.dp, Color(0xFFD0D5DD), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                ) {
                    BasicText(
                        text = "Inferred Heading",
                        style = TextStyle(
                            fontSize = 24.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF112233),
                        ),
                        modifier = Modifier.semantics { heading() },
                    )
                    // Touch-overlay pattern (e.g. Montage WantedTouchArea): text sibling overlapped by empty clickable overlay
                    Box(modifier = Modifier.size(120.dp, 40.dp)) {
                        BasicText("Overview")
                        Box(
                            modifier = Modifier
                                .size(120.dp, 40.dp)
                                .clickable {},
                        )
                    }
                    // Outward-bordered input container (e.g. WantedTextField wrapping BasicTextField)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFFFFFFFF))
                            .border(1.dp, Color(0xFF98A2B3), RoundedCornerShape(12.dp))
                            .padding(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(240.dp, 24.dp)
                                .semantics {
                                    testTag = "greeting-input"
                                    editableText = AnnotatedString("")
                                    setText { true }
                                },
                        )
                    }
                }
            }
        }

        val nodes = tree.walk().toList()
        val card = nodes.firstOrNull { it.spec?.key == "card" }
        assertNotNull(card)
        assertEquals("#FFFFFF", card.spec?.style?.backgroundColor)
        assertNotNull(card.spec?.style?.borderColor)
        assertTrue((card.spec?.style?.borderRadiusPx ?: 0f) > 0f)

        val heading = nodes.firstOrNull { it.spec?.tag == HtmlTag.H2 }
        assertNotNull(heading)
        assertEquals(24f, heading.spec?.style?.fontSizePx)
        assertEquals(32f, heading.spec?.style?.lineHeightPx)
        assertEquals(700, heading.spec?.style?.fontWeight)
        assertEquals("#112233", heading.spec?.style?.color)
        assertEquals(SemanticOverlayMode.TransparentText, heading.spec?.style?.overlayMode)

        val buttons = nodes.filter { it.spec?.tag == HtmlTag.Button }
        assertEquals(1, buttons.size, "Touch overlay sibling should collapse into a single <button>Overview</button>")
        assertEquals("Overview", buttons.single().spec?.text)

        val input = nodes.firstOrNull { it.spec?.tag == HtmlTag.Input }
        assertNotNull(input)
        assertNotNull(input.spec?.style?.borderColor, "Outward Skia border scan should detect enclosing input border")
        assertTrue((input.spec?.style?.paddingPx ?: 0f) >= 8f, "Outward Skia border scan should record enclosure inset")
    }
}
