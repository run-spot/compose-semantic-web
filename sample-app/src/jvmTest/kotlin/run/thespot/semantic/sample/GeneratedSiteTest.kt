package run.thespot.semantic.sample

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeneratedSiteTest {
    private val siteDir: Path by lazy {
        val configured = System.getProperty("semantic.site.dir")
            ?: error("System property 'semantic.site.dir' must be set by jvmTest")
        Path.of(configured)
    }

    @Test
    fun generatesAllExpectedFiles() {
        val expectedFiles = listOf(
            "index.html",
            "dashboard/index.html",
            "about/index.html",
            "guides/index.html",
            "sitemap.xml",
            "robots.txt",
        )
        for (relative in expectedFiles) {
            val file = siteDir.resolve(relative)
            assertTrue(Files.isRegularFile(file), "Expected generated file at $file")
        }
    }

    @Test
    fun everyPageContainsRequiredSemanticMarkupMetadataAndValidJsonLd() {
        val baseUrl = SampleSiteConfig.BASE_URL
        val pages = listOf(
            Triple("index.html", "$baseUrl/", listOf("WebSite")),
            Triple("dashboard/index.html", "$baseUrl/dashboard/", listOf("WebPage", "BreadcrumbList")),
            Triple("about/index.html", "$baseUrl/about/", listOf("WebPage", "BreadcrumbList")),
            Triple("guides/index.html", "$baseUrl/guides/", listOf("Article", "BreadcrumbList")),
        )

        for ((relativePath, expectedCanonical, expectedJsonLdTypes) in pages) {
            val html = Files.readString(siteDir.resolve(relativePath), StandardCharsets.UTF_8)

            assertTrue(html.contains("<h1"), "$relativePath must contain <h1>")
            assertEquals(1, countOccurrences(html, "<h1"), "$relativePath must contain exactly one <h1>")
            assertTrue(html.contains("<nav"), "$relativePath must contain <nav>")
            assertTrue(html.contains("<main"), "$relativePath must contain <main>")
            assertTrue(html.contains("data-cmp-id=\""), "$relativePath must contain data-cmp-id attributes")
            assertTrue(html.contains("<title>"), "$relativePath must contain <title>")
            assertTrue(html.contains("""<meta property="og:title""""), "$relativePath must contain og:title")
            assertTrue(html.contains("""<meta property="og:type""""), "$relativePath must contain og:type")
            assertTrue(
                html.contains("""<meta property="og:url" content="$expectedCanonical">"""),
                "$relativePath must contain og:url=$expectedCanonical",
            )
            assertTrue(html.contains("""<meta name="twitter:card""""), "$relativePath must contain twitter:card")
            assertTrue(
                html.contains("""<link rel="canonical" href="$expectedCanonical">"""),
                "$relativePath must contain canonical=$expectedCanonical",
            )
            assertTrue(html.contains("""<script type="application/ld+json">"""), "$relativePath must contain ld+json")

            // D6: social cards need an image, and the page needs a real icon link (favicon.ico 404s).
            assertTrue(
                html.contains("""<meta property="og:image" content="${SampleSite.OG_IMAGE_URL}">"""),
                "$relativePath must contain og:image=${SampleSite.OG_IMAGE_URL}",
            )
            assertTrue(
                html.contains("""<meta name="twitter:image" content="${SampleSite.OG_IMAGE_URL}">"""),
                "$relativePath must contain twitter:image",
            )
            for (icon in SampleSite.ICON_LINKS) {
                assertTrue(
                    html.contains("""<link rel="${icon.rel}" href="${icon.href}"""),
                    "$relativePath must link ${icon.rel} -> ${icon.href}",
                )
            }
            // D8: the deployed sample is DOM-First, so the generated document has no canvas mount.
            assertFalse(html.contains("<canvas"), "$relativePath must not contain a <canvas> element")

            val jsonLdBlocks = extractJsonLdBlocks(html)
            assertEquals(
                expectedJsonLdTypes.size,
                jsonLdBlocks.size,
                "$relativePath JSON-LD block count mismatch",
            )
            for ((index, block) in jsonLdBlocks.withIndex()) {
                assertFalse(block.contains("</script"), "$relativePath JSON-LD block must not contain </script")
                assertTrue(JsonValidator.isValid(block), "$relativePath JSON-LD block #$index is invalid JSON: $block")
                assertTrue(
                    block.contains(""""@type":"${expectedJsonLdTypes[index]}""""),
                    "$relativePath JSON-LD block #$index expected @type=${expectedJsonLdTypes[index]}, got: $block",
                )
            }
        }
    }

    @Test
    fun sitemapXmlParsesAndListsAllThreeRoutesWithMetadata() {
        val sitemapFile = siteDir.resolve("sitemap.xml").toFile()
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val doc = factory.newDocumentBuilder().parse(sitemapFile)

        val ns = "http://www.sitemaps.org/schemas/sitemap/0.9"
        val urls = doc.getElementsByTagNameNS(ns, "url")
        assertEquals(4, urls.length)

        val locs = (0 until urls.length).map { doc.getElementsByTagNameNS(ns, "loc").item(it).textContent }
        val baseUrl = SampleSiteConfig.BASE_URL
        assertEquals(
            listOf(
                "$baseUrl/",
                "$baseUrl/dashboard/",
                "$baseUrl/about/",
                "$baseUrl/guides/",
            ),
            locs,
        )

        val lastmods = doc.getElementsByTagNameNS(ns, "lastmod")
        assertEquals(4, lastmods.length)
        assertEquals("2026-12-04", lastmods.item(0).textContent)

        val changefreqs = doc.getElementsByTagNameNS(ns, "changefreq")
        assertEquals(4, changefreqs.length)
        assertEquals("weekly", changefreqs.item(0).textContent)

        val priorities = doc.getElementsByTagNameNS(ns, "priority")
        assertEquals(4, priorities.length)
        assertEquals("0.8", priorities.item(0).textContent)
    }

    @Test
    fun robotsTxtContainsExpectedRulesAndSitemapUrl() {
        val robots = Files.readString(siteDir.resolve("robots.txt"), StandardCharsets.UTF_8)
        assertTrue(robots.contains("User-agent: *"))
        assertTrue(robots.contains("Allow: /"))
        assertTrue(robots.contains("Disallow: /admin"))
        assertTrue(robots.contains("Sitemap: ${SampleSiteConfig.BASE_URL}/sitemap.xml"))
    }

    @Test
    fun navigationLinksAndHydrationScriptResolveUnderTheSitePath() {
        val pages = listOf("index.html", "dashboard/index.html", "about/index.html", "guides/index.html")
        val expectedHrefs = listOf("/", "/dashboard", "/about", "/guides").map(SampleSiteLinks::href)

        for (relativePath in pages) {
            val html = Files.readString(siteDir.resolve(relativePath), StandardCharsets.UTF_8)

            assertTrue(
                html.contains("""<script type="module" src="${SampleSite.SCRIPT_SRC}"></script>"""),
                "$relativePath must load ${SampleSite.SCRIPT_SRC} from the site root",
            )
            for (href in expectedHrefs) {
                assertTrue(
                    html.contains("""<a data-cmp-id=""""),
                    "$relativePath must contain semantic links",
                )
                assertTrue(
                    html.contains("""href="$href""""),
                    "$relativePath must link to $href",
                )
            }
            assertFalse(
                html.contains("""href="/about""""),
                "$relativePath must not emit host-root-relative nav links",
            )
        }
    }

    @Test
    fun montageComponentsEmitInferredFoundationHtmlWithoutExplicitTags() {
        val homeHtml = Files.readString(siteDir.resolve("index.html"), StandardCharsets.UTF_8)
        assertTrue(homeHtml.contains("<button data-cmp-id=\"c-k_site-main-k_home-hero-k_home-counter-btn\""), "Montage WantedButton must be inferred as <button>")
        assertTrue(homeHtml.contains("Increment Count (0)"), "Inferred WantedButton must preserve text label")
        assertTrue(homeHtml.contains("<input data-cmp-id="), "Montage WantedTextField must be inferred as <input>")
        assertTrue(homeHtml.contains("<h2 data-cmp-id="), "Compose heading() must be inferred as <h2>")
        assertTrue(homeHtml.contains("c-k_site-main-k_home-playground-k_chip-montage-kmp"), "Montage WantedChipResource must be inferred as <button>")

        val dashHtml = Files.readString(siteDir.resolve("dashboard/index.html"), StandardCharsets.UTF_8)
        assertTrue(dashHtml.contains("<input data-cmp-id="), "Montage dashboard search field must be inferred as <input>")
        assertTrue(dashHtml.contains("edge-gateway"), "Dashboard deployments must be present in static HTML")
    }

    private fun countOccurrences(haystack: String, needle: String): Int {
        var count = 0
        var startIndex = 0
        while (true) {
            val found = haystack.indexOf(needle, startIndex)
            if (found < 0) return count
            count++
            startIndex = found + needle.length
        }
    }

    private fun extractJsonLdBlocks(html: String): List<String> {
        val openTag = """<script type="application/ld+json">"""
        val closeTag = "</script>"
        val blocks = mutableListOf<String>()
        var index = 0
        while (true) {
            val start = html.indexOf(openTag, index)
            if (start < 0) break
            val contentStart = start + openTag.length
            val end = html.indexOf(closeTag, contentStart)
            assertTrue(end >= 0, "Unclosed ld+json script tag")
            blocks.add(html.substring(contentStart, end))
            index = end + closeTag.length
        }
        return blocks
    }
}

/**
 * Minimal dependency-free RFC 8259 JSON validator used to verify emitted JSON-LD blocks.
 */
private class JsonValidator private constructor(private val input: String) {
    private var pos = 0

    private fun parseValue(): Boolean {
        skipWhitespace()
        if (pos >= input.length) return false
        return when (input[pos]) {
            '{' -> parseObject()
            '[' -> parseArray()
            '"' -> parseString()
            't' -> consumeLiteral("true")
            'f' -> consumeLiteral("false")
            'n' -> consumeLiteral("null")
            '-', in '0'..'9' -> parseNumber()
            else -> false
        }
    }

    private fun parseObject(): Boolean {
        if (!consume('{')) return false
        skipWhitespace()
        if (peek('}')) {
            pos++
            return true
        }
        while (true) {
            skipWhitespace()
            if (!parseString()) return false
            skipWhitespace()
            if (!consume(':')) return false
            if (!parseValue()) return false
            skipWhitespace()
            if (peek('}')) {
                pos++
                return true
            }
            if (!consume(',')) return false
        }
    }

    private fun parseArray(): Boolean {
        if (!consume('[')) return false
        skipWhitespace()
        if (peek(']')) {
            pos++
            return true
        }
        while (true) {
            if (!parseValue()) return false
            skipWhitespace()
            if (peek(']')) {
                pos++
                return true
            }
            if (!consume(',')) return false
        }
    }

    private fun parseString(): Boolean {
        if (!consume('"')) return false
        while (pos < input.length) {
            val ch = input[pos++]
            when {
                ch == '"' -> return true
                ch.code < 0x20 -> return false
                ch == '\\' -> {
                    if (pos >= input.length) return false
                    when (input[pos++]) {
                        '"', '\\', '/', 'b', 'f', 'n', 'r', 't' -> {}
                        'u' -> {
                            if (pos + 4 > input.length) return false
                            repeat(4) {
                                val h = input[pos++]
                                if (h !in '0'..'9' && h !in 'a'..'f' && h !in 'A'..'F') return false
                            }
                        }
                        else -> return false
                    }
                }
            }
        }
        return false
    }

    private fun parseNumber(): Boolean {
        if (peek('-')) pos++
        if (pos >= input.length) return false
        if (input[pos] == '0') {
            pos++
        } else if (input[pos] in '1'..'9') {
            while (pos < input.length && input[pos] in '0'..'9') pos++
        } else {
            return false
        }
        if (peek('.')) {
            pos++
            if (pos >= input.length || input[pos] !in '0'..'9') return false
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        if (peek('e') || peek('E')) {
            pos++
            if (peek('+') || peek('-')) pos++
            if (pos >= input.length || input[pos] !in '0'..'9') return false
            while (pos < input.length && input[pos] in '0'..'9') pos++
        }
        return true
    }

    private fun consumeLiteral(literal: String): Boolean {
        if (!input.startsWith(literal, pos)) return false
        pos += literal.length
        return true
    }

    private fun consume(expected: Char): Boolean {
        if (pos >= input.length || input[pos] != expected) return false
        pos++
        return true
    }

    private fun peek(expected: Char): Boolean = pos < input.length && input[pos] == expected

    private fun skipWhitespace() {
        while (pos < input.length && input[pos] in " \t\r\n") pos++
    }

    companion object {
        fun isValid(json: String): Boolean {
            val validator = JsonValidator(json)
            if (!validator.parseValue()) return false
            validator.skipWhitespace()
            return validator.pos == json.length
        }
    }
}
