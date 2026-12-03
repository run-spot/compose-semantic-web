package run.thespot.semantic.ssg

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.unit.dp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.htmlSemantic
import run.thespot.semantic.core.walk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HeadlessSemanticCompositionTest {
    @Test
    fun capturesRealComposeSemanticsTreeWithDeterministicIds() {
        var clickInvoked = false
        val page: @Composable () -> Unit = {
            Column {
                Column(Modifier.htmlSemantic(HtmlTag.Header)) {
                    Row(Modifier.htmlSemantic(HtmlTag.Nav)) {
                        BasicText("Home", Modifier.htmlSemantic(HtmlTag.A, href = "/").clickable { clickInvoked = true })
                        BasicText("About", Modifier.htmlSemantic(HtmlTag.A, href = "/about").clickable { clickInvoked = true })
                    }
                }
                Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                    Column(Modifier.htmlSemantic(HtmlTag.Section)) {
                        Column(Modifier.htmlSemantic(HtmlTag.Ul)) {
                            BasicText("First", Modifier.htmlSemantic(HtmlTag.Li))
                            BasicText("Second", Modifier.htmlSemantic(HtmlTag.Li))
                        }
                        BasicText(
                            "Subscribe",
                            Modifier
                                .htmlSemantic(HtmlTag.Button)
                                .clickable { clickInvoked = true },
                        )
                        Image(
                            painter = ColorPainter(Color.Gray),
                            contentDescription = "Hero",
                            modifier = Modifier
                                .size(32.dp)
                                .htmlSemantic(HtmlTag.Img, src = "/hero.png", alt = "Hero"),
                        )
                    }
                }
            }
        }

        val composition = HeadlessSemanticComposition()
        val firstTree = composition.capture(page)
        val secondTree = composition.capture(page)

        assertFalse(clickInvoked, "Clickable lambdas must not be invoked during headless composition")

        val expectedNodes = listOf(
            "c" to null,
            "c-0" to HtmlTag.Header,
            "c-0-0" to HtmlTag.Nav,
            "c-0-0-0" to HtmlTag.A,
            "c-0-0-1" to HtmlTag.A,
            "c-1" to HtmlTag.Main,
            "c-1-0" to HtmlTag.Section,
            "c-1-0-0" to HtmlTag.Ul,
            "c-1-0-0-0" to HtmlTag.Li,
            "c-1-0-0-1" to HtmlTag.Li,
            "c-1-0-1" to HtmlTag.Button,
            "c-1-0-2" to HtmlTag.Img,
        )

        val actualNodes = firstTree.walk().map { it.id to it.spec?.tag }.toList()
        assertEquals(expectedNodes, actualNodes)

        val firstIds = firstTree.walk().map { it.id }.toList()
        val secondIds = secondTree.walk().map { it.id }.toList()
        assertEquals(firstIds, secondIds)
    }

    @Test
    fun keepsBareTextNodesThatHaveNoHtmlSemanticDeclaration() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Article)) {
                BasicText("plain")
                BasicText("Heading", Modifier.htmlSemantic(HtmlTag.H2))
            }
        }

        val article = tree.children.single()
        assertEquals(HtmlTag.Article, article.spec?.tag)
        assertEquals(2, article.children.size)

        val bareText = article.children[0]
        assertNull(bareText.spec)
        assertEquals("plain", bareText.text)

        val heading = article.children[1]
        assertEquals(HtmlTag.H2, heading.spec?.tag)
        assertEquals("Heading", heading.spec?.text)
    }

    @Test
    fun readsContentDescriptionAndEditableTextWhenNoTextPropertyExists() {
        val tree = HeadlessSemanticComposition().capture {
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                Image(
                    painter = ColorPainter(Color.LightGray),
                    contentDescription = "System diagram",
                    modifier = Modifier.size(24.dp),
                )
                BasicTextField(
                    value = "Editable query",
                    onValueChange = {},
                    modifier = Modifier.size(width = 160.dp, height = 32.dp),
                )
            }
        }

        val main = tree.children.single()
        assertEquals(HtmlTag.Main, main.spec?.tag)
        assertEquals(2, main.children.size)

        val imageText = main.children[0]
        assertNull(imageText.spec)
        assertEquals("System diagram", imageText.text)

        val editableText = main.children[1]
        assertNull(editableText.spec)
        assertEquals("Editable query", editableText.text)
    }

    @Test
    fun extractsSpecFieldsVerbatim() {
        val tree = HeadlessSemanticComposition().capture {
            Box(
                Modifier
                    .size(48.dp)
                    .htmlSemantic(
                        tag = HtmlTag.A,
                        text = "Docs",
                        href = "/docs",
                        src = "/icon.png",
                        alt = "Docs icon",
                        role = "link",
                        ariaLabel = "Read documentation",
                        attributes = mapOf("rel" to "noopener", "data-section" to "top"),
                    ),
            )
        }

        val node = tree.children.single()
        val spec = assertNotNull(node.spec)
        assertEquals(HtmlTag.A, spec.tag)
        assertEquals("Docs", spec.text)
        assertEquals("/docs", spec.href)
        assertEquals("/icon.png", spec.src)
        assertEquals("Docs icon", spec.alt)
        assertEquals("link", spec.role)
        assertEquals("Read documentation", spec.ariaLabel)
        assertEquals(mapOf("rel" to "noopener", "data-section" to "top"), spec.attributes)
    }
}
