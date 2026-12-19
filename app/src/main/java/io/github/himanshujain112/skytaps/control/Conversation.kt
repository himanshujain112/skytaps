package io.github.himanshujain112.skytaps.control

import io.github.himanshujain112.skytaps.chat.UserNotice

private val imperative = Regex("""^(?:(?:can|could|would) you )?(?:please )?(?:open|click|tap|go|navigate|select|press|swipe|scroll|type|enter|choose|launch|switch|search|move|find|show|return|turn|play|watch|close|drag|expand|dismiss|slide|pull|lower|drop|bring|take|snap|capture|delete|remove|clear|set|mute|lock|hide|collapse|send|erase|discard|start)\b""")
internal fun isActionRequest(text: String) = imperative.containsMatchIn(
    canonical(text).removePrefix("hey nimbus ").removePrefix("nimbus ").removePrefix("actually ")
)

/** Ephemeral context for a user-started session. No raw screen trees, field values or dictation. */
internal class Conversation(private val clock: () -> Long) {
    private val recent = ArrayDeque<String>()
    private var lastScroll: Step? = null
    private var scope: String? = null
    private var expires = 0L
    private var homeQuestion: String? = null
    var choice: Choice? = null
        private set

    data class Choice(val app: String, val list: List<String>, val position: Int, val destination: List<String>)

    fun reset() {
        scope = null
        recent.clear()
        forgetTargets()
        expires = 0L
    }

    fun forgetTargets() {
        choice = null
        lastScroll = null
        homeQuestion = null
    }

    fun enter(app: String) {
        if (clock() >= expires) reset()
        else if (app != scope) forgetTargets()
        scope = app
        expires = clock() + 120_000
    }

    fun remember(app: String, action: Step, before: Screen? = null) {
        enter(app)
        if (action.kind in setOf(Kind.UP, Kind.DOWN, Kind.SCROLL_TO)) lastScroll = action
        if (action.kind in setOf(Kind.SEARCH, Kind.NEW_TAB, Kind.OPEN, Kind.HOME, Kind.PAGE_HOME)) {
            choice = null
            lastScroll = null
        }
        val detail = when (action.kind) {
            Kind.TAP, Kind.LONG_PRESS -> before?.items?.getOrNull(action.target)?.takeUnless { it.editable }
                ?.label?.take(48).orEmpty()
            Kind.SCROLL_TO, Kind.RESULT, Kind.OPEN, Kind.SEARCH -> action.text.take(90)
            else -> ""
        }
        recent.addLast("${action.kind} $detail".trim())
        if (recent.size > 6) recent.removeFirst()
    }

    fun history(app: String): List<String> {
        enter(app)
        return recent.toList()
    }

    fun resolve(text: String, app: String): List<Step>? {
        enter(app)
        val words = canonical(text)
        if (homeQuestion == app) {
            homeQuestion = null
            when (words) {
                "phone", "the phone", "my phone", "launcher", "android" -> return listOf(Step(Kind.HOME, text = "phone"))
                "site", "website", "the website", "this app", "the app", "app", "page" -> return listOf(Step(Kind.PAGE_HOME))
            }
        }
        if (words in setOf("keep going", "continue scrolling", "scroll more", "keep scrolling", "a bit more"))
            return lastScroll?.let { listOf(it) }
        val clean = text.trim().replaceFirst(Regex("(?i)^(?:actually|no)[, ]+"), "")
        return localSequence(clean)
    }

    fun home(screen: Screen, explicit: Boolean): Step {
        enter(screen.app)
        val options = screen.items.indices.filter {
            val item = screen.items[it]
            item.clickable && !item.editable && canonical(item.label) in setOf("home", "home page", "homepage", "home tab")
        }
        val choice = options.singleOrNull()
        if (choice != null && (explicit || recent.isNotEmpty())) {
            val tap = Step(Kind.TAP, choice)
            if (decide(tap, screen) == Decision.RUN) return tap
        }
        if (explicit) throw UserNotice("I can’t identify a unique Home link here.")
        if (isChrome(screen.app) || options.isNotEmpty()) {
            homeQuestion = screen.app
            throw UserNotice(if (isChrome(screen.app)) "Website or phone home?" else "App or phone home?")
        }
        return Step(Kind.HOME, text = "phone")
    }

    fun picked(page: Screen, target: Int, after: Screen) {
        val links = page.linksInOrder()
        val index = links.indexOf(target)
        if (index < 0 || after.app != page.app) return
        enter(after.app)
        choice = Choice(page.app, links.map { page.items[it].label }, index, after.linksInOrder().map { after.items[it].label })
    }
}

internal suspend fun PhoneService.selectResult(rank: String, context: Conversation, guard: () -> Unit): String {
    var page = readScreen().view
    context.enter(page.app)
    val prior = context.choice
    if (rank == "other" && prior == null) throw UserNotice("Which result should I open?")
    if (prior != null) {
        val now = page.linksInOrder().map { page.items[it].label }
        if (prior.list != now) {
            if (now != prior.destination || !isChrome(page.app)) throw UserNotice("The results changed. Name the link to open.")
            if (rank == "other" && prior.list.size != 2) throw UserNotice("Which result should I open?")
            val back = act(page, Step(Kind.BACK), guard)
            if (back.app != prior.app) throw UserNotice("I couldn’t get back to the same results.")
            page = awaitView(back, guard) { current ->
                current.linksInOrder().map { current.items[it].label } == prior.list
            } ?: throw UserNotice("The list changed. Which link should I open?")
        }
    }
    val id = page.resultTarget(rank, prior?.position) ?: throw UserNotice("Which visible link should I open?")
    guard()
    val next = act(page, Step(Kind.TAP, id), guard)
    if (next.app == page.app && next.linksInOrder().map { next.items[it].label } ==
        page.linksInOrder().map { page.items[it].label }) throw UserNotice("I couldn’t verify that result opened.")
    context.picked(page, id, next)
    return "Opened the result."
}
