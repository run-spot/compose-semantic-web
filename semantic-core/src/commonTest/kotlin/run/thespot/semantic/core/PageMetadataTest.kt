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
}
