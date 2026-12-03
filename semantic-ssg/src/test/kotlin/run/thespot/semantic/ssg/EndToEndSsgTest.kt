package run.thespot.semantic.ssg

import androidx.compose.runtime.Composable
import run.thespot.semantic.core.A
import run.thespot.semantic.core.Button
import run.thespot.semantic.core.Footer
import run.thespot.semantic.core.Group
import run.thespot.semantic.core.H1
import run.thespot.semantic.core.Header
import run.thespot.semantic.core.Img
import run.thespot.semantic.core.Li
import run.thespot.semantic.core.Main
import run.thespot.semantic.core.Nav
import run.thespot.semantic.core.P
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.Section
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.Ul
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class EndToEndSsgTest {
    private val homeContent: @Composable () -> Unit = {
        Group {
            Header {
                H1("Compose Semantic Web")
                Nav {
                    A(href = "/", text = "Home")
                    A(href = "/about", text = "About")
                }
            }
            Main {
                Section {
                    Ul {
                        Li("Zero cloaking")
                        Li("Deterministic IDs")
                    }
                    Button(onClick = {}, text = "Get started")
                    Img(src = "/images/diagram.png", alt = "Architecture diagram")
                }
            }
            Footer {
                P("Built with Compose Multiplatform")
            }
        }
    }

    @Test
    fun renderingSameRouteTwiceProducesByteIdenticalDocuments() {
        val route = SemanticRoute(
            path = "/",
            metadata = PageMetadata(
                title = "Compose Semantic Web",
                description = "Static semantic HTML from Compose",
                canonical = "https://example.com/",
            ),
            content = homeContent,
        )

        val renderer = SemanticHtmlRenderer()
        val first = renderer.renderRoute(route)
        val second = renderer.renderRoute(route)

        assertContentEquals(
            first.toByteArray(StandardCharsets.UTF_8),
            second.toByteArray(StandardCharsets.UTF_8),
        )
        assertTrue(first.contains("""<h1 data-cmp-id="c-0-0-0">Compose Semantic Web</h1>"""))
        assertTrue(first.contains("""<a data-cmp-id="c-0-0-1-0" href="/">Home</a>"""))
        assertTrue(first.contains("""<a data-cmp-id="c-0-0-1-1" href="/about">About</a>"""))
        assertTrue(first.contains("""<li data-cmp-id="c-0-1-0-0-0">Zero cloaking</li>"""))
        assertTrue(first.contains("""<li data-cmp-id="c-0-1-0-0-1">Deterministic IDs</li>"""))
        assertTrue(first.contains("""<button data-cmp-id="c-0-1-0-1">Get started</button>"""))
        assertTrue(
            first.contains(
                """<img data-cmp-id="c-0-1-0-2" src="/images/diagram.png" alt="Architecture diagram">""",
            ),
        )
        assertTrue(first.contains("""<p data-cmp-id="c-0-2-0">Built with Compose Multiplatform</p>"""))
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
                    Main {
                        H1("About")
                        P("Shared Compose source of truth.")
                    }
                },
            ),
            SemanticRoute(
                path = "/posts/1",
                metadata = PageMetadata(title = "First Post"),
                content = {
                    Main {
                        H1("First Post")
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
            assertTrue(indexHtml.contains("""<button data-cmp-id="c-0-1-0-1">Get started</button>"""))

            assertTrue(aboutHtml.contains("<title>About</title>"))
            assertTrue(aboutHtml.contains("""<h1 data-cmp-id="c-0-0">About</h1>"""))
            assertTrue(aboutHtml.contains("""<p data-cmp-id="c-0-1">Shared Compose source of truth.</p>"""))

            assertTrue(postHtml.contains("<title>First Post</title>"))
            assertTrue(postHtml.contains("""<h1 data-cmp-id="c-0-0">First Post</h1>"""))
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }
}
