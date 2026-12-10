package run.thespot.semantic.ssg

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.RobotsRule
import run.thespot.semantic.core.RobotsTxtConfig
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.core.SitemapEntry
import run.thespot.semantic.core.htmlSemantic
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SemanticSiteSpecGeneratorTest {
    private fun twoRouteSpec(robots: RobotsTxtConfig? = RobotsTxtConfig()): SemanticSiteSpec =
        SemanticSiteSpec(
            baseUrl = "https://example.com/",
            routes = listOf(
                SemanticRoute(
                    path = "/",
                    metadata = PageMetadata(title = "Home", description = "Home description"),
                ) {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("Welcome", Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
                SemanticRoute(
                    path = "/about",
                    metadata = PageMetadata(title = "About"),
                ) {
                    Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                        BasicText("About Us", Modifier.htmlSemantic(HtmlTag.H1))
                    }
                },
            ),
            sitemap = SitemapOptions(
                lastModified = "2026-12-03",
                changeFrequency = SitemapChangeFrequency.Weekly,
                priority = 0.8,
            ),
            robots = robots,
        )

    @Test
    fun generatesByteExactPagesSitemapAndRobotsWithCanonicalAndOgUrlDefaults() {
        val outputDir = Files.createTempDirectory("semantic-site-spec-")
        try {
            val result = SemanticSiteGenerator.generate(twoRouteSpec(), outputDir)

            assertEquals(
                listOf(
                    outputDir.resolve("index.html"),
                    outputDir.resolve("about").resolve("index.html"),
                ),
                result.pages,
            )
            val sitemapPath = assertNotNull(result.sitemap)
            val robotsPath = assertNotNull(result.robots)
            assertEquals(outputDir.resolve("sitemap.xml"), sitemapPath)
            assertEquals(outputDir.resolve("robots.txt"), robotsPath)

            val expectedHomeHtml = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>Home</title>
                  <meta name="description" content="Home description">
                  <link rel="canonical" href="https://example.com/">
                  <meta property="og:title" content="Home">
                  <meta property="og:description" content="Home description">
                  <meta property="og:url" content="https://example.com/">
                </head>
                <body>
                  <div id="semantic-root">
                    <main data-cmp-id="c-0">
                      <h1 data-cmp-id="c-0-0">Welcome</h1>
                    </main>
                  </div>
                  <canvas id="ComposeTarget"></canvas>
                  <script type="module" src="/app.js"></script>
                </body>
                </html>
            """.trimIndent() + "\n"

            val expectedAboutHtml = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <title>About</title>
                  <link rel="canonical" href="https://example.com/about/">
                  <meta property="og:title" content="About">
                  <meta property="og:url" content="https://example.com/about/">
                </head>
                <body>
                  <div id="semantic-root">
                    <main data-cmp-id="c-0">
                      <h1 data-cmp-id="c-0-0">About Us</h1>
                    </main>
                  </div>
                  <canvas id="ComposeTarget"></canvas>
                  <script type="module" src="/app.js"></script>
                </body>
                </html>
            """.trimIndent() + "\n"

            val expectedRobots = """
                User-agent: *

                Sitemap: https://example.com/sitemap.xml
            """.trimIndent() + "\n"

            assertEquals(expectedHomeHtml, Files.readString(result.pages[0], StandardCharsets.UTF_8))
            assertEquals(expectedAboutHtml, Files.readString(result.pages[1], StandardCharsets.UTF_8))
            assertEquals(expectedRobots, Files.readString(robotsPath, StandardCharsets.UTF_8))

            // Verify sitemap parses cleanly with namespace-aware DOM parser.
            val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            val doc = factory.newDocumentBuilder().parse(sitemapPath.toFile())
            val ns = "http://www.sitemaps.org/schemas/sitemap/0.9"
            val urls = doc.getElementsByTagNameNS(ns, "url")
            assertEquals(2, urls.length)

            val locs = doc.getElementsByTagNameNS(ns, "loc")
            assertEquals("https://example.com/", locs.item(0).textContent)
            assertEquals("https://example.com/about/", locs.item(1).textContent)

            val lastmods = doc.getElementsByTagNameNS(ns, "lastmod")
            assertEquals(2, lastmods.length)
            assertEquals("2026-12-03", lastmods.item(0).textContent)

            val freqs = doc.getElementsByTagNameNS(ns, "changefreq")
            assertEquals(2, freqs.length)
            assertEquals("weekly", freqs.item(0).textContent)

            val priorities = doc.getElementsByTagNameNS(ns, "priority")
            assertEquals(2, priorities.length)
            assertEquals("0.8", priorities.item(0).textContent)
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun omitsRobotsTxtWhenRobotsConfigIsNull() {
        val outputDir = Files.createTempDirectory("semantic-site-no-robots-")
        try {
            val result = SemanticSiteGenerator.generate(twoRouteSpec(robots = null), outputDir)
            assertNull(result.robots)
            assertFalse(Files.exists(outputDir.resolve("robots.txt")))
            assertTrue(Files.isRegularFile(assertNotNull(result.sitemap)))
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun rejectsDuplicateUrlsBetweenRoutesAndExtraSitemapEntries() {
        val outputDir = Files.createTempDirectory("semantic-site-dup-")
        try {
            val spec = SemanticSiteSpec(
                baseUrl = "https://example.com",
                routes = listOf(
                    SemanticRoute(path = "/about", metadata = PageMetadata(title = "About")) {
                        BasicText("About", Modifier.htmlSemantic(HtmlTag.H1))
                    },
                ),
                sitemap = SitemapOptions(
                    entries = listOf(SitemapEntry(path = "/about")),
                ),
            )
            assertFailsWith<IllegalArgumentException> {
                SemanticSiteGenerator.generate(spec, outputDir)
            }
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun generatingTwiceIntoTwoDirectoriesProducesIdenticalBytes() {
        val firstDir = Files.createTempDirectory("semantic-site-det-1-")
        val secondDir = Files.createTempDirectory("semantic-site-det-2-")
        try {
            val spec = twoRouteSpec(
                robots = RobotsTxtConfig(
                    rules = listOf(RobotsRule(allow = listOf("/"), disallow = listOf("/admin"))),
                ),
            )
            val first = SemanticSiteGenerator.generate(spec, firstDir)
            val second = SemanticSiteGenerator.generate(spec, secondDir)

            val firstFiles = first.pages + listOfNotNull(first.sitemap, first.robots)
            val secondFiles = second.pages + listOfNotNull(second.sitemap, second.robots)
            assertEquals(firstFiles.size, secondFiles.size)

            for (i in firstFiles.indices) {
                assertContentEquals(
                    Files.readAllBytes(firstFiles[i]),
                    Files.readAllBytes(secondFiles[i]),
                    "Byte mismatch for file ${firstFiles[i].fileName}",
                )
            }
        } finally {
            firstDir.toFile().deleteRecursively()
            secondDir.toFile().deleteRecursively()
        }
    }
}
