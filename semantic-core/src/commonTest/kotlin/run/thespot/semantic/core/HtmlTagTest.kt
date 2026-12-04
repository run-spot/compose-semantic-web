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
            HtmlTag.Aside to "aside",
            HtmlTag.Footer to "footer",
            HtmlTag.H1 to "h1",
            HtmlTag.H2 to "h2",
            HtmlTag.H3 to "h3",
            HtmlTag.H4 to "h4",
            HtmlTag.H5 to "h5",
            HtmlTag.H6 to "h6",
            HtmlTag.P to "p",
            HtmlTag.Span to "span",
            HtmlTag.Div to "div",
            HtmlTag.Ul to "ul",
            HtmlTag.Ol to "ol",
            HtmlTag.Li to "li",
            HtmlTag.A to "a",
            HtmlTag.Button to "button",
            HtmlTag.Img to "img",
            HtmlTag.Input to "input",
            HtmlTag.Textarea to "textarea",
            HtmlTag.Form to "form",
            HtmlTag.Label to "label",
            HtmlTag.Select to "select",
            HtmlTag.Option to "option",
            HtmlTag.Table to "table",
            HtmlTag.Thead to "thead",
            HtmlTag.Tbody to "tbody",
            HtmlTag.Tr to "tr",
            HtmlTag.Th to "th",
            HtmlTag.Td to "td",
            HtmlTag.Figure to "figure",
            HtmlTag.Figcaption to "figcaption",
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
