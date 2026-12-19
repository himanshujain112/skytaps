package io.github.himanshujain112.skytaps.control

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class DeviceCommandsTest {
    @Test fun screenshotAndCameraUseDifferentExplicitActions() {
        for (phrase in listOf("take a screenshot", "Hey Nimbus, take a screen shot.", "capture my screen",
            "can you take a screenshot of this screen", "screenshot")) {
            assertEquals(phrase, listOf(Step(Kind.SCREENSHOT)), localSequence(phrase))
        }
        for (phrase in listOf("click a photo in camera", "Open Camera and click a picture",
            "click a photo in the camera app", "take a photo with my camera")) {
            assertEquals(phrase, listOf(Step(Kind.CAPTURE)), localSequence(phrase))
        }
        for (phrase in listOf("please don't take a screenshot", "send my screenshot", "type take a screenshot",
            "search for click a photo in camera", "what is a screenshot", "show my screenshots"))
            assertNull(phrase, deviceCommand(phrase))
    }

    @Test fun pulldownIsDifferentFromScrolling() {
        for (phrase in listOf("slide the status bar", "Pull down the status bar.", "Swipe down from the top",
            "Hey Nimbus, please open notifications", "Can you slide down my notification panel?")) {
            assertTrue(phrase, isActionRequest(phrase))
            assertEquals(phrase, Kind.NOTIFICATIONS, localSequence(phrase)?.single()?.kind)
        }
        assertEquals(Kind.UP, localCommand("swipe down")?.kind)
        assertEquals(Kind.QUICK_SETTINGS, localCommand("Open quick settings")?.kind)
        assertEquals(Kind.CLOSE_SHADE, localCommand("Close the notification shade")?.kind)
        assertNull(deviceCommand("read my notifications"))
        assertNull(deviceCommand("open notifications and tap delete"))
        assertNull(deviceCommand("what is a status bar"))
    }

    @Test fun onlyAnExpandedSystemPanelCountsAsEvidence() {
        val full = Box(0, 0, 720, 1500)
        val ui = "com.android.systemui"
        assertTrue(looksLikeShade(ui, true, true, full, 720, 1500))
        assertFalse(looksLikeShade(ui, true, true, full.copy(bottom = 75), 720, 1500))
        assertFalse(looksLikeShade(ui, true, false, full, 720, 1500))
        assertFalse(looksLikeShade(ui, false, true, full, 720, 1500))
        assertFalse(looksLikeShade("another.app", true, true, full, 720, 1500))
    }

    @Test fun aCaptureAndDeleteRequestIsOneBoundedOperation() {
        for (phrase in listOf("open camera take photo and then delete it", "open the camera, take a picture, then delete it.",
            "Please take a photo and delete the photo", "Open camera and take a photo and then remove it")) {
            assertEquals(phrase, listOf(Step(Kind.CAPTURE, text = "delete")), localSequence(phrase))
        }
        assertEquals(Step(Kind.CAPTURE), localCommand("take a picture"))
        assertEquals(Kind.DELETE_CAPTURE, localCommand("delete it")?.kind)
        assertEquals(Kind.OPEN, localCommand("open camera")?.kind)
        for (unsafe in listOf("type take a photo", "search for delete it", "delete all photos", "delete the oldest image",
            "take a photo then delete everything", "don't take a picture", "can you explain how to take a photograph")) {
            assertNull(unsafe, deviceCommand(unsafe))
        }
    }

    @Test fun carryOnlyBoundedActionHistoryAcrossAppsAndObservationRefreshes() {
        var now = 1L
        val memory = Conversation { now }
        val screen = Screen("app", 2, listOf(
            Item("Shutter", true, false, false, "0 1 2 3", "button"),
            Item("private value", true, true, false, "3 4 5 6", "field", fieldValue = "sensitive")))
        memory.remember("app", Step(Kind.TAP, 0), screen)
        memory.remember("app", Step(Kind.TYPE, 1, "do not keep"), screen)
        memory.remember("app", Step(Kind.TAP, 1), screen)
        memory.remember("app", Step(Kind.CAPTURE))
        val history = memory.history("another.app")
        assertEquals(listOf("TAP Shutter", "TYPE", "TAP", "CAPTURE"), history)
        val turn = PhoneTurn { now }
        turn.begin()
        val fresh = JSONObject(turn.refresh(screen, turn.epoch, history)).getJSONArray("recentActions")
        assertEquals("CAPTURE", fresh.getString(3))
        repeat(8) { memory.remember("another.app", Step(Kind.DOWN)) }
        assertEquals(6, memory.history("another.app").size)
        now += 130_000
        assertTrue(memory.history("another.app").isEmpty())
    }
}
