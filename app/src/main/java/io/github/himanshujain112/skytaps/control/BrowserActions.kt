package io.github.himanshujain112.skytaps.control

import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import io.github.himanshujain112.skytaps.chat.UserNotice
import io.github.himanshujain112.skytaps.voiceTrace
import kotlinx.coroutines.delay

private val chromeApps = setOf("com.android.chrome", "com.chrome.beta", "com.chrome.dev", "org.chromium.chrome")
internal fun isChrome(app: String) = app in chromeApps

private fun Item.named(vararg names: String) = clickable && canonical(label) in names
private fun Item.id() = viewId.substringAfterLast('/')

internal fun Screen.searchField(): Int? {
    val fields = items.indices.filter { isSearchField(items[it]) }
    return fields.singleOrNull { items[it].state == "focused" } ?: fields.singleOrNull()
}

internal fun Screen.searchButton() = items.indices.singleOrNull { i ->
    val item = items[i]
    item.clickable && !item.editable && (item.named("search") ||
        isChrome(app) && (item.id() == "fake_search_box" || canonical(item.label).startsWith("search or type")))
}

private fun resultTerms(label: String) = canonical(label).split(' ').map {
    when (it) {
        "scores", "scorecard", "scorecards" -> "score"
        "current", "latest", "today", "now" -> "live"
        else -> it
    }
}.filterNot { it in setOf("", "a", "the", "of", "for", "on", "in", "and", "link") }.toSet()

internal fun Screen.matchingLinks(query: String): List<Int> {
    val name = canonical(query)
    if (name.isBlank() || items.any { canonical(it.label) in setOf("ad", "sponsored", "advertisement") })
        return emptyList()
    val links = items.indices.filter { i ->
        val item = items[i]
        item.clickable && !item.editable && item.link && decide(Step(Kind.TAP, i), this) == Decision.RUN
    }
    val exact = links.filter { i ->
        val link = items[i]
        val label = canonical(link.label).removeSuffix(" link")
        label == name || label.replace(" ", "") == name.replace(" ", "")
    }
    if (exact.isNotEmpty()) return exact
    val words = resultTerms(name)
    if (words.size < 2) return emptyList()
    return links.filter { i ->
        val terms = resultTerms(items[i].label)
        terms.containsAll(words) && terms.none { it in setOf("ad", "sponsored", "advertisement") } &&
            ("live" !in words || terms.none { it in setOf("archive", "highlights", "yesterday", "replay") })
    }
}

internal fun Screen.changedAfterSearch(entered: Screen, query: String): Boolean {
    if (app != entered.app || this == entered) return false
    if (items.any { isSearchField(it) && it.state == "focused" && it.fieldValue == query }) return false
    val content = items.filter { !it.editable && it.label.isNotBlank() && it !in entered.items }
    return content.any { it.link || it.clickable || canonical(it.label).contains(canonical(query)) }
}

// Wait for evidence, never dispatch a second click or submission on a slow response.
internal suspend fun PhoneService.awaitView(first: Screen, guard: () -> Unit, matches: (Screen) -> Boolean): Screen? {
    if (matches(first)) return first
    for (ms in listOf(80L, 140L, 240L, 360L, 500L, 650L, 850L)) {
        delay(ms)
        guard()
        if (rootInActiveWindow == null) continue
        val now = readScreen().view
        if (now.app != first.app) throw UserNotice("The app changed. Please try again.")
        if (matches(now)) return now
    }
    return null
}

internal suspend fun PhoneService.newTab(guard: () -> Unit): Screen {
    var page = readScreen().view
    if (!isChrome(page.app)) throw UserNotice("Open Chrome first to create a tab.")
    fun button() = page.items.indices.singleOrNull {
        val item = page.items[it]
        item.named("new tab", "open new tab", "open a new tab") &&
            item.viewId.startsWith("${page.app}:id/")
    }
    if (button() == null) {
        val menu = page.items.indices.singleOrNull {
            val item = page.items[it]
            item.clickable && item.id() == "menu_button" && item.viewId.startsWith("${page.app}:id/")
        } ?: throw UserNotice("Chrome’s tab menu is unavailable.")
        page = act(page, Step(Kind.TAP, menu), guard)
    }
    val target = button() ?: throw UserNotice("I couldn’t find New tab in Chrome.")
    val next = act(page, Step(Kind.TAP, target), guard)
    if (next.app != page.app) throw UserNotice("The browser changed.")
    return awaitView(next, guard) { view ->
        view.items.any { it.id() in setOf("fake_search_box", "ntp", "new_tab_page") ||
            it.id() == "url_bar" && it.fieldValue.isNullOrBlank() }
    }?.also { voiceTrace("new tab verified") } ?: throw UserNotice("I couldn’t verify a new tab.")
}

internal suspend fun PhoneService.submitSearch(page: Screen, step: Step, guard: () -> Unit): Screen {
    page.validate(step)
    var current = page
    var id = step.target
    val query = step.text
    if (current.items[id].state != "focused") {
        val tapped = act(page, Step(Kind.TAP, id, sensitive = step.sensitive), guard)
        current = awaitView(tapped, guard) { it.searchField()?.let { i -> it.items[i].state == "focused" } == true }
            ?: throw UserNotice("Tap the search field first.")
        if (current.app != page.app) throw UserNotice("The app changed.")
        id = current.searchField() ?: throw UserNotice("Choose a search field first.")
    }
    if (current.items[id].fieldValue != query || step.sensitive) {
        current = act(current, Step(Kind.TYPE, id, query, step.sensitive), guard)
    }
    guard()
    val fresh = readScreen()
    if (fresh.view.app != current.app || fresh.view.window != current.window || current.app != page.app)
        throw UserNotice("The search field changed.")
    val index = fresh.view.searchField() ?: throw UserNotice("The search field disappeared.")
    val field = fresh.view.items[index]
    if (field.state != "focused" || field.fieldValue != query ||
        decide(Step(Kind.TYPE, index, query), fresh.view) != Decision.RUN)
        throw UserNotice("Check the search text before submitting.")
    val node = fresh.controls[index]
    val action = if (Build.VERSION.SDK_INT >= 33) {
        val method = inputMethod
        val info = method?.currentInputEditorInfo
        val code = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
        if (info?.packageName == current.app && method.currentInputStarted &&
            (code == EditorInfo.IME_ACTION_SEARCH || code == EditorInfo.IME_ACTION_GO && isChrome(current.app)))
            method.currentInputConnection?.let { it.performEditorAction(code); true } == true
        else false
    } else false
    val sent = action || node.actionList.contains(
        AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER
    ) && node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    val before = fresh.view
    val after = if (sent) before else {
        val button = before.items.indices.singleOrNull { i ->
            before.items[i].named("search") && !before.items[i].editable &&
                before.items[i].id() in setOf("search_button", "search_go_btn", "submit_search")
        } ?: throw UserNotice("Search entered. Press Search to submit.")
        act(before, Step(Kind.TAP, button), guard)
    }
    if (after.app != before.app) throw UserNotice("The search app changed.")
    voiceTrace("search dispatched")
    loadingResults = true
    try {
        return awaitView(after, guard) { it.changedAfterSearch(before, query) }
            ?.also { voiceTrace("search view changed") }
            ?: throw UserNotice("I submitted the search but couldn’t verify results.")
    } finally {
        loadingResults = false
    }
}

internal suspend fun PhoneService.openMatchingResult(query: String, guard: () -> Unit): String {
    val page = awaitView(readScreen().view, guard) { it.matchingLinks(query).isNotEmpty() }
        ?: throw UnresolvedControl("Results are open. Say which link to tap.")
    val match = page.matchingLinks(query).singleOrNull()
        ?: throw UnresolvedControl("Several links match. Say which one to tap.")
    val next = act(page, Step(Kind.TAP, match), guard)
    val previousUrl = page.items.firstOrNull { it.id() == "url_bar" }?.fieldValue
    awaitView(next, guard) { view ->
        val url = view.items.firstOrNull { it.id() == "url_bar" }?.fieldValue
        view.app != page.app || view.matchingLinks(query).isEmpty() &&
            (previousUrl.isNullOrBlank() || !url.isNullOrBlank() && url != previousUrl)
    } ?: throw UserNotice("I couldn’t verify that the link opened.")
    voiceTrace("matching result opened")
    return "Opened the matching result."
}
