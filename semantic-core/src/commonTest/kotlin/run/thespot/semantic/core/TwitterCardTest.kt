package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals

class TwitterCardTest {
    @Test
    fun fallsBackToDefaultTitleAndDescriptionAndPreservesTagOrder() {
        val card = TwitterCard(
            card = TwitterCardType.SummaryLargeImage,
            image = "https://example.com/card.png",
            site = "@thespot",
        )

        val expected = listOf(
            MetaTag("name", "twitter:card", "summary_large_image"),
            MetaTag("name", "twitter:title", "Default Title"),
            MetaTag("name", "twitter:description", "Default Description"),
            MetaTag("name", "twitter:image", "https://example.com/card.png"),
            MetaTag("name", "twitter:site", "@thespot"),
        )

        assertEquals(expected, card.tags(defaultTitle = "Default Title", defaultDescription = "Default Description"))
    }

    @Test
    fun explicitValuesOverrideDefaultsAndBlankFieldsAreOmitted() {
        val card = TwitterCard(
            card = TwitterCardType.Summary,
            title = "Custom Card Title",
            description = "   ",
            image = "",
            site = " ",
        )

        val expected = listOf(
            MetaTag("name", "twitter:card", "summary"),
            MetaTag("name", "twitter:title", "Custom Card Title"),
            MetaTag("name", "twitter:description", "Fallback Description"),
        )

        assertEquals(expected, card.tags(defaultTitle = "Ignored", defaultDescription = "Fallback Description"))
    }

    @Test
    fun omitsTitleAndDescriptionWhenBothCardAndDefaultsAreBlank() {
        val card = TwitterCard(card = TwitterCardType.App)

        assertEquals(
            listOf(MetaTag("name", "twitter:card", "app")),
            card.tags(defaultTitle = "  ", defaultDescription = null),
        )
    }
}
