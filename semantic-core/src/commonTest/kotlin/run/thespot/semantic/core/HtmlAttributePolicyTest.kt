package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HtmlAttributePolicyTest {
    @Test
    fun rejectsUnsafeEventHandlersSrcdocAndMalformedNames() {
        assertFalse(HtmlAttributePolicy.isSafeName(""))
        assertFalse(HtmlAttributePolicy.isSafeName(" "))
        assertFalse(HtmlAttributePolicy.isSafeName("onclick"))
        assertFalse(HtmlAttributePolicy.isSafeName("ONERROR"))
        assertFalse(HtmlAttributePolicy.isSafeName("onMouseOver"))
        assertFalse(HtmlAttributePolicy.isSafeName("on"))
        assertFalse(HtmlAttributePolicy.isSafeName("srcdoc"))
        assertFalse(HtmlAttributePolicy.isSafeName("SRCDOC"))
        assertFalse(HtmlAttributePolicy.isSafeName("1data"))
        assertFalse(HtmlAttributePolicy.isSafeName("-data"))
        assertFalse(HtmlAttributePolicy.isSafeName("_data"))
        assertFalse(HtmlAttributePolicy.isSafeName("bad name"))
        assertFalse(HtmlAttributePolicy.isSafeName("data\"quote"))
        assertFalse(HtmlAttributePolicy.isSafeName("data>tag"))
    }

    @Test
    fun acceptsValidPlainAttributeNames() {
        assertTrue(HtmlAttributePolicy.isSafeName("data-cmp-id"))
        assertTrue(HtmlAttributePolicy.isSafeName("aria-label"))
        assertTrue(HtmlAttributePolicy.isSafeName("href"))
        assertTrue(HtmlAttributePolicy.isSafeName("data_custom:v1.0"))
        assertTrue(HtmlAttributePolicy.isSafeName("X-Custom"))
    }

    @Test
    fun sanitizesUrlBearingAttributesAndDropsUnsafeSchemes() {
        val urlAttrs = listOf(
            "href",
            "src",
            "action",
            "background",
            "cite",
            "data",
            "formaction",
            "longdesc",
            "manifest",
            "ping",
            "poster",
            "srcset",
            "usemap",
        )
        for (attr in urlAttrs) {
            assertTrue(attr in HtmlAttributePolicy.urlAttributeNames, "Expected $attr in urlAttributeNames")
            assertNull(
                HtmlAttributePolicy.sanitizeValue(attr, "javascript:alert(1)"),
                "Unsafe URL for $attr must be dropped",
            )
            assertEquals(
                "/safe/path",
                HtmlAttributePolicy.sanitizeValue(attr, "  /safe/path  "),
                "Safe relative URL for $attr must be preserved",
            )
            assertEquals(
                "https://example.com/resource",
                HtmlAttributePolicy.sanitizeValue(attr.uppercase(), "https://example.com/resource"),
                "Case-insensitive URL attribute check for $attr",
            )
        }
    }

    @Test
    fun sanitizeValueDropsUnsafeNamesAndPassesSafeNonUrlValues() {
        assertNull(HtmlAttributePolicy.sanitizeValue("onclick", "alert(1)"))
        assertNull(HtmlAttributePolicy.sanitizeValue("srcdoc", "<p>hi</p>"))
        assertNull(HtmlAttributePolicy.sanitizeValue("1bad", "value"))
        assertEquals("kept", HtmlAttributePolicy.sanitizeValue("data-ok", "kept"))
        assertEquals("", HtmlAttributePolicy.sanitizeValue("alt", ""))
    }

    @Test
    fun exposesExpectedReservedAttributeNames() {
        assertEquals(
            setOf(
                "data-cmp-id",
                "role",
                "aria-label",
                "href",
                "src",
                "alt",
                "type",
                "placeholder",
                "value",
            ),
            HtmlAttributePolicy.reservedAttributeNames,
        )
    }
}
