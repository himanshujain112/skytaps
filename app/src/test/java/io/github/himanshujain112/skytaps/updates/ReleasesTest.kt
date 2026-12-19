package io.github.himanshujain112.skytaps.updates

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReleasesTest {
    private fun release(tag: String) = JSONObject("""{"draft":false,"prerelease":false,"tag_name":"$tag",
        "assets":[{"name":"Skytaps-$tag.apk","state":"uploaded","size":454}]}""")

    @Test fun stableUpdatesCompareNumericVersionsAndStayOnTheProject() {
        val result = releaseStatus("0.9.8", release("v0.10.1").put("html_url", "https://invalid.example"))
        assertEquals("https://github.com/himanshujain112/skytaps/releases/tag/v0.10.1", (result as UpdateResult.Available).url)
        assertEquals(UpdateResult.Current, releaseStatus("2.0.0", release("v1.9.9")))
        assertEquals(UpdateResult.Current, releaseStatus("1.2.0", release("v1.2.0")))
        assertTrue(releaseStatus("1.2.0-dev.4", release("v1.2.0")) is UpdateResult.Available)
        assertEquals(UpdateResult.Failed, releaseStatus("custom", release("v1.2.0")))
    }

    @Test fun unpublishedIncompleteOrInvalidReleasesAreIgnored() {
        val tag = "v1.2.0"
        for (next in listOf(release(tag).put("draft", true), release(tag).put("prerelease", true),
            release(tag).put("assets", false), release("v2.0.1-beta"), release("v1.2.0/../link"))) {
            assertEquals(UpdateResult.NoRelease, releaseStatus("0.1.0", next))
        }
    }

    @Test fun cachedUpdateDisappearsAfterInstallingAndNeverAcceptsAnArbitraryLink() {
        assertEquals(UpdateResult.Available("v1.2.0"), compareRelease("1.1.9", "v1.2.0"))
        assertEquals(UpdateResult.Current, compareRelease("1.2.0", "v1.2.0"))
        assertEquals(UpdateResult.Current, compareRelease("1.2.1", "v1.2.0"))
        assertEquals(UpdateResult.NoRelease, compareRelease("1.1.9", "v2.0.0/../other"))
    }

    @Test fun autoChecksAreLimitedToOnePerDayAndRecoverFromClockChanges() {
        assertFalse(dueForCheck(86_399_999L, 1))
        assertTrue(dueForCheck(86_400_001L, 1))
        assertTrue(dueForCheck(10, 0))
        assertTrue(dueForCheck(1000, 2000))
    }
}
