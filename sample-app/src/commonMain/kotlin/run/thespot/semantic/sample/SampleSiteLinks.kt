package run.thespot.semantic.sample

/**
 * Helpers keeping the sample's URLs correct when it is served from a sub-path such as
 * `https://run-spot.github.io/compose-semantic-web/`.
 *
 * [SampleSiteConfig.BASE_PATH] is empty for a host-root deployment, so both helpers degrade to
 * plain `/about`-style paths there.
 */
internal object SampleSiteLinks {
    /** Site URL of [routePath] (`/` and `/about` become `<basePath>/` and `<basePath>/about/`). */
    fun href(routePath: String): String {
        val normalized = if (routePath == "/") "" else routePath.trimEnd('/')
        return "${SampleSiteConfig.BASE_PATH}$normalized/"
    }

    /** Strips [SampleSiteConfig.BASE_PATH] from a browser path and returns the app route (`/about`). */
    fun routePath(locationPath: String): String {
        var path = locationPath
        val basePath = SampleSiteConfig.BASE_PATH
        if (basePath.isNotEmpty() && path.startsWith(basePath)) {
            path = path.removePrefix(basePath)
        }
        if (!path.startsWith("/")) {
            path = "/$path"
        }
        val trimmed = path.trimEnd('/')
        return if (trimmed.isEmpty()) "/" else trimmed
    }
}
