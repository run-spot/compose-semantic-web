package run.thespot.semantic.dom.ssr

import run.thespot.semantic.core.PageMetadata
import run.thespot.semantic.core.SemanticRoute
import run.thespot.semantic.dom.DomHeading
import run.thespot.semantic.dom.DomHtmlRenderOptions
import run.thespot.semantic.dom.DomMain
import run.thespot.semantic.dom.DomText
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TestDomSiteProvider : DomSiteProvider {
    override fun createSite(baseUrl: String): DomSsrSiteSpec = DomSsrSiteSpec(
        baseUrl = baseUrl,
        routes = listOf(
            SemanticRoute(
                path = "/",
                metadata = PageMetadata(title = "DOM Home", description = "DOM-first home"),
                content = {
                    DomMain {
                        DomHeading(1, "DOM Home")
                        DomText("Pure DOM rendering.")
                    }
                },
            ),
        ),
        renderOptions = DomHtmlRenderOptions(rootElementId = "dom-root"),
    )
}

class DomSiteCliTest {
    @Test
    fun generatesSiteFilesFromDomSiteProvider() {
        val tempDir = Files.createTempDirectory("dom-site-cli-test")
        try {
            val outBuf = ByteArrayOutputStream()
            val errBuf = ByteArrayOutputStream()
            val exitCode = DomSiteCli.run(
                args = arrayOf(
                    "--provider", TestDomSiteProvider::class.java.name,
                    "--base-url", "https://example.com",
                    "--output", tempDir.toString(),
                    "--lang", "en",
                    "--script-src", "/sample-app.js",
                ),
                out = PrintStream(outBuf, true, StandardCharsets.UTF_8),
                err = PrintStream(errBuf, true, StandardCharsets.UTF_8),
            )

            assertEquals(0, exitCode, "CLI failed with stderr: ${errBuf.toString(StandardCharsets.UTF_8)}")
            val html = Files.readString(tempDir.resolve("index.html"), StandardCharsets.UTF_8)
            assertTrue(html.contains("""<div id="dom-root">"""))
            assertTrue(html.contains("""<h1 data-cmp-id="c-0-0">DOM Home</h1>"""))
            assertTrue(html.contains("""<script type="module" src="/sample-app.js"></script>"""))
            assertTrue(Files.isRegularFile(tempDir.resolve("sitemap.xml")))
            assertTrue(Files.isRegularFile(tempDir.resolve("robots.txt")))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun failsCleanlyOnMissingRequiredFlags() {
        val errBuf = ByteArrayOutputStream()
        val exitCode = DomSiteCli.run(
            args = arrayOf("--base-url", "https://example.com"),
            err = PrintStream(errBuf, true, StandardCharsets.UTF_8),
        )
        assertEquals(1, exitCode)
        assertTrue(errBuf.toString(StandardCharsets.UTF_8).contains("--provider"))
    }
}
