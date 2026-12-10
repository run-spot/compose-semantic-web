package run.thespot.semantic.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/**
 * `canonical`, `og:url`, and `sitemap.xml` `<loc>` must name the URL the deployment serves with
 * `200`. Static generation writes `<route>/index.html`, so `/about` is served at `/about/` and the
 * bare `/about` answer is a `301` redirect (M5 defect D1).
 */
class DirectoryIndexUrlTest {
    @Test
    fun appendsTrailingSlashForDirectoryIndexRoutes() {
        assertEquals(
            "https://example.com/about/",
            SitemapGenerator.directoryIndexUrl("https://example.com", "/about"),
        )
        assertEquals(
            "https://example.com/guides/intro/",
            SitemapGenerator.directoryIndexUrl("https://example.com/", "/guides/intro/"),
        )
        assertEquals(
            "https://run-spot.github.io/compose-semantic-web/dashboard/",
            SitemapGenerator.directoryIndexUrl("https://run-spot.github.io/compose-semantic-web/", "/dashboard"),
        )
    }

    @Test
    fun keepsTheRootUrlAndNeverDoublesSlash() {
        assertEquals(
            "https://example.com/",
            SitemapGenerator.directoryIndexUrl("https://example.com", "/"),
        )
        assertEquals(
            "https://example.com/",
            SitemapGenerator.directoryIndexUrl("https://example.com/", "/"),
        )
    }

    @Test
    fun directoryIndexPathNormalizesRoutePaths() {
        assertEquals("/", SitemapGenerator.directoryIndexPath("/"))
        assertEquals("/about/", SitemapGenerator.directoryIndexPath("/about"))
        assertEquals("/about/", SitemapGenerator.directoryIndexPath("/about/"))
        assertEquals("/posts/1/", SitemapGenerator.directoryIndexPath("/posts/1"))
    }

    @Test
    fun leavesQueryAndFragmentPathsUntouched() {
        assertEquals(
            "https://example.com/search/",
            SitemapGenerator.directoryIndexUrl("https://example.com", "/search"),
        )
        assertEquals("/search?a=1", SitemapGenerator.directoryIndexPath("/search?a=1"))
    }

    @Test
    fun rejectsRelativePathsAndInvalidBaseUrls() {
        assertFailsWith<IllegalArgumentException> {
            SitemapGenerator.directoryIndexUrl("https://example.com", "about")
        }
        assertFailsWith<IllegalArgumentException> {
            SitemapGenerator.directoryIndexUrl("example.com", "/about")
        }
        assertFailsWith<IllegalArgumentException> {
            SitemapGenerator.directoryIndexPath("/a/../b")
        }
    }
}
