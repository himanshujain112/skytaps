package io.github.himanshujain112.skytaps.control

import org.junit.Assert.*
import org.junit.Test

class PhotoSessionTest {
    @Test fun expiresWithoutExtendingOnLookup() {
        var now = 100L
        val recent = RecentPhoto<String> { now }
        recent.remember("one")
        now += 119_999
        assertEquals("one", recent.get())
        now++
        assertNull(recent.get())
    }

    @Test fun cancellationAndSessionEndCannotRestoreAnOlderPhoto() {
        val recent = RecentPhoto<String> { 0L }
        recent.remember("one")
        recent.clear()
        assertNull(recent.get())
        recent.remember("two")
        assertEquals("two", recent.get())
        recent.clear()
        assertNull(recent.get())
    }

    @Test fun sameRowWithNewVersionOrSameSizeEditDoesNotMatch() {
        val metadata = mapOf("name" to "one.jpg", "size" to "100", "generation" to "7")
        val photo = PhotoIdentity(metadata, "original")
        assertNotEquals(photo, photo.copy(digest = "edited"))
        assertNotEquals(photo, photo.copy(metadata = metadata + ("generation" to "8")))
        assertNotEquals(photo, photo.copy(metadata = metadata + ("name" to "two.jpg")))
    }

    @Test fun onlyTheCamerasPairedRetakeAndSaveControlsCanAcceptACapture() {
        val cam = "com.android.camera2"
        val done = "$cam:id/btn_done"
        val retry = "$cam:id/btn_retake"
        assertTrue(isCaptureReview(cam, done, retry, "Review done"))
        assertFalse(isCaptureReview(cam, done, retry, "Allow"))
        assertFalse(isCaptureReview(cam, done, "", "OK"))
        assertFalse(isCaptureReview(cam, "$cam:id/confirm_button", retry, "Done"))
        assertFalse(isCaptureReview("other", done, retry, "Use photo"))
    }

    @Test fun acceptsOnlyExactShutterLabelsOrCameraScopedIds() {
        val camera = "com.example.camera"
        val id = "$camera:id/shutter_button"
        assertTrue(isPhotoShutter(camera, id, null, null))
        assertTrue(isPhotoShutter(camera, null, " Take photo ", null))
        assertFalse(isPhotoShutter(camera, "other:id/shutter_button", null, null))
        assertFalse(isPhotoShutter(camera, "$id-settings", null, null))
        assertFalse(isPhotoShutter(camera, id, "Start video", null))
        assertFalse(isPhotoShutter(camera, id, "Take picture", "Allow"))
        assertFalse(isPhotoShutter(camera, null, "Retake photo", null))
        assertFalse(isPhotoShutter(camera, null, "OK", null))
    }
}
