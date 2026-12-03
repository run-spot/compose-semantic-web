package run.thespot.semantic.ssg.cli

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.Modifier
import run.thespot.semantic.core.HtmlTag
import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.core.SitemapChangeFrequency
import run.thespot.semantic.core.htmlSemantic
import run.thespot.semantic.ssg.HtmlRenderOptions
import run.thespot.semantic.ssg.SemanticSiteProvider
import run.thespot.semantic.ssg.SemanticSiteSpec
import run.thespot.semantic.ssg.SitemapOptions
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestCliSiteProvider : SemanticSiteProvider {
    override fun createSite(baseUrl: String): SemanticSiteSpec = SemanticSiteSpec(
        baseUrl = baseUrl,
        routes = listOf(
            SemanticRoute(
                path = "/",
                metadata = PageMetadata(title = "CLI Home"),
            ) {
                Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                    BasicText("CLI Heading", Modifier.htmlSemantic(HtmlTag.H1))
                }
            },
            SemanticRoute(
                path = "/docs",
                metadata = PageMetadata(title = "CLI Docs"),
            ) {
                Column(Modifier.htmlSemantic(HtmlTag.Main)) {
                    BasicText("Docs Heading", Modifier.htmlSemantic(HtmlTag.H1))
                }
            },
        ),
        renderOptions = HtmlRenderOptions(lang = "en", scriptSrc = "/original.js"),
        sitemap = SitemapOptions(
            lastModified = "2026-12-03",
            changeFrequency = SitemapChangeFrequency.Monthly,
        ),
    )
}

class NotASiteProvider

class SemanticSiteCliTest {
    @Test
    fun generatesSiteAndOverridesRenderOptionsFromCliFlags() {
        val outputDir = Files.createTempDirectory("semantic-cli-test-")
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        try {
            val exitCode = SemanticSiteCli.run(
                args = arrayOf(
                    "--provider", TestCliSiteProvider::class.java.name,
                    "--base-url", "https://cli.example.com",
                    "--output", outputDir.toAbsolutePath().toString(),
                    "--lang", "fr",
                    "--script-src", "/bundle.js",
                    "--root-element-id", "custom-root",
                ),
                out = PrintStream(stdout, true, StandardCharsets.UTF_8),
                err = PrintStream(stderr, true, StandardCharsets.UTF_8),
            )

            assertEquals(0, exitCode, "stderr: ${stderr.toString(StandardCharsets.UTF_8)}")
            assertEquals("", stderr.toString(StandardCharsets.UTF_8))

            val lines = stdout.toString(StandardCharsets.UTF_8).trim().lines()
            assertEquals(
                listOf("index.html", "docs/index.html", "sitemap.xml", "robots.txt"),
                lines,
            )

            val homeHtml = Files.readString(outputDir.resolve("index.html"), StandardCharsets.UTF_8)
            assertTrue(homeHtml.contains("""<html lang="fr">"""))
            assertTrue(homeHtml.contains("""<div id="custom-root">"""))
            assertTrue(homeHtml.contains("""<script type="module" src="/bundle.js"></script>"""))
            assertTrue(homeHtml.contains("""<link rel="canonical" href="https://cli.example.com/">"""))
            assertTrue(Files.isRegularFile(outputDir.resolve("docs/index.html")))
            assertTrue(Files.isRegularFile(outputDir.resolve("sitemap.xml")))
            assertTrue(Files.isRegularFile(outputDir.resolve("robots.txt")))
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun returnsExitCodeOneWithMessageForUnknownFlagOrMissingRequiredFlag() {
        val out = ByteArrayOutputStream()
        val err = ByteArrayOutputStream()
        val codeUnknown = SemanticSiteCli.run(
            args = arrayOf("--unknown", "value"),
            out = PrintStream(out, true, StandardCharsets.UTF_8),
            err = PrintStream(err, true, StandardCharsets.UTF_8),
        )
        assertEquals(1, codeUnknown)
        assertTrue(err.toString(StandardCharsets.UTF_8).contains("Unknown flag '--unknown'"))

        val errMissing = ByteArrayOutputStream()
        val codeMissing = SemanticSiteCli.run(
            args = arrayOf("--provider", TestCliSiteProvider::class.java.name),
            out = PrintStream(ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
            err = PrintStream(errMissing, true, StandardCharsets.UTF_8),
        )
        assertEquals(1, codeMissing)
        assertTrue(errMissing.toString(StandardCharsets.UTF_8).contains("--base-url"))
    }

    @Test
    fun returnsExitCodeOneForMissingOrInvalidProviderClass() {
        val outputDir = Files.createTempDirectory("semantic-cli-bad-provider-")
        try {
            val errMissing = ByteArrayOutputStream()
            val codeMissing = SemanticSiteCli.run(
                args = arrayOf(
                    "--provider", "run.thespot.DoesNotExist",
                    "--base-url", "https://cli.example.com",
                    "--output", outputDir.toAbsolutePath().toString(),
                ),
                out = PrintStream(ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                err = PrintStream(errMissing, true, StandardCharsets.UTF_8),
            )
            assertEquals(1, codeMissing)
            assertTrue(errMissing.toString(StandardCharsets.UTF_8).contains("run.thespot.DoesNotExist"))

            val errWrongType = ByteArrayOutputStream()
            val codeWrongType = SemanticSiteCli.run(
                args = arrayOf(
                    "--provider", NotASiteProvider::class.java.name,
                    "--base-url", "https://cli.example.com",
                    "--output", outputDir.toAbsolutePath().toString(),
                ),
                out = PrintStream(ByteArrayOutputStream(), true, StandardCharsets.UTF_8),
                err = PrintStream(errWrongType, true, StandardCharsets.UTF_8),
            )
            assertEquals(1, codeWrongType)
            assertTrue(errWrongType.toString(StandardCharsets.UTF_8).contains("SemanticSiteProvider"))
        } finally {
            outputDir.toFile().deleteRecursively()
        }
    }
}
