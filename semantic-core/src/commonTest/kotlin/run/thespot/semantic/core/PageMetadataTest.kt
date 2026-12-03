package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class PageMetadataTest {
    @Test
    fun openGraphSuppliesDefaultsFromTitleAndDescription() {
        val metadata = PageMetadata(
            title = "Home",
            description = "Welcome to Compose Semantic Web",
        )

        assertEquals(
            mapOf(
                "og:title" to "Home",
                "og:description" to "Welcome to Compose Semantic Web",
            ),
            metadata.openGraph(),
        )
    }

    @Test
    fun openGraphAllowsExplicitOverridesAndExtraTags() {
        val metadata = PageMetadata(
            title = "Home",
            description = "Default description",
            ogTags = mapOf(
                "og:title" to "Custom OG Title",
                "og:type" to "website",
                "og:image" to "https://example.com/og.png",
            ),
        )

        assertEquals(
            mapOf(
                "og:title" to "Custom OG Title",
                "og:description" to "Default description",
                "og:type" to "website",
                "og:image" to "https://example.com/og.png",
            ),
            metadata.openGraph(),
        )
    }

    @Test
    fun openGraphOmitsBlankDescription() {
        val metadata = PageMetadata(title = "Home", description = "")
        val og = metadata.openGraph()
        assertEquals("Home", og["og:title"])
        assertFalse("og:description" in og)
    }

    @Test
    fun semanticRouteRequiresLeadingSlash() {
        assertFailsWith<IllegalArgumentException> {
            SemanticRoute(
                path = "about",
                metadata = PageMetadata(title = "About"),
                content = {},
            )
        }
    }

    @Test
    fun openGraphIncludesTypedFieldsInOrderAndOverridesInPlace() {
        val metadata = PageMetadata(
            title = "Guides",
            description = "Practical guides",
            ogType = OpenGraphType.Article,
            ogUrl = "https://example.com/guides",
            ogImage = "https://example.com/guides.png",
            ogSiteName = "Example",
            ogTags = mapOf(
                "og:type" to "book",
                "og:locale" to "en_US",
            ),
        )

        val entries = metadata.openGraph().entries.map { it.key to it.value }
        assertEquals(
            listOf(
                "og:title" to "Guides",
                "og:description" to "Practical guides",
                "og:type" to "book",
                "og:url" to "https://example.com/guides",
                "og:image" to "https://example.com/guides.png",
                "og:site_name" to "Example",
                "og:locale" to "en_US",
            ),
            entries,
        )
    }
}
