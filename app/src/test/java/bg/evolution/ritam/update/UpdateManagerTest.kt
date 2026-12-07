package bg.evolution.ritam.update

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    /** The answer GitHub gave for this app's releases (v1.1.0 to v1.3.0), trimmed to what is read. */
    private fun realReleases() = javaClass.classLoader!!.getResource("github-releases.json")!!.readText()

    @Test fun findsTheNewestRealRelease() {
        val r = UpdateManager.newest(realReleases(), "v")!!
        assertEquals("1.3.0", r.version)
        assertEquals(3_126_906L, r.apkSize)
        assertEquals("https://github.com/evolutiondevil-coder/WorkOutTimeApp/releases/download/v1.3.0/Ritam-1.3.0.apk", r.apkUrl)
        assertTrue(UpdateManager.isNewer(r.version, "1.2.0"))
        assertFalse(UpdateManager.isNewer(r.version, "1.3.0"))
        assertFalse(UpdateManager.isNewer(r.version, "1.10.0"))
    }

    @Test fun theReleasePageGivesTheVersionWhenTheApiRefuses() {
        val r = UpdateManager.releaseFromLatestPage("https://github.com/o/r/releases/tag/v1.4.0", "o/r", "v")!!
        assertEquals("1.4.0", r.version)
        assertEquals("https://github.com/o/r/releases/download/v1.4.0/Ritam-1.4.0.apk", r.apkUrl)
        assertEquals(0L, r.apkSize)
        // Without a release, ".../releases/latest" leads back to the list of releases.
        assertNull(UpdateManager.releaseFromLatestPage("https://github.com/o/r/releases", "o/r", "v"))
        assertNull(UpdateManager.releaseFromLatestPage("https://github.com/o/r/releases/tag/nightly", "o/r", "v"))
    }

    @Test fun highlightsOfTheRealReleaseNotes() {
        val r = UpdateManager.newest(realReleases(), "v")!!
        val points = UpdateManager.highlights(r.notes)
        assertEquals(4, points.size)
        assertEquals("Четири гласа", points[0].first)
        assertEquals("Мария и Елена (женски), Петър и Георги (мъжки).", points[0].second)
        assertEquals("Ново лого", points[1].first)
        // The installation steps are not "what's new".
        assertTrue(points.none { it.second.contains("adb") || it.second.contains("изтеглете") })
    }

    @Test fun highlightsWithoutTitles() {
        val notes = """
            **Ритъм 1.0.1**: поправки.

            - Поправка: гласът не спираше след края. Сега спира.
            - По-бърз старт

            **Инсталиране**
            - Телефон: изтеглете файла.
        """.trimIndent()
        val points = UpdateManager.highlights(notes)
        assertEquals(listOf<Pair<String?, String>>(null to "Поправка: гласът не спираше след края.", null to "По-бърз старт"), points)
    }
}
