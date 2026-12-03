package run.thespot.semantic.core

import androidx.compose.ui.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HtmlSemanticSpecTest {
    private data class DummyElement(val label: String) : Modifier.Element

    @Test
    fun htmlSemanticModifierIsReadable() {
        val modifier = Modifier.htmlSemantic(
            tag = HtmlTag.A,
            text = "Docs",
            href = "/docs",
            role = "link",
            ariaLabel = "Documentation",
            attributes = mapOf("rel" to "noopener"),
        )

        val spec = modifier.htmlSemanticSpecOrNull()
        assertEquals(
            HtmlSemanticSpec(
                tag = HtmlTag.A,
                text = "Docs",
                href = "/docs",
                role = "link",
                ariaLabel = "Documentation",
                attributes = mapOf("rel" to "noopener"),
            ),
            spec,
        )
    }

    @Test
    fun nearestHtmlSemanticDeclarationWins() {
        val modifier = Modifier
            .htmlSemantic(tag = HtmlTag.Section, role = "region")
            .then(DummyElement("between"))
            .htmlSemantic(tag = HtmlTag.Article, ariaLabel = "Featured")

        val spec = modifier.htmlSemanticSpecOrNull()
        assertEquals(
            HtmlSemanticSpec(tag = HtmlTag.Article, ariaLabel = "Featured"),
            spec,
        )
    }

    @Test
    fun withoutHtmlSemanticRemovesOnlySemanticElements() {
        val first = DummyElement("first")
        val second = DummyElement("second")
        val modifier = Modifier
            .then(first)
            .htmlSemantic(tag = HtmlTag.Section)
            .then(second)
            .htmlSemantic(tag = HtmlTag.Article)

        val stripped = modifier.withoutHtmlSemantic()
        assertNull(stripped.htmlSemanticSpecOrNull())
        assertTrue(stripped.any { it == first })
        assertTrue(stripped.any { it == second })
        assertFalse(stripped.any { it is HtmlSemanticElement })
    }

    @Test
    fun mergeSemanticSpecsAppliesNonNullOverridesAndUnionsAttributes() {
        val base = HtmlSemanticSpec(
            tag = HtmlTag.A,
            text = "Home",
            href = "/home",
            alt = "Base alt",
            role = "link",
            ariaLabel = "Go home",
            attributes = mapOf("data-a" to "1", "data-shared" to "base"),
        )
        val override = HtmlSemanticSpec(
            tag = HtmlTag.Button,
            role = "menuitem",
            attributes = mapOf("data-shared" to "override", "data-b" to "2"),
        )

        val merged = mergeSemanticSpecs(base, override)
        assertEquals(
            HtmlSemanticSpec(
                tag = HtmlTag.Button,
                text = "Home",
                href = "/home",
                alt = "Base alt",
                role = "menuitem",
                ariaLabel = "Go home",
                attributes = mapOf(
                    "data-a" to "1",
                    "data-shared" to "override",
                    "data-b" to "2",
                ),
            ),
            merged,
        )
    }

    @Test
    fun mergeSemanticSpecsHandlesNullBaseAndNullOverride() {
        val override = HtmlSemanticSpec(tag = HtmlTag.Article, role = "article")
        assertEquals(override, mergeSemanticSpecs(base = null, override = override))

        val base = HtmlSemanticSpec(tag = HtmlTag.P, text = "Hello")
        assertEquals(base, mergeSemanticSpecs(base = base, override = null))

        assertNull(mergeSemanticSpecs(base = null, override = null))
    }
}
