package run.thespot.semantic.ssg

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import run.thespot.semantic.core.A
import run.thespot.semantic.core.Button
import run.thespot.semantic.core.Group
import run.thespot.semantic.core.Header
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.Img
import run.thespot.semantic.core.Li
import run.thespot.semantic.core.Main
import run.thespot.semantic.core.Nav
import run.thespot.semantic.core.Section
import run.thespot.semantic.core.Ul
import run.thespot.semantic.core.htmlSemantic
import run.thespot.semantic.core.walk
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class HeadlessSemanticCompositionTest {
    @Test
    fun capturesNestedTreeWithDeterministicStructuralIds() {
        var clickInvoked = false
        val page: @Composable () -> Unit = {
            Group {
                Header {
                    Nav {
                        A(href = "/", text = "Home")
                        A(href = "/about", text = "About")
                    }
                }
                Main {
                    Section {
                        Ul {
                            Li("First")
                            Li("Second")
                        }
                        Button(onClick = { clickInvoked = true }, text = "Subscribe")
                        Img(src = "/hero.png", alt = "Hero")
                    }
                }
            }
        }

        val composition = HeadlessSemanticComposition()
        val firstTree = composition.capture(page)
        val secondTree = composition.capture(page)

        assertFalse(clickInvoked, "Button onClick must not be invoked during headless composition")

        val expectedNodes = listOf(
            "c" to null,
            "c-0" to null,
            "c-0-0" to HtmlTag.Header,
            "c-0-0-0" to HtmlTag.Nav,
            "c-0-0-0-0" to HtmlTag.A,
            "c-0-0-0-1" to HtmlTag.A,
            "c-0-1" to HtmlTag.Main,
            "c-0-1-0" to HtmlTag.Section,
            "c-0-1-0-0" to HtmlTag.Ul,
            "c-0-1-0-0-0" to HtmlTag.Li,
            "c-0-1-0-0-1" to HtmlTag.Li,
            "c-0-1-0-1" to HtmlTag.Button,
            "c-0-1-0-2" to HtmlTag.Img,
        )

        val actualNodes = firstTree.walk().map { it.id to it.spec?.tag }.toList()
        assertEquals(expectedNodes, actualNodes)

        val firstIds = firstTree.walk().map { it.id }.toList()
        val secondIds = secondTree.walk().map { it.id }.toList()
        assertEquals(firstIds, secondIds)
    }

    @Test
    fun mergesModifierSemanticSpecOverPrimitiveAndGroup() {
        val tree = HeadlessSemanticComposition().capture {
            Group(modifier = Modifier.htmlSemantic(tag = HtmlTag.Article, role = "article")) {
                Nav(
                    modifier = Modifier.htmlSemantic(
                        tag = HtmlTag.Nav,
                        ariaLabel = "Primary",
                        attributes = mapOf("data-section" to "top"),
                    ),
                ) {
                    Group {
                        A(href = "/docs", text = "Docs")
                    }
                }
            }
        }

        val article = tree.children.single()
        assertEquals(HtmlTag.Article, article.spec?.tag)
        assertEquals("article", article.spec?.role)

        val nav = article.children.single()
        assertEquals(HtmlTag.Nav, nav.spec?.tag)
        assertEquals("Primary", nav.spec?.ariaLabel)
        assertEquals("top", nav.spec?.attributes?.get("data-section"))

        val innerGroup = nav.children.single()
        assertNull(innerGroup.spec)
        assertEquals(HtmlTag.A, innerGroup.children.single().spec?.tag)
    }
}
