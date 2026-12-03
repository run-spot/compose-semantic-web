package run.thespot.semantic.core

import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsConfiguration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class HtmlSemanticSpecTest {
    @Test
    fun semanticsConfigurationRoundTripsHtmlSemanticSpec() {
        val config = SemanticsConfiguration()
        assertNull(config.getOrElseNullable(HtmlSemanticPropertyKey) { null })

        val spec = HtmlSemanticSpec(
            tag = HtmlTag.A,
            text = "Docs",
            href = "/docs",
            role = "link",
            ariaLabel = "Documentation",
            attributes = mapOf("rel" to "noopener"),
        )
        config.htmlSemanticSpec = spec

        assertEquals(spec, config.getOrElseNullable(HtmlSemanticPropertyKey) { null })
    }

    @Test
    fun laterAssignmentReplacesEarlierSpecOnSameConfiguration() {
        val config = SemanticsConfiguration()
        config.htmlSemanticSpec = HtmlSemanticSpec(tag = HtmlTag.Section, role = "region")
        val updated = HtmlSemanticSpec(tag = HtmlTag.Article, ariaLabel = "Featured")
        config.htmlSemanticSpec = updated

        assertEquals(updated, config.getOrElseNullable(HtmlSemanticPropertyKey) { null })
    }

    @Test
    fun htmlSemanticModifierBuildsChainWithoutThrowing() {
        val modifier = Modifier
            .htmlSemantic(tag = HtmlTag.Section, role = "region")
            .htmlSemantic(
                tag = HtmlTag.Article,
                text = "Post",
                href = "/posts/1",
                src = "/hero.png",
                alt = "Hero",
                role = "article",
                ariaLabel = "Featured post",
                attributes = mapOf("data-kind" to "featured"),
            )

        assertNotEquals(Modifier, modifier)
    }

    @Test
    fun nodeSnapshotPreservesSpecTextIdAndChildren() {
        val root = HtmlSemanticNode(spec = null)
        val bare = HtmlSemanticNode(spec = null, text = "Plain text")
        val heading = HtmlSemanticNode(spec = HtmlSemanticSpec(HtmlTag.H1, text = "Title"))
        root.children.add(bare)
        root.children.add(heading)
        SemanticId.assign(root)

        val copy = root.snapshot()
        assertEquals("c", copy.id)
        assertNull(copy.spec)
        assertNull(copy.text)
        assertEquals(2, copy.children.size)

        assertEquals("c-0", copy.children[0].id)
        assertNull(copy.children[0].spec)
        assertEquals("Plain text", copy.children[0].text)

        assertEquals("c-1", copy.children[1].id)
        assertEquals(HtmlTag.H1, copy.children[1].spec?.tag)
        assertEquals("Title", copy.children[1].spec?.text)
    }
}
