package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SafeUrlTest {
    @Test
    fun blocksUnsafeSchemesIncludingCaseWhitespaceAndPercentEncoding() {
        assertNull(SafeUrl.sanitize("javascript:alert(1)"))
        assertNull(SafeUrl.sanitize("JavaScript:alert(1)"))
        assertNull(SafeUrl.sanitize("  javascript:alert(1)"))
        assertNull(SafeUrl.sanitize("java script:alert(1)"))
        assertNull(SafeUrl.sanitize("java\tscript:alert(1)"))
        assertNull(SafeUrl.sanitize("%6Aavascript:alert(1)"))
        assertNull(SafeUrl.sanitize("%6aavascript:alert(1)"))
        assertNull(SafeUrl.sanitize("vbscript:msgbox(1)"))
        assertNull(SafeUrl.sanitize("data:text/html,<script>alert(1)</script>"))
        assertNull(SafeUrl.sanitize("file:///etc/passwd"))
        assertNull(SafeUrl.sanitize(""))
        assertNull(SafeUrl.sanitize("   "))
        assertNull(SafeUrl.sanitize(null))
    }

    @Test
    fun allowsRelativeUrlsAndSafeSchemesWithoutRewritingPercentEncoding() {
        assertEquals("/", SafeUrl.sanitize("/"))
        assertEquals("/about", SafeUrl.sanitize("  /about  "))
        assertEquals("#top", SafeUrl.sanitize("#top"))
        assertEquals("?q=compose", SafeUrl.sanitize("?q=compose"))
        assertEquals("https://example.com/a%20b", SafeUrl.sanitize("https://example.com/a%20b"))
        assertEquals("http://example.com", SafeUrl.sanitize("http://example.com"))
        assertEquals("mailto:hello@example.com", SafeUrl.sanitize("mailto:hello@example.com"))
        assertEquals("tel:+15551234567", SafeUrl.sanitize("tel:+15551234567"))
    }
}
