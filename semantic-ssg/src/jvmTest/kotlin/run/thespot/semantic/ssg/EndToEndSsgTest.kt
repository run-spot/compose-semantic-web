package run.thespot.semantic.ssg

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.unit.dp
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.htmlSemantic
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EndToEndSsgTest {
    private val homeContent: @Composable () -> Unit = {
        Column {
            Column(Modifier.htmlSemantic(HtmlTag.Header)) {
                BasicText("Compose Semantic Web", Modifier.htmlSemantic(HtmlTag.H1))
                Row(Modifier.htmlSemantic(HtmlTag.Nav)) {
                    BasicText("Home", Modifier.htmlSemantic(HtmlTag.A, href = "/").clickable {})
                    BasicText("About", Modifier.htmlSemantic(HtmlTag.A, href = "/about").clickable {})
                }
            }
            Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                Column(Modifier.htmlSemantic(HtmlTag.Section)) {
                    Column(Modifier.htmlSemantic(HtmlTag.Ul)) {
                        BasicText("Zero cloaking", Modifier.htmlSemantic(HtmlTag.Li))
                        BasicText("Deterministic IDs", Modifier.htmlSemantic(HtmlTag.Li))
                    }
                    BasicText("Get started", Modifier.htmlSemantic(HtmlTag.Button).clickable {})
                    Image(
                        painter = ColorPainter(Color.Gray),
                        contentDescription = "Architecture diagram",
                        modifier = Modifier
                            .size(width = 320.dp, height = 180.dp)
                            .htmlSemantic(
                                tag = HtmlTag.Img,
                                src = "/images/diagram.png",
                                alt = "Architecture diagram",
                            ),
                    )
                }
            }
            Column(Modifier.htmlSemantic(HtmlTag.Footer)) {
                BasicText("Built with Compose Multiplatform", Modifier.htmlSemantic(HtmlTag.P))
            }
        }
    }

    private fun sampleHomeRoute(): SemanticRoute = SemanticRoute(
        path = "/",
        metadata = PageMetadata(
            title = "Compose Semantic Web",
            description = "Static semantic HTML from Compose",
            canonical = "https://example.com/",
        ),
        content = homeContent,
    )

    @Test
    fun renderingSameRouteTwiceProducesByteIdenticalDocuments() {
        val route = sampleHomeRoute()

        val renderer = SemanticHtmlRenderer()
        val first = renderer.renderRoute(route)
        val second = renderer.renderRoute(route)

        assertContentEquals(
            first.toByteArray(StandardCharsets.UTF_8),
            second.toByteArray(StandardCharsets.UTF_8),
        )
        assertTrue(first.contains("""<header data-cmp-id="c-0">"""))
        assertTrue(first.contains("""<h1 data-cmp-id="c-0-0">Compose Semantic Web</h1>"""))
        assertTrue(first.contains("""<nav data-cmp-id="c-0-1">"""))
        assertTrue(first.contains("""<a data-cmp-id="c-0-1-0" href="/">Home</a>"""))
        assertTrue(first.contains("""<a data-cmp-id="c-0-1-1" href="/about">About</a>"""))
        assertTrue(first.contains("""<main data-cmp-id="c-1">"""))
        assertTrue(first.contains("""<section data-cmp-id="c-1-0">"""))
        assertTrue(first.contains("""<ul data-cmp-id="c-1-0-0">"""))
        assertTrue(first.contains("""<li data-cmp-id="c-1-0-0-0">Zero cloaking</li>"""))
        assertTrue(first.contains("""<li data-cmp-id="c-1-0-0-1">Deterministic IDs</li>"""))
        assertTrue(first.contains("""<button data-cmp-id="c-1-0-1">Get started</button>"""))
        assertTrue(
            first.contains(
                """<img data-cmp-id="c-1-0-2" src="/images/diagram.png" alt="Architecture diagram">""",
            ),
        )
        assertTrue(first.contains("""<footer data-cmp-id="c-2">"""))
        assertTrue(first.contains("""<p data-cmp-id="c-2-0">Built with Compose Multiplatform</p>"""))
    }

    @Test
    fun siteGeneratorWritesIndexAndNestedRoutesToOutputDirectory() {
        val routes = listOf(
            SemanticRoute(
                path = "/",
                metadata = PageMetadata(title = "Home"),
                content = homeContent,
            ),
            SemanticRoute(
                path = "/about",
                metadata = PageMetadata(title = "About", description = "About this project"),
                content = {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("About", Modifier.htmlSemantic(HtmlTag.H1))
                        BasicText("Shared Compose source of truth.", Modifier.htmlSemantic(HtmlTag.P))
                    }
                },
            ),
            SemanticRoute(
                path = "/posts/1",
                metadata = PageMetadata(title = "First Post"),
                content = {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("First Post", Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
            ),
        )

        val outputDir = Files.createTempDirectory("semantic-ssg-test-")
        try {
            val written = SemanticSiteGenerator.generate(routes, outputDir)

            val expectedPaths = listOf(
                outputDir.resolve("index.html"),
                outputDir.resolve("about").resolve("index.html"),
                outputDir.resolve("posts").resolve("1").resolve("index.html"),
            )
            assertEquals(expectedPaths, written)

            for (path in expectedPaths) {
                assertTrue(Files.isRegularFile(path), "Expected generated file at $path")
            }

            val indexHtml = Files.readString(expectedPaths[0], StandardCharsets.UTF_8)
            val aboutHtml = Files.readString(expectedPaths[1], StandardCharsets.UTF_8)
            val postHtml = Files.readString(expectedPaths[2], StandardCharsets.UTF_8)

            assertTrue(indexHtml.contains("<title>Home</title>"))
            assertTrue(indexHtml.contains("""<button data-cmp-id="c-1-0-1">Get started</button>"""))

            assertTrue(aboutHtml.contains("<title>About</title>"))
            assertTrue(aboutHtml.contains("""<h1 data-cmp-id="c-0-0">About</h1>"""))
            assertTrue(aboutHtml.contains("""<p data-cmp-id="c-0-1">Shared Compose source of truth.</p>"""))

            assertTrue(postHtml.contains("<title>First Post</title>"))
            assertTrue(postHtml.contains("""<h1 data-cmp-id="c-0-0">First Post</h1>"""))
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun writesSampleSiteToBuildDirectory() {
        val outputDir = Path.of("build", "sample-site")
        val written = SemanticSiteGenerator.generate(listOf(sampleHomeRoute()), outputDir)
        val indexPath = outputDir.resolve("index.html")

        assertEquals(listOf(indexPath), written)
        assertTrue(Files.isRegularFile(indexPath), "Expected sample site file at $indexPath")

        val html = Files.readString(indexPath, StandardCharsets.UTF_8)
        assertTrue(html.contains("""<h1 data-cmp-id="c-0-0">"""))
    }
}
