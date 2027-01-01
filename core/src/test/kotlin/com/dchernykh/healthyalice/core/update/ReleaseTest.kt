package com.dchernykh.healthyalice.core.update

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ReleaseTest {
    private fun body(
        tag: String = "v57",
        vararg files: String = arrayOf("healthy-alice-mobile.apk", "healthy-alice-wear.apk", "mobile-mapping.txt"),
    ): String {
        val assets =
            files.withIndex().joinToString { (index, name) ->
                """{"name":"$name","url":"https://api.github.com/assets/$index","browser_download_url":"x"}"""
            }
        return """{"tag_name":"$tag","draft":false,"assets":[$assets]}"""
    }

    @Test
    fun aReleaseNamesItsVersionAndBothApps() {
        val release = Release.parse(body())

        assertEquals(Release(57, "https://api.github.com/assets/0", "https://api.github.com/assets/1"), release)
    }

    @Test
    fun aReleaseThatIsNotOursToInstallIsNone() {
        assertNull(Release.parse(body(tag = "v1.2.3")))
        assertNull(Release.parse(body(tag = "nightly")))
        assertNull(Release.parse(body(files = arrayOf("healthy-alice-mobile.apk"))), "the watch would be left behind")
        assertNull(Release.parse("""{"message":"Not Found"}"""))
        assertNull(Release.parse("<html>"))
    }
}
