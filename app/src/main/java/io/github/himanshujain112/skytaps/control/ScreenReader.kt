package io.github.himanshujain112.skytaps.control

import android.app.KeyguardManager
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import io.github.himanshujain112.skytaps.chat.UserNotice

internal class LiveScreen(val view: Screen, val controls: List<AccessibilityNodeInfo>, val allowImage: Boolean)

private val restricted = setOf(
    "com.android.systemui", "com.android.permissioncontroller", "com.google.android.permissioncontroller",
    "com.android.packageinstaller", "com.google.android.packageinstaller", "com.android.settings",
    "com.android.vending.billing", "com.android.systemui.accessibility"
)

internal fun PhoneService.readScreen(): LiveScreen {
    if (getSystemService(KeyguardManager::class.java).isKeyguardLocked)
        throw UserNotice("Unlock the phone first.")
    val root = rootInActiveWindow ?: throw UserNotice("No active app. Open an app and try again.")
    val app = root.packageName?.toString() ?: throw UserNotice("App unavailable.")
    if (app == packageName || app in restricted) throw UserNotice("Controls are paused on this protected screen.")
    val controls = mutableListOf<AccessibilityNodeInfo>()
    val items = mutableListOf<Item>()
    var count = 0
    var allowImage = true
    // Visit the complete exposed window before releasing any labels to the planner.
    // Fail closed on password fields, deep recursion or unusually large trees.
    fun visit(node: AccessibilityNodeInfo, depth: Int): String {
        if (++count > 1200 || depth > 48) throw UserNotice("This screen is too complex. Try a simpler view.")
        if (node.isPassword) throw UserNotice("Private field detected. Continue by hand.")
        if (node.isEditable && (node.isFocused || !node.text.isNullOrEmpty())) allowImage = false
        val active = node.isVisibleToUser && node.isEnabled
        val tap = active && node.isClickable
        val edit = active && node.isEditable
        val scroll = active && node.isScrollable
        val hold = active && node.isLongClickable
        var label = if (node.isVisibleToUser) {
            (node.contentDescription ?: node.hintText ?: if (!node.isEditable) node.text else null)
                ?.toString()?.trim()?.take(100).orEmpty()
        } else ""
        if (node.isEditable && label.isBlank()) label = "Text field"
        val ownLabel = label.isNotBlank()
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val childLabel = visit(child, depth + 1)
            if (label.isBlank() && !scroll) label = childLabel
        }
        if (node.isVisibleToUser && (tap || edit || scroll || hold || ownLabel)) {
            // Keep room for the parent scroll region and the app toolbar even on a long web page.
            if (items.size >= 120 || items.size >= 90 && !scroll && !edit && !tap) return label
            val rect = Rect().also(node::getBoundsInScreen)
            @Suppress("DEPRECATION") // isChecked works on every supported version.
            val state = when {
                node.isCheckable -> if (node.isChecked) "checked" else "unchecked"
                edit && node.isFocused -> "focused"
                node.isSelected -> "selected"
                node.isFocused -> "focused"
                else -> ""
            }
            val id = node.viewIdResourceName.orEmpty()
            val fieldValue = if (edit && !node.isShowingHintText) node.text?.toString() else null
            val link = tap && (node.extras.getCharSequence("AccessibilityNodeInfo.roleDescription")
                ?.toString()?.equals("link", ignoreCase = true) == true || node.className == "android.webkit.Link")
            val directions = if (scroll) node.actionList.mapNotNull {
                when (it) {
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP -> "up"
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN -> "down"
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT -> "left"
                    AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT -> "right"
                    else -> null
                }
            }.sorted().joinToString(" ") else ""
            val row = if (tap) node.collectionItemInfo?.rowIndex?.takeIf { it >= 0 } else null
            items.add(Item(label, tap, edit, scroll, rect.flattenToString(), id, state, fieldValue, link, directions, hold, row))
            controls.add(node)
        }
        return label
    }
    visit(root, 0)
    if (items.isEmpty()) throw UserNotice("No readable controls in this app.")
    return LiveScreen(Screen(app, root.windowId, items), controls, allowImage)
}
