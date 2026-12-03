package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RobotsTxtGeneratorTest {
    @Test
    fun defaultConfigGeneratesAllowAllUserAgent() {
        assertEquals("User-agent: *\n", RobotsTxtGenerator.generate(RobotsTxtConfig()))
    }

    @Test
    fun generatesByteExactMultiRuleDocumentWithSitemapAndHost() {
        val config = RobotsTxtConfig(
            rules = listOf(
                RobotsRule(
                    userAgent = "*",
                    allow = listOf("/", "/public/"),
                    disallow = listOf("/admin", "/private/"),
                    crawlDelaySeconds = 2,
                ),
                RobotsRule(
                    userAgent = "Googlebot",
                    allow = listOf("/"),
                    crawlDelaySeconds = 0,
                ),
            ),
            sitemapUrl = "https://example.com/sitemap.xml",
            host = "https://example.com",
        )

        val expected = """
            User-agent: *
            Allow: /
            Allow: /public/
            Disallow: /admin
            Disallow: /private/
            Crawl-delay: 2

            User-agent: Googlebot
            Allow: /
            Crawl-delay: 0

            Sitemap: https://example.com/sitemap.xml
            Host: https://example.com
        """.trimIndent() + "\n"

        assertEquals(expected, RobotsTxtGenerator.generate(config))
    }

    @Test
    fun omitsLeadingBlankLineWhenNoRulesPrecedeSitemapOrHost() {
        val config = RobotsTxtConfig(
            rules = emptyList(),
            sitemapUrl = "https://example.com/sitemap.xml",
            host = "example.com",
        )

        val expected = """
            Sitemap: https://example.com/sitemap.xml
            Host: example.com
        """.trimIndent() + "\n"

        assertEquals(expected, RobotsTxtGenerator.generate(config))
    }

    @Test
    fun rejectsInvalidRuleFields() {
        assertFailsWith<IllegalArgumentException> { RobotsRule(userAgent = "") }
        assertFailsWith<IllegalArgumentException> { RobotsRule(userAgent = "   ") }
        assertFailsWith<IllegalArgumentException> { RobotsRule(userAgent = "Bot\nDisallow: /") }
        assertFailsWith<IllegalArgumentException> { RobotsRule(allow = listOf("no-slash")) }
        assertFailsWith<IllegalArgumentException> { RobotsRule(allow = listOf("/bad path")) }
        assertFailsWith<IllegalArgumentException> { RobotsRule(disallow = listOf("/bad\npath")) }
        assertFailsWith<IllegalArgumentException> { RobotsRule(crawlDelaySeconds = -1) }
    }

    @Test
    fun rejectsInvalidSitemapUrlAndHost() {
        assertFailsWith<IllegalArgumentException> {
            RobotsTxtConfig(sitemapUrl = "/sitemap.xml")
        }
        assertFailsWith<IllegalArgumentException> {
            RobotsTxtConfig(sitemapUrl = "ftp://example.com/sitemap.xml")
        }
        assertFailsWith<IllegalArgumentException> {
            RobotsTxtConfig(sitemapUrl = "https://example.com/sitemap.xml\nUser-agent: *")
        }
        assertFailsWith<IllegalArgumentException> {
            RobotsTxtConfig(host = "")
        }
        assertFailsWith<IllegalArgumentException> {
            RobotsTxtConfig(host = "javascript:alert(1)")
        }
        assertFailsWith<IllegalArgumentException> {
            RobotsTxtConfig(host = "https://example.com/subpath")
        }
        assertFailsWith<IllegalArgumentException> {
            RobotsTxtConfig(host = "example.com\nEvil: 1")
        }
    }
}
