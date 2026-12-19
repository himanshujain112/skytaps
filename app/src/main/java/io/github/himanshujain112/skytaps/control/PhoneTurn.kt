package io.github.himanshujain112.skytaps.control

import io.github.himanshujain112.skytaps.chat.UserNotice
import org.json.JSONObject
import org.json.JSONArray

/** Each observation can authorize at most one operation in the current spoken turn. */
internal class PhoneTurn(private val clock: () -> Long) {
    private var revision = 0
    private var snapshot: Screen? = null
    private var expires = 0L
    private var count = 0
    private var refreshes = 0
    private var terminal: String? = null
    private var completedAction: String? = null
    private var terminalUntil = 0L
    private var startingWindow: Pair<String, Int>? = null
    val active get() = expires > clock()
    val hasActed get() = count > 0
    var epoch = 0
        private set

    fun begin(app: String? = null, window: Int? = null) {
        end()
        expires = clock() + 180_000
        if (app != null && window != null) startingWindow = app to window
    }

    fun end() {
        epoch++
        count = 0
        refreshes = 0
        expires = 0
        snapshot = null
        terminal = null
        completedAction = null
        terminalUntil = 0
        startingWindow = null
    }

    // Gemini can ask to observe and then send the very action already performed on the phone.
    // Answer that duplicate with the original outcome without authorizing a second dispatch.
    fun finish(result: String, expected: Int, kind: Kind? = null): String {
        check(expected)
        end()
        terminal = result
        completedAction = when (kind) {
            Kind.OPEN -> "launch"
            Kind.SCROLL_TO -> "scroll_until"
            else -> kind?.name?.lowercase()
        }
        terminalUntil = clock() + 12_000
        return result
    }

    fun finishedResult(action: String? = null): String? = terminal.takeIf {
        clock() < terminalUntil && (action == null || action == completedAction)
    }

    fun newSpeech() {
        terminal = null
        completedAction = null
    }

    /** The first navigation or scroll can use a fresh local view in the original window.
     * Never reuse an unobserved model target ID for a tap or text entry. */
    fun initialNavigation(arguments: JSONObject, screen: Screen, expected: Int): Step? {
        check(expected)
        if (hasActed || snapshot != null || startingWindow != (screen.app to screen.window)) return null
        if (arguments.has("sensitive") && arguments.opt("sensitive") != false) return null
        val step = when (arguments.optString("action")) {
            "home" -> Step(Kind.HOME)
            "back" -> Step(Kind.BACK)
            "recents" -> Step(Kind.RECENTS)
            "new_tab" -> if (isChrome(screen.app)) Step(Kind.NEW_TAB) else return null
            "up", "down" -> {
                val direction = if (arguments.getString("action") == "down") Kind.DOWN else Kind.UP
                val id = screen.verticalTarget(direction) ?: return null
                Step(direction, id)
            }
            "scroll_until" -> {
                val anchor = (arguments.opt("text") as? String)?.let(::canonical) ?: return null
                if (anchor.length !in 1..72) return null
                Step(Kind.SCROLL_TO, text = anchor)
            }
            else -> return null
        }
        count++
        return step
    }

    fun check(expected: Int) {
        if (expected != epoch || expires <= clock())
            throw UserNotice("Task stopped. Wait for a new voice request.")
    }

    fun launched(expected: Int) {
        check(expected)
        check(!hasActed)
        snapshot = null
        count++
    }

    fun continueFrom(screen: Screen, expected: Int, completed: Int, remaining: List<String>, history: List<String>): String {
        check(expected)
        check(!hasActed && completed in 0..7 && remaining.isNotEmpty())
        count = completed
        return JSONObject(observe(screen, expected, history))
            .put("completed", false)
            .put("stepsCompleted", completed)
            .put("remaining", JSONArray(remaining))
            .put("next", "Continue the user's request from this screen. Do not repeat completed steps. Ask if ambiguous.")
            .toString()
    }

    fun observe(screen: Screen, expected: Int, history: List<String> = emptyList()): String {
        check(expected)
        snapshot = screen
        return screen.observation().put("revision", ++revision).apply {
            if (history.isNotEmpty()) put("recentActions", JSONArray(history))
        }.toString()
    }

    fun requiresObservation(arguments: JSONObject, screen: Screen): Boolean {
        check(epoch)
        val last = snapshot
        if (last != null && (screen.app != last.app || screen.window != last.window))
            throw UserNotice("The active window changed. Ask again to continue.")
        return last != screen || arguments.index("revision") != revision
    }

    fun refresh(screen: Screen, expected: Int, history: List<String> = emptyList()): String {
        if (++refreshes > 3) throw UserNotice("The screen is still changing. Try again when it settles.")
        return JSONObject(observe(screen, expected, history))
            .put("retry", "No action was taken. Reconsider the target using these updated controls and revision.").toString()
    }

    fun consume(arguments: JSONObject, screen: Screen): Step {
        check(epoch)
        val last = snapshot
        snapshot = null
        if (last == null || last != screen || arguments.index("revision") != revision)
            throw UserNotice("This view changed or was already used. Observe again.")
        val step = decodeStep(arguments.toString(), last)
        if (step.kind == Kind.DONE || step.kind == Kind.STOP) throw UserNotice("Unexpected action.")
        if (++count > 8) throw UserNotice("Eight steps reached. Wait for another command.")
        refreshes = 0
        return step
    }
}
