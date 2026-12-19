package io.github.himanshujain112.skytaps.control

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.Display
import androidx.core.graphics.scale
import io.github.himanshujain112.skytaps.chat.UserNotice
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Optional, in-memory images. Nothing is captured until an explicitly enabled voice session connects. */
internal fun PhoneService.frames(): Flow<String> = flow {
    var last: String? = null
    while (currentCoroutineContext().isActive) {
        val jpeg = withContext(Dispatchers.Main.immediate) {
            try {
                val before = readScreen()
                if (!before.allowImage || visualPlanning || privateInteraction) return@withContext null
                val shot = capture(before.view.window) ?: return@withContext null
                val encoded = shot.hardwareBuffer.use { withContext(Dispatchers.Default) { shot.encode() } }
                val after = readScreen()
                encoded.takeIf { !privateInteraction && after.allowImage && before.view == after.view }
            } catch (_: UserNotice) {
                null // Locked, private, inaccessible or protected.
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null // A window can disappear during capture or rotation.
            }
        }
        if (jpeg != null && jpeg != last) emit(jpeg)
        last = jpeg
        delay(1100)
    }
}

internal data class VisualFrame(val jpeg: String, val viewport: Box)

internal suspend fun PhoneService.visualFrame(screen: Screen): VisualFrame? {
    val before = readScreen()
    if (privateInteraction || !before.allowImage || before.view != screen) return null
    val shot = capture(screen.window) ?: return null
    val frame = shot.hardwareBuffer.use { buffer ->
        val viewport = if (Build.VERSION.SDK_INT >= 34) {
            val rect = Rect()
            windows.firstOrNull { it.id == screen.window }?.getBoundsInScreen(rect) ?: return null
            if (rect.width() != buffer.width || rect.height() != buffer.height) return null
            Box(rect.left, rect.top, rect.right, rect.bottom)
        } else Box(0, 0, buffer.width, buffer.height)
        val data = withContext(Dispatchers.Default) { shot.encode() } ?: return null
        VisualFrame(data, viewport)
    }
    val after = readScreen()
    return frame.takeIf { !privateInteraction && after.allowImage && after.view == screen }
}

private suspend fun PhoneService.capture(window: Int): AccessibilityService.ScreenshotResult? =
    suspendCancellableCoroutine { continuation ->
        val listener = object : AccessibilityService.TakeScreenshotCallback {
            override fun onSuccess(result: AccessibilityService.ScreenshotResult) {
                continuation.resume(result) { _, value, _ -> value.hardwareBuffer.close() }
            }
            override fun onFailure(errorCode: Int) = continuation.resume(null)
        }
        if (Build.VERSION.SDK_INT >= 34) takeScreenshotOfWindow(window, mainExecutor, listener)
        else takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, listener)
    }

private fun AccessibilityService.ScreenshotResult.encode(): String? {
    val hardware = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace) ?: return null
    try {
        val scale = minOf(1f, 900f / maxOf(hardware.width, hardware.height))
        val image = hardware.scale((hardware.width * scale).roundToInt().coerceAtLeast(1),
            (hardware.height * scale).roundToInt().coerceAtLeast(1), true)
        try {
            val out = ByteArrayOutputStream()
            if (!image.compress(Bitmap.CompressFormat.JPEG, 58, out) || out.size() > 440_000) return null
            return Base64.getEncoder().encodeToString(out.toByteArray())
        } finally {
            if (image !== hardware) image.recycle()
        }
    } finally {
        hardware.recycle()
    }
}
