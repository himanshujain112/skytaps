package io.github.himanshujain112.skytaps.control

import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.MediaStore
import androidx.core.content.FileProvider
import io.github.himanshujain112.skytaps.chat.UserNotice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

private const val CAPTURE = 1
private const val GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

// Main thread only. A recreated process cannot resume an old request or accept its result.
private class Request(val token: String, val camera: Intent, val guard: () -> Unit) {
    var host: PhotoCaptureActivity? = null
    val started = CompletableDeferred<Unit>()
    val result = CompletableDeferred<Boolean>()
}

private var pending: Request? = null

class PhotoCaptureActivity : Activity() {
    private var request: Request? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val current = pending?.takeIf { it.token == intent.getStringExtra("token") }
        if (current == null || current.result.isCompleted || current.host != null) {
            finish()
            return
        }
        request = current
        current.host = this
        if (current.started.isCompleted) return // Configuration change while the camera is open.
        try {
            current.guard()
            startActivityForResult(current.camera, CAPTURE)
            current.started.complete(Unit)
        } catch (error: Exception) {
            current.started.completeExceptionally(error)
            finish()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CAPTURE) return
        // Never follow a URI or thumbnail supplied by the returning app.
        request?.result?.complete(resultCode == RESULT_OK)
        finish()
    }

    override fun onDestroy() {
        request?.let {
            if (it.host === this) {
                it.host = null
                if (!isChangingConfigurations) it.result.complete(false)
            }
        }
        super.onDestroy()
    }
}

/** If the user is already composing a shot, keep the current camera, lens and framing. */
internal suspend fun PhoneService.pressActiveCameraShutter(guard: () -> Unit): Boolean {
    val root = rootInActiveWindow ?: return false
    val app = root.packageName?.toString() ?: return false
    val systemCamera = packageManager.queryIntentActivities(Intent(MediaStore.ACTION_IMAGE_CAPTURE),
        PackageManager.MATCH_DEFAULT_ONLY).any {
        it.activityInfo.packageName == app && it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0
    }
    if (!systemCamera) return false
    val shutter = CameraShutter(app, null)
    repeat(12) {
        guard()
        if (rootInActiveWindow?.windowId != root.windowId) throw UserNotice("The camera changed.")
        shutter.tryOnce(this, guard)
        if (shutter.pressed) return true
        delay(150)
    }
    // Never dispatch a second shot when the current camera's UI is ambiguous.
    throw UserNotice("I couldn’t identify a photo shutter. Switch Camera to Photo mode.")
}

internal suspend fun PhoneService.takePhoto(output: File, guard: () -> Unit) {
    if (pending != null) throw UserNotice("The camera is already open.")
    val uri = FileProvider.getUriForFile(this, "$packageName.capture", output)
    val camera = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
        putExtra(MediaStore.EXTRA_OUTPUT, uri)
        clipData = ClipData.newRawUri("Photo", uri)
        addFlags(GRANTS)
    }
    // A resolver or third-party handler can still be used by hand. Never automate it.
    val handler = packageManager.resolveActivity(camera, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
    val systemCamera = handler?.takeIf {
        it.packageName != "android" && it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 &&
            packageManager.queryIntentActivities(camera, PackageManager.MATCH_DEFAULT_ONLY).any { match ->
                match.activityInfo.packageName == it.packageName && match.activityInfo.name == it.name
            }
    }
    if (systemCamera != null) camera.setClassName(systemCamera.packageName, systemCamera.name)
    val current = Request(output.name, camera, guard)
    val shutter = systemCamera?.let { CameraShutter(it.packageName, rootInActiveWindow?.windowId) }
    guard()
    pending = current
    try {
        startActivity(Intent(this, PhotoCaptureActivity::class.java)
            .putExtra("token", current.token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        withTimeoutOrNull(5_000) { current.started.await() }
            ?: throw UserNotice("The camera didn’t open.")
        val success = withTimeoutOrNull(50_000) {
            while (!current.result.isCompleted) {
                guard()
                if (shutter?.pressed == true) shutter.acceptPhoto(this@takePhoto, guard)
                else shutter?.tryOnce(this@takePhoto, guard)
                delay(200)
            }
            current.result.await()
        } ?: throw UserNotice("Camera timed out. No photo was saved by Skytaps.")
        if (!success) throw UserNotice("Photo cancelled.")
    } finally {
        pending = null
        current.host?.let {
            if (!current.result.isCompleted) it.finishActivity(CAPTURE)
            it.finish()
        }
        revokeUriPermission(uri, GRANTS)
    }
}
