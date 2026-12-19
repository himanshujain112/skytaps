package io.github.himanshujain112.skytaps.control

import android.view.accessibility.AccessibilityNodeInfo
import io.github.himanshujain112.skytaps.chat.UserNotice
import kotlinx.coroutines.delay

internal val directKinds = setOf(Kind.BACK, Kind.HOME, Kind.PAGE_HOME, Kind.RECENTS, Kind.RESULT,
    Kind.DOWN, Kind.UP, Kind.SCROLL_TO, Kind.TAP, Kind.LONG_PRESS, Kind.INBOX, Kind.OPEN_CHAT, Kind.PLAY_VIDEO)

internal data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val height get() = bottom - top
    val width get() = right - left
    val area get() = width.toLong() * height
    fun contains(x: Int, y: Int) = x in left until right && y in top until bottom
}

internal fun Item.box(): Box? {
    val values = bounds.split(' ').mapNotNull(String::toIntOrNull)
    if (values.size != 4) return null
    return Box(values[0], values[1], values[2], values[3]).takeIf { it.width > 0 && it.height > 0 }
}

private val phoneHome = Regex("""(?:(?:go|return|take me) (?:to )?)?(?:(?:my|the) )?(?:(?:phone|android|device)(?: s)? (?:home|home screen|launcher)|home screen|launcher)""")
private val pageHome = Regex("""(?:(?:go to|open|return to|take me to) )?(?:the )?(?:(?:website|site|web|app|browser)(?: s)? )?(?:homepage|home page|site home|app home|website home)""")
private val destination = Regex("""(?:scroll (?:all the way )?(?:down |up )?(?:to|until|until you see)|go to|find) (?:the )?(.+)""")
private val ordinal = Regex("""(?:(?:open|tap|click|select|choose) (?:on )?)?(?:the )?(first|second|third|fourth|fifth|last|other|[1-5])(?: one| result| link)?""")
private val ranks = listOf("first", "second", "third", "fourth", "fifth")

internal fun navigationRequest(task: String): Step? {
    val value = canonical(task).removePrefix("actually ").removePrefix("no ")
    if (phoneHome.matches(value)) return Step(Kind.HOME, text = "phone")
    if (pageHome.matches(value)) return Step(Kind.PAGE_HOME)
    if (value in setOf("previous screen", "go back to the previous page", "back one page"))
        return Step(Kind.BACK)
    if (value.startsWith("long press ") || value.startsWith("press and hold "))
        return Step(Kind.LONG_PRESS, text = value.removePrefix("long press ").removePrefix("press and hold ").removePrefix("on "))
    val rank = ordinal.matchEntire(value)?.groupValues?.get(1)
    if (rank != null && value.contains(' ')) return Step(Kind.RESULT, text = rank)
    val goal = destination.matchEntire(value)?.groupValues?.get(1) ?: return null
    val anchor = goal.removeSuffix(" of the page").removeSuffix(" of this page").removeSuffix(" of the screen")
    if (anchor.isBlank() || anchor.length > 72) return null
    if (anchor in setOf("top", "bottom", "footer", "end", "very bottom", "very top") ||
        value.startsWith("scroll ") && " and " !in anchor && " then " !in anchor)
        return Step(Kind.SCROLL_TO, text = anchor.removePrefix("very "))
    return null
}

// Android lists children before their parents. Prefer the main vertical viewport over a row of cards.
internal fun Screen.verticalTarget(direction: Kind): Int? = items.indices.filter { index ->
    val item = items[index]
    item.scrollable && (item.directions.isBlank() || direction.name.lowercase() in item.directions)
}.maxByOrNull { index ->
    val box = items[index].box() ?: return@maxByOrNull 0L
    box.area * (if (box.height * 3 < box.width) 1 else 4)
}

// List layout can replace the visible children between drawing the cursor and dispatch.
// Rebind only a unique viewport in the exact same location, app and window.
internal fun Screen.rebindScroll(now: Screen, step: Step): Int? {
    if (step.sensitive || step.kind !in setOf(Kind.UP, Kind.DOWN) || app != now.app || window != now.window) return null
    val old = items.getOrNull(step.target) ?: return null
    if (!old.scrollable || old.box() == null) return null
    return now.items.indices.singleOrNull {
        val next = now.items[it]
        next.scrollable && next.bounds == old.bounds && next.viewId == old.viewId && next.label == old.label &&
            (next.directions.isEmpty() || step.kind.name.lowercase() in next.directions)
    }
}

internal fun Screen.hasAnchor(name: String) = items.any {
    val label = canonical(it.label)
    label == name || name == "footer" && (label == "content info" || label == "page footer")
}

internal fun Screen.scrollFingerprint() = items.filter { !it.editable && it.label.isNotBlank() }
    .map { it.label to it.bounds }

internal suspend fun PhoneService.scrollUntil(before: Screen, name: String, guard: () -> Unit): Screen {
    val anchor = canonical(name)
    if (anchor.isBlank() || anchor.length > 72) throw UserNotice("Which part of the page should I find?")
    val direction = if (anchor == "top") Kind.UP else Kind.DOWN
    val edge = anchor in setOf("top", "bottom", "end", "footer")
    var view = before
    var refreshes = 0
    val visited = mutableSetOf<List<Pair<String, String>>>()
    repeat(14) {
        guard()
        if (view.hasAnchor(anchor)) return view
        val target = view.verticalTarget(direction)
        if (target == null) {
            if (edge && view.items.any { it.scrollable && direction.opposite() in it.directions }) return view
            throw UserNotice("I can’t scroll farther here.")
        }
        val item = view.items[target]
        val mark = view.scrollFingerprint()
        if (!visited.add(mark)) throw UserNotice("The page stopped moving.")
        val current = readScreen()
        if (view != current.view) {
            if (before.app != current.view.app || before.window != current.view.window || ++refreshes > 2)
                throw UserNotice("The page changed. Try again.")
            visited.remove(mark)
            view = current.view
            return@repeat
        }
        val node = current.controls[target]
        val action = if (direction == Kind.DOWN) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
            else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        if (edge && item.directions.isBlank() && node.actionList.none { it.id == action } &&
            node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD }) return view
        val next = try {
            act(view, Step(direction, target), guard)
        } catch (changed: PhoneService.ChangedTarget) {
            if (++refreshes > 2) throw UserNotice("The scroll area keeps moving.")
            visited.remove(mark)
            delay(140)
            guard()
            view = changed.screen
            return@repeat
        }
        if (next.app != before.app || next.window != before.window)
            throw UserNotice("The window changed while scrolling.")
        if (next.hasAnchor(anchor)) return next
        // Let inertial scrolling settle before selecting another target.
        delay(190)
        guard()
        view = readScreen().view
        if (view.app != before.app || view.window != before.window) throw UserNotice("The window changed.")
        if (view.hasAnchor(anchor)) return view
        if (view.scrollFingerprint() == mark) throw UserNotice("The page stopped moving.")
    }
    throw UserNotice("I paused after 14 scrolls. Say “keep going” to continue.")
}

private fun Kind.opposite() = if (this == Kind.UP) "down" else "up"

internal fun Screen.linksInOrder(): List<Int> {
    if (items.any { canonical(it.label) in setOf("sponsored", "advertisement", "ad", "sponsored results") })
        return emptyList()
    return items.indices.filter {
        val item = items[it]
        item.link && item.clickable && !item.editable && item.label.isNotBlank() && item.box() != null
    }.sortedWith(compareBy({ items[it].box()!!.top }, { items[it].box()!!.left }))
}

internal fun Screen.resultTarget(rank: String, previous: Int? = null): Int? {
    val links = linksInOrder()
    val position = when (rank) {
        "other" -> if (links.size == 2 && previous in 0..1) 1 - previous!! else return null
        "last" -> links.lastIndex
        else -> rank.toIntOrNull()?.minus(1) ?: ranks.indexOf(rank)
    }
    return links.getOrNull(position)?.takeIf { decide(Step(Kind.TAP, it), this) == Decision.RUN }
}
