package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SitemapGeneratorTest {
    @Test
    fun generatesByteExactSitemapForRootAndNestedPaths() {
        val xml = SitemapGenerator.generate(
            baseUrl = "https://example.com/",
            entries = listOf(
                SitemapEntry(
                    path = "/",
                    lastModified = "2026-12-03",
                    changeFrequency = SitemapChangeFrequency.Weekly,
                    priority = 1.0,
                ),
                SitemapEntry(
                    path = "/about",
                    lastModified = "2026-12-03T14:30:00Z",
                    changeFrequency = SitemapChangeFrequency.Monthly,
                    priority = 0.8,
                ),
                SitemapEntry(
                    path = "/guides/intro/",
                ),
            ),
        )

        val expected = """
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
              <url>
                <loc>https://example.com/</loc>
                <lastmod>2026-12-03</lastmod>
                <changefreq>weekly</changefreq>
                <priority>1.0</priority>
              </url>
              <url>
                <loc>https://example.com/about</loc>
                <lastmod>2026-12-03T14:30:00Z</lastmod>
                <changefreq>monthly</changefreq>
                <priority>0.8</priority>
              </url>
              <url>
                <loc>https://example.com/guides/intro/</loc>
              </url>
            </urlset>
        """.trimIndent() + "\n"

        assertEquals(expected, xml)
    }

    @Test
    fun generatesValidEmptyUrlsetWhenEntriesAreEmpty() {
        val xml = SitemapGenerator.generate("https://example.com", emptyList())
        val expected = """
            <?xml version="1.0" encoding="UTF-8"?>
            <urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">
            </urlset>
        """.trimIndent() + "\n"

        assertEquals(expected, xml)
    }

    @Test
    fun absoluteUrlNormalizesTrailingSlashesAndJoinsWithOneSlash() {
        assertEquals("https://example.com/", SitemapGenerator.absoluteUrl("https://example.com", "/"))
        assertEquals("https://example.com/", SitemapGenerator.absoluteUrl("https://example.com///", "/"))
        assertEquals("https://example.com/about", SitemapGenerator.absoluteUrl("https://example.com/", "/about"))
        assertEquals(
            "http://localhost:8080/docs/guide",
            SitemapGenerator.absoluteUrl("http://localhost:8080/docs/", "/guide"),
        )
    }

    @Test
    fun escapesXmlSpecialCharactersInLoc() {
        val xml = SitemapGenerator.generate(
            baseUrl = "https://example.com",
            entries = listOf(
                SitemapEntry(path = """/search?a=1&b='two'&c="three"&d=<x>"""),
            ),
        )

        assertTrue(
            xml.contains(
                "<loc>https://example.com/search?a=1&amp;b=&apos;two&apos;&amp;c=&quot;three&quot;&amp;d=&lt;x&gt;</loc>",
            ),
            "Unexpected XML: $xml",
        )
    }

    @Test
    fun formatsPriorityToOneDecimalHalfUpWithoutLocale() {
        val xml = SitemapGenerator.generate(
            baseUrl = "https://example.com",
            entries = listOf(
                SitemapEntry(path = "/zero", priority = 0.0),
                SitemapEntry(path = "/half-up", priority = 0.85),
                SitemapEntry(path = "/round-down", priority = 0.24),
                SitemapEntry(path = "/one", priority = 1.0),
            ),
        )

        assertTrue(xml.contains("<priority>0.0</priority>"))
        assertTrue(xml.contains("<priority>0.9</priority>"))
        assertTrue(xml.contains("<priority>0.2</priority>"))
        assertTrue(xml.contains("<priority>1.0</priority>"))
    }

    @Test
    fun acceptsIso8601DatesAndDateTimesWithOffsets() {
        val xml = SitemapGenerator.generate(
            baseUrl = "https://example.com",
            entries = listOf(
                SitemapEntry(path = "/date", lastModified = "2024-02-29"),
                SitemapEntry(path = "/offset", lastModified = "2026-12-03T23:30:45.123+09:00"),
                SitemapEntry(path = "/minutes", lastModified = "2026-12-03T09:00-05:00"),
            ),
        )

        assertTrue(xml.contains("<lastmod>2024-02-29</lastmod>"))
        assertTrue(xml.contains("<lastmod>2026-12-03T23:30:45.123+09:00</lastmod>"))
        assertTrue(xml.contains("<lastmod>2026-12-03T09:00-05:00</lastmod>"))
    }

    @Test
    fun rejectsDuplicateAbsoluteUrls() {
        val error = assertFailsWith<IllegalArgumentException> {
            SitemapGenerator.generate(
                baseUrl = "https://example.com",
                entries = listOf(
                    SitemapEntry(path = "/about"),
                    SitemapEntry(path = "/about"),
                ),
            )
        }
        assertTrue(error.message.orEmpty().contains("https://example.com/about"))
    }

    @Test
    fun rejectsInvalidBaseUrls() {
        val invalid = listOf(
            "",
            "   ",
            "example.com",
            "ftp://example.com",
            "javascript:alert(1)",
            "https://",
            "https:///path",
            "https://example.com?q=1",
            "https://example.com#frag",
            "https://example.com/with space",
            "https://user@example.com",
        )
        for (candidate in invalid) {
            assertFailsWith<IllegalArgumentException>("Expected baseUrl '$candidate' to fail") {
                SitemapGenerator.absoluteUrl(candidate, "/")
            }
        }
    }

    @Test
    fun rejectsInvalidPathsPrioritiesAndLastModifiedValues() {
        val invalidPaths = listOf(
            "about",
            "//evil.com",
            "/./about",
            "/../secret",
            "/a/..",
            "/with space",
            "/with\nnewline",
        )
        for (path in invalidPaths) {
            assertFailsWith<IllegalArgumentException>("Expected path '$path' to fail") {
                SitemapEntry(path = path)
            }
        }

        val invalidPriorities = listOf(-0.1, 1.1, Double.NaN, Double.POSITIVE_INFINITY)
        for (priority in invalidPriorities) {
            assertFailsWith<IllegalArgumentException>("Expected priority $priority to fail") {
                SitemapEntry(path = "/", priority = priority)
            }
        }

        val invalidDates = listOf(
            "2026/12/03",
            "2026-13-01",
            "2025-02-29",
            "2026-12-03 10:00:00",
            "2026-12-03T25:00:00Z",
            "2026-12-03T10:00:00",
            "not-a-date",
        )
        for (date in invalidDates) {
            assertFailsWith<IllegalArgumentException>("Expected lastModified '$date' to fail") {
                SitemapEntry(path = "/", lastModified = date)
            }
        }
    }
}
