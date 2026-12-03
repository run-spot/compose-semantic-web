package run.thespot.semantic.sample

import kotlin.test.Test
import kotlin.test.assertEquals

class SampleSiteLinksTest {
    @Test
    fun hrefAppendsTrailingSlashToTheSiteBasePath() {
        assertEquals("${SampleSiteConfig.BASE_PATH}/", SampleSiteLinks.href("/"))
        assertEquals("${SampleSiteConfig.BASE_PATH}/about/", SampleSiteLinks.href("/about"))
        assertEquals("${SampleSiteConfig.BASE_PATH}/guides/", SampleSiteLinks.href("/guides/"))
    }

    @Test
    fun routePathStripsTheSiteBasePath() {
        assertEquals("/", SampleSiteLinks.routePath("${SampleSiteConfig.BASE_PATH}/"))
        assertEquals("/about", SampleSiteLinks.routePath("${SampleSiteConfig.BASE_PATH}/about/"))
        assertEquals("/guides", SampleSiteLinks.routePath("${SampleSiteConfig.BASE_PATH}/guides"))
        assertEquals("/about", SampleSiteLinks.routePath("/about"))
        assertEquals("/", SampleSiteLinks.routePath(""))
    }
}
