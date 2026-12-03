package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HtmlTagTest {
    @Test
    fun htmlNamesMatchExpectedLowercaseTags() {
        val expected = mapOf(
            HtmlTag.Main to "main",
            HtmlTag.Header to "header",
            HtmlTag.Nav to "nav",
            HtmlTag.Section to "section",
            HtmlTag.Article to "article",
            HtmlTag.Footer to "footer",
            HtmlTag.H1 to "h1",
            HtmlTag.H2 to "h2",
            HtmlTag.H3 to "h3",
            HtmlTag.P to "p",
            HtmlTag.Span to "span",
            HtmlTag.Ul to "ul",
            HtmlTag.Li to "li",
            HtmlTag.A to "a",
            HtmlTag.Button to "button",
            HtmlTag.Img to "img",
            HtmlTag.Input to "input",
        )

        assertEquals(expected.size, HtmlTag.entries.size)
        for ((tag, htmlName) in expected) {
            assertEquals(htmlName, tag.htmlName)
        }
    }

    @Test
    fun onlyImgAndInputAreVoidElements() {
        val voidTags = setOf(HtmlTag.Img, HtmlTag.Input)
        for (tag in HtmlTag.entries) {
            if (tag in voidTags) {
                assertTrue(tag.isVoid, "Expected $tag to be a void element")
            } else {
                assertFalse(tag.isVoid, "Expected $tag not to be a void element")
            }
        }
    }
}
