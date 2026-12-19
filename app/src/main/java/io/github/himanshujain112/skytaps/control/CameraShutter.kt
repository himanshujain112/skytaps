package io.github.himanshujain112.skytaps.control

import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import io.github.himanshujain112.skytaps.voiceTrace

private val shutterLabels = setOf("shutter", "shutter button", "photo shutter", "take photo", "take a photo",
    "take picture", "take a picture", "capture photo", "capture picture", "take photograph", "click photo")
private val shutterIds = setOf("shutter", "shutter_button", "photo_shutter_button", "camera_shutter_button",
    "shutter_button_photo", "photo_shutter", "camera_shutter", "shutter_button_view")

internal fun isPhotoShutter(camera: String, id: String?, description: String?, text: String?): Boolean {
    val labels = listOfNotNull(description, text).map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    // A shared photo/video shutter ID is insufficient when a mode-specific label contradicts it.
    if (labels.isNotEmpty()) return labels.all { it in shutterLabels }
    return id != null && id.startsWith("$camera:id/") && id.substringAfter(":id/") in shutterIds
}

internal fun isCaptureReview(camera: String, done: String, retake: String, label: String): Boolean {
    if (label.trim().lowercase() !in setOf("review done", "use photo", "save photo", "done", "ok")) return false
    return done == "$camera:id/btn_done" && retake == "$camera:id/btn_retake" ||
        done == "$camera:id/done_button" && retake == "$camera:id/retake_button"
}

/** Only the verified system camera, its first window and its own post-shot review are eligible. */
internal class CameraShutter(private val camera: String, private val previous: Int?) {
    private val deadline = SystemClock.elapsedRealtime() + 10_000
    private var window: Int? = null
    private var done = false
    var pressed = false
        private set
    private var reviewed = false
    private var reviewUntil = 0L

    // Only used for an explicit IMAGE_CAPTURE request, after our own single shutter click.
    fun acceptPhoto(service: PhoneService, guard: () -> Unit) {
        if (!pressed || reviewed || SystemClock.elapsedRealtime() >= reviewUntil) return
        val root = service.rootInActiveWindow ?: return
        if (root.packageName?.toString() != camera || root.windowId != window) {
            reviewed = true
            service.voiceTrace("camera review window changed")
            return
        }
        val current = root.window ?: return
        if (!current.isActive || !current.isFocused || current.type != AccessibilityWindowInfo.TYPE_APPLICATION) return
        // Some system camera activities expose IDs in the tree but don't support lookup by ID.
        var count = 0
        val buttons = mutableListOf<AccessibilityNodeInfo>()
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (++count > 250 || depth > 24 || node.isEditable || node.isPassword) return
            if (node.isVisibleToUser && node.isEnabled && node.isClickable && node.packageName?.toString() == camera &&
                node.windowId == window && node.viewIdResourceName != null) buttons.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { visit(it, depth + 1) }
        }
        visit(root, 0)
        if (count > 250) return
        fun button(vararg names: String) = buttons.singleOrNull { it.viewIdResourceName?.substringAfterLast('/') in names }
        val save = button("btn_done", "done_button") ?: return
        val retake = button("btn_retake", "retake_button") ?: return
        if (!save.refresh() || !retake.refresh() || !save.isVisibleToUser || !retake.isVisibleToUser ||
            !isCaptureReview(camera, save.viewIdResourceName.orEmpty(), retake.viewIdResourceName.orEmpty(),
                (save.contentDescription ?: save.text)?.toString().orEmpty())) return
        guard()
        if (service.rootInActiveWindow?.windowId != window) return
        reviewed = true
        val accepted = save.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        service.voiceTrace("camera capture accepted=$accepted")
    }

    fun tryOnce(service: PhoneService, guard: () -> Unit) {
        if (done || SystemClock.elapsedRealtime() >= deadline) return
        val root = service.rootInActiveWindow ?: return
        if (window == null && (root.windowId == previous || root.packageName == service.packageName)) return
        if (root.packageName?.toString() != camera || window != null && window != root.windowId) {
            done = true
            return
        }
        window = root.windowId
        val active = root.window ?: return
        if (!active.isActive || !active.isFocused || active.type != AccessibilityWindowInfo.TYPE_APPLICATION) return

        var count = 0
        var shutter: AccessibilityNodeInfo? = null
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (++count > 250 || depth > 24 || node.isEditable || node.isPassword) {
                done = true
                return
            }
            if (matches(node)) {
                if (shutter != null) done = true
                shutter = node
            }
            for (index in 0 until node.childCount) {
                if (done) return
                val child = node.getChild(index) ?: return run { done = true }
                visit(child, depth + 1)
            }
        }
        visit(root, 0)
        val button = shutter ?: return
        if (done) return
        done = true
        if (!button.refresh() || !matches(button)) return
        val latest = service.rootInActiveWindow ?: return
        if (latest.windowId != window || latest.packageName?.toString() != camera) return
        guard()
        if (SystemClock.elapsedRealtime() < deadline) {
            pressed = button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            if (pressed) reviewUntil = SystemClock.elapsedRealtime() + 12_000
            service.voiceTrace("camera shutter pressed=$pressed")
        }
    }

    private fun matches(node: AccessibilityNodeInfo) =
        node.windowId == window && node.packageName?.toString() == camera &&
            node.isVisibleToUser && node.isEnabled && node.isClickable &&
            isPhotoShutter(camera, node.viewIdResourceName, node.contentDescription?.toString(), node.text?.toString())
}
