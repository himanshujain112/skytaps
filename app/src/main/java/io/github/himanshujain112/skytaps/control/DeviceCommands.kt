package io.github.himanshujain112.skytaps.control

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.graphics.Rect
import android.view.accessibility.AccessibilityWindowInfo
import io.github.himanshujain112.skytaps.chat.UserNotice
import io.github.himanshujain112.skytaps.voiceTrace
import kotlinx.coroutines.delay

private val expand = Regex("""(?:please )?(?:show|expand|pull|bring|swipe|open|slide|drag|drop|lower|access)(?: down)? (?:on |from )?(?:the |my )?(?:status bar|statusbar|notification(?:s)?(?: bar| panel| shade| drawer| center| centre)?|system tray|shade)(?: down| for me)?""")
private val fromTop = Regex("""(?:pull|slide|swipe|drag) down from (?:the )?top(?: of (?:the )?screen)?""")
private val quickSettings = Regex("""(?:please )?(?:show|open|expand|pull down|slide down|swipe down)(?: the| my)? (?:quick settings(?: panel)?|control cent(?:re|er))""")
private val collapse = Regex("""(?:close|collapse|hide|swipe up on) (?:the |my )?(?:notification(?:s)?(?: panel| shade| drawer| bar)?|status bar|quick settings|shade)""")

// Only an explicit capture request may start the camera. Never reinterpret a gallery operation
// or a request to type, search for or describe the command as permission to take a picture.
private val screenshot = Regex("""(?:(?:take|capture|save|grab|click|snap) (?:a |one |the )?)?screen ?shot(?: of (?:this |the |my )?screen)?|capture (?:my |the |this )?screen""")
private val capture = Regex("""(?:(?:open|start|launch) (?:the |my )?camera(?: app)? (?:(?:and )?then |and )?)?(?:take|capture|click|snap|shoot) (?:a |an |one |the |my )?(?:photo|photograph|pic|picture|image)(?: (?:with|using|in|on|from) (?:the |my )?camera(?: app)?)?(?: (?:(?:and )?then |and )?((?:delete|remove|discard) (?:it|that|this|(?:the |this |that )?(?:photo|picture|image|pic))))?""")
private val deletePhoto = Regex("""(?:delete|remove|discard) (?:it|that|this|(?:the |that |this )?(?:last |new |recent )?(?:photo|picture|image|pic)(?: you (?:just )?took)?)""")

internal fun deviceCommand(text: String): Step? {
    val words = canonical(text).removePrefix("hey nimbus ").removePrefix("nimbus ")
        .replaceFirst(Regex("^(?:can|would|could) you "), "").removePrefix("please ").removeSuffix(" please")
    val photo = capture.matchEntire(words)
    return when {
        expand.matches(words) || fromTop.matches(words) -> Step(Kind.NOTIFICATIONS)
        quickSettings.matches(words) -> Step(Kind.QUICK_SETTINGS)
        collapse.matches(words) -> Step(Kind.CLOSE_SHADE)
        screenshot.matches(words) -> Step(Kind.SCREENSHOT)
        photo != null -> Step(Kind.CAPTURE, text = if (photo.groupValues[1].isBlank()) "" else "delete")
        deletePhoto.matches(words) -> Step(Kind.DELETE_CAPTURE)
        else -> null
    }
}

internal val deviceKinds = setOf(Kind.NOTIFICATIONS, Kind.QUICK_SETTINGS, Kind.CLOSE_SHADE, Kind.SCREENSHOT,
    Kind.CAPTURE, Kind.DELETE_CAPTURE)

internal fun verifiedAction(step: Step): String = when (step.kind) {
    Kind.TAP, Kind.LONG_PRESS -> "Control activated."
    Kind.TYPE -> "Text entered."
    Kind.SEARCH -> "Search submitted."
    Kind.OPEN -> "Opened ${step.text.take(50)}."
    Kind.UP, Kind.DOWN, Kind.SCROLL_TO -> "Scrolled."
    Kind.NEW_TAB -> "New tab opened."
    else -> "Screen changed."
}

internal fun looksLikeShade(packageName: String?, system: Boolean, active: Boolean, box: Box, width: Int, height: Int): Boolean =
    system && active && packageName == "com.android.systemui" && width > 0 && height > 0 &&
        box.top <= height / 6 && box.width >= width * .75 && box.height >= height * .5

/** Check only window geometry and package identity. Notification content never enters an observation. */
private fun PhoneService.shadeVisible(): Boolean {
    val metrics = resources.displayMetrics
    return windows.any { window ->
        if (window.type != AccessibilityWindowInfo.TYPE_SYSTEM || !(window.isFocused || window.isActive)) return@any false
        val rect = Rect().also(window::getBoundsInScreen)
        looksLikeShade(window.root?.packageName?.toString(), true, true,
            Box(rect.left, rect.top, rect.right, rect.bottom), metrics.widthPixels, metrics.heightPixels)
    }
}

internal suspend fun PhoneService.showShade(kind: Kind, guard: () -> Unit): String {
    val closing = kind == Kind.CLOSE_SHADE
    val keyguard = getSystemService(KeyguardManager::class.java)
    guard()
    if (keyguard.isKeyguardLocked) throw UserNotice("Unlock your phone first.")
    val open = shadeVisible()
    if (closing && !open) throw UserNotice("The notification panel isn’t open.")
    if (open && kind == Kind.NOTIFICATIONS) return "The panel is open."
    val action = when (kind) {
        Kind.NOTIFICATIONS -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        Kind.QUICK_SETTINGS -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        Kind.CLOSE_SHADE -> AccessibilityService.GLOBAL_ACTION_BACK
        else -> error("Expected a status bar command")
    }
    if (!performGlobalAction(action)) throw UserNotice("Android declined the panel request.")
    voiceTrace("system panel requested $kind")
    repeat(12) {
        delay(100)
        guard()
        if (keyguard.isKeyguardLocked) throw UserNotice("The phone locked.")
        if (shadeVisible() != closing) {
            voiceTrace("system panel verified $kind")
            return if (closing) "Panel closed." else "Panel open."
        }
    }
    throw UserNotice("I couldn’t verify the panel changed.")
}
