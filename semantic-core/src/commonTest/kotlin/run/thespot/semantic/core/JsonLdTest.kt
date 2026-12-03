package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class JsonLdTest {
    @Test
    fun serializesWebSiteByteExactly() {
        val payload = JsonLd.WebSite(
            name = "Compose Semantic Web",
            url = "https://example.com/",
            description = "Semantic HTML for Compose Multiplatform Web.",
            inLanguage = "en",
        )

        assertEquals(
            """{"@context":"https://schema.org","@type":"WebSite","name":"Compose Semantic Web","url":"https://example.com/","description":"Semantic HTML for Compose Multiplatform Web.","inLanguage":"en"}""",
            payload.toJson(),
        )
    }

    @Test
    fun serializesWebPageOmittingNullAndBlankOptionals() {
        val payload = JsonLd.WebPage(
            name = "About",
            url = "https://example.com/about",
            description = "   ",
            inLanguage = "en",
            isPartOf = "https://example.com/",
        )

        assertEquals(
            """{"@context":"https://schema.org","@type":"WebPage","name":"About","url":"https://example.com/about","inLanguage":"en","isPartOf":"https://example.com/"}""",
            payload.toJson(),
        )
    }

    @Test
    fun serializesArticleInDeclaredFieldOrder() {
        val payload = JsonLd.Article(
            headline = "Hydrating Compose on Wasm",
            url = "https://example.com/guides",
            description = "How static HTML meets live semantics.",
            datePublished = "2026-12-03",
            dateModified = "2026-12-03",
            authorName = "Compose Semantic Web Team",
            image = "https://example.com/og.png",
        )

        assertEquals(
            """{"@context":"https://schema.org","@type":"Article","headline":"Hydrating Compose on Wasm","url":"https://example.com/guides","description":"How static HTML meets live semantics.","datePublished":"2026-12-03","dateModified":"2026-12-03","author":{"@type":"Person","name":"Compose Semantic Web Team"},"image":"https://example.com/og.png"}""",
            payload.toJson(),
        )
    }

    @Test
    fun serializesBreadcrumbListWithOneBasedPositions() {
        val payload = JsonLd.BreadcrumbList(
            items = listOf(
                JsonLd.BreadcrumbItem(name = "Home", url = "https://example.com/"),
                JsonLd.BreadcrumbItem(name = "Guides", url = "https://example.com/guides"),
            ),
        )

        assertEquals(
            """{"@context":"https://schema.org","@type":"BreadcrumbList","itemListElement":[{"@type":"ListItem","position":1,"name":"Home","item":"https://example.com/"},{"@type":"ListItem","position":2,"name":"Guides","item":"https://example.com/guides"}]}""",
            payload.toJson(),
        )
    }

    @Test
    fun escapesQuotesBackslashesAndControlCharactersWhileLeavingHtmlCharsLiteral() {
        val payload = JsonLd.WebSite(
            name = "Say \"Hi\" \\ </script> & \t\n\u0000\u001f",
            url = "https://example.com/",
        )

        assertEquals(
            """{"@context":"https://schema.org","@type":"WebSite","name":"Say \"Hi\" \\ </script> & \u0009\u000a\u0000\u001f","url":"https://example.com/"}""",
            payload.toJson(),
        )
    }

    @Test
    fun rejectsBlankRequiredFields() {
        assertFailsWith<IllegalArgumentException> { JsonLd.WebSite(name = "", url = "https://example.com/") }
        assertFailsWith<IllegalArgumentException> { JsonLd.WebSite(name = "Site", url = "   ") }
        assertFailsWith<IllegalArgumentException> { JsonLd.WebPage(name = " ", url = "https://example.com/") }
        assertFailsWith<IllegalArgumentException> { JsonLd.WebPage(name = "Page", url = "") }
        assertFailsWith<IllegalArgumentException> { JsonLd.Article(headline = "", url = "https://example.com/") }
        assertFailsWith<IllegalArgumentException> { JsonLd.Article(headline = "Title", url = "") }
        assertFailsWith<IllegalArgumentException> { JsonLd.BreadcrumbItem(name = "", url = "https://example.com/") }
        assertFailsWith<IllegalArgumentException> { JsonLd.BreadcrumbItem(name = "Home", url = " ") }
    }
}
