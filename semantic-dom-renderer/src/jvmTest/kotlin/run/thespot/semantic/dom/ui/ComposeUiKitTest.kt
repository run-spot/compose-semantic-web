package run.thespot.semantic.dom.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.dom.DomHtmlRenderOptions
import run.thespot.semantic.dom.ssr.DomSsrRenderer
import kotlin.test.Test
import kotlin.test.assertTrue

class ComposeUiKitTest {
    @Test
    fun rendersStandardComposeSyntaxToSemanticHtmlWithAutoExtractedHoverAndFocusCss() {
        val renderer = DomSsrRenderer(
            DomHtmlRenderOptions(
                pageBackgroundColor = "#F8FAFC",
            ),
        )
        val html = renderer.renderDocument(PageMetadata(title = "Compose UI Kit")) {
            PageContainer {
                Surface(tag = HtmlTag.Header) {
                    Heading(level = 1, text = "Hello Compose")
                    Nav(contentDescription = "Primary") {
                        Link(href = "/about", text = "About")
                    }
                }
                Main {
                    Grid(minColumnWidth = 200.dp, spacing = 16.dp, tag = HtmlTag.Section) {
                        Surface(tag = HtmlTag.Article, borderTopWidth = 3.dp, borderTopColor = Color(0xFF2563EB)) {
                            Text(text = "Metric", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Button(
                                text = "Run",
                                onClick = {},
                                hoverContainerColor = Color(0xFF1D4ED8),
                            )
                            TextField(
                                value = "",
                                onValueChange = {},
                                placeholder = "Search...",
                                contentDescription = "Search",
                            )
                        }
                    }
                }
            }
        }

        assertTrue(html.contains("<header data-cmp-id="), "Header landmark must be emitted")
        assertTrue(html.contains("<nav data-cmp-id="), "Nav landmark must be emitted")
        assertTrue(html.contains("<main data-cmp-id="), "Main landmark must be emitted")
        assertTrue(html.contains("<section data-cmp-id="), "Section landmark must be emitted")
        assertTrue(html.contains("<article data-cmp-id="), "Article landmark must be emitted")
        assertTrue(html.contains("<h1 data-cmp-id="), "H1 heading must be emitted")
        assertTrue(html.contains("body { background-color: #F8FAFC;"), "Page background color must be emitted")
        assertTrue(html.contains(":hover { background-color: #1D4ED8; }"), "Hover CSS rule must be auto-extracted")
        assertTrue(html.contains(":focus {"), "Focus CSS rule must be auto-extracted for TextField")
        assertTrue(html.contains("grid-template-columns: repeat(auto-fit, minmax(200px, 1fr))"), "Grid layout must be emitted")
    }
}
