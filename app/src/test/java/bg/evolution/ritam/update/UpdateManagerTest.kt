package bg.evolution.ritam.update

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateManagerTest {
    @Test fun picksThePhoneApkNotTheWatchApk() {
        val release = JSONObject(
            """
            {"tag_name": "v1.1.0", "draft": false, "prerelease": false, "body": "", "html_url": "https://github.com/x/y/releases/v1.1.0",
             "assets": [
               {"name": "Ritam-Wear-1.1.0.apk", "size": 5, "browser_download_url": "https://github.com/x/y/releases/download/v1.1.0/Ritam-Wear-1.1.0.apk"},
               {"name": "Ritam-1.1.0.apk", "size": 7, "browser_download_url": "https://github.com/x/y/releases/download/v1.1.0/Ritam-1.1.0.apk"}
             ]}
            """.trimIndent(),
        )
        val r = UpdateManager.parseRelease(release, "v")!!
        assertEquals("1.1.0", r.version)
        assertEquals(7L, r.apkSize)
        assertEquals("https://github.com/x/y/releases/download/v1.1.0/Ritam-1.1.0.apk", r.apkUrl)
    }
}
