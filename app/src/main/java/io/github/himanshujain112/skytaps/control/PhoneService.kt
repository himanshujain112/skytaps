package io.github.himanshujain112.skytaps.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.InputMethod
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.annotation.RequiresApi
import io.github.himanshujain112.skytaps.CommandActivity
import io.github.himanshujain112.skytaps.GeminiVision
import io.github.himanshujain112.skytaps.Mode
import io.github.himanshujain112.skytaps.Provider
import io.github.himanshujain112.skytaps.Skytaps
import io.github.himanshujain112.skytaps.voiceTrace
import io.github.himanshujain112.skytaps.chat.UserNotice
import io.github.himanshujain112.skytaps.live.ListeningService
import io.github.himanshujain112.skytaps.live.PhoneTool
import io.github.himanshujain112.skytaps.gemini.computerStep
import io.github.himanshujain112.skytaps.skydive.SkydiveService
import io.github.himanshujain112.skytaps.skydive.Typist
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

class PhoneService : AccessibilityService() {
    companion object {
        private val service = MutableStateFlow<PhoneService?>(null)
        val current = service.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null
    private val overlay by lazy { FloatingControls(this) }
    private val planner get() = (application as Skytaps).planner
    private val live get() = ListeningService.active.value
    private var clearMessage: Job? = null
    private val turn = PhoneTurn(SystemClock::elapsedRealtime)
    private val conversation = Conversation(SystemClock::elapsedRealtime)
    private val chatApproval = ChatApproval()
    private val photos by lazy { PhotoSession(this) }
    private var panelTransition = false
    private var takingScreenshot = false
    internal var confirmingPhoto = false
        private set
    internal val privateInteraction get() = photos.capturing || confirmingPhoto || panelTransition || takingScreenshot
    private val activePackage get() = rootInActiveWindow?.packageName?.toString().orEmpty()
    private val toolLock = Mutex()
    private var review: CompletableDeferred<Boolean>? = null
    private var ignoreOwnEventsUntil = 0L
    private var openingApp: String? = null
    private var layoutUntil = 0L
    private var touched = false
    private var nextUtterance = true
    private var directTask: Deferred<JSONObject?>? = null
    private var remainingSteps: List<Step> = emptyList()
    private var launchSpeech = ""
    private var actionRequest = false
    private var directKind: Kind? = null
    private var handled = false
    internal var visualPlanning = false
        private set
    internal val awaitingAction get() = directTask?.isActive == true || toolLock.isLocked || review != null ||
        planner.selected.value == Provider.GEMINI && (handled || actionRequest || !nextUtterance)
    internal var loadingResults = false
    private var apps: Deferred<Map<AppName, ComponentName>>? = null
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = dismiss()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        service.value = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.packageName == packageName || event.packageName == null) return
        if (chatApproval.active && event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // Keyboards can open a window without changing the underlying conversation.
            val screen = runCatching { readScreen().view }.getOrNull()
            if (screen == null) chatApproval.clear() else chatApproval.observe(screen)
        }
        if (photos.capturing || panelTransition || takingScreenshot) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (review != null && !confirmingPhoto && event.packageName != reviewPackage) review?.complete(false)
            return
        }
        if (event.eventTime <= ignoreOwnEventsUntil || (!live && task?.isActive != true)) return
        // Chrome updates its URL and page position as results arrive. A passive update to
        // an unfocused field doesn't mean the user took over. Clicks still interrupt.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED && event.source?.isFocused == false) return
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_SCROLLED &&
            (loadingResults || event.packageName.toString() == openingApp && event.eventTime <= layoutUntil)) return
        // The user changed the app while we were observing, deciding or waiting for approval.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) chatApproval.clear()
        if (task?.isActive == true || review != null || toolLock.isLocked || (live && turn.active)) {
            voiceTrace("manual takeover event ${event.eventType}")
            conversation.forgetTargets()
            task?.cancel()
            interruptTools()
            touched = true
            result("You have control. ${if (live) "Say another command to continue." else ""}".trim())
        }
    }

    // Skydive input and disconnect hooks adapted from MobileRun Portal on 2026-12-19.
    // AGPL-3.0-or-later. See NOTICE.md.
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreateInputMethod(): InputMethod =
        Typist.Connection(this).also { Typist.connection = it }

    override fun onUnbind(intent: Intent?): Boolean {
        SkydiveService.accessibilityLost()
        return super.onUnbind(intent)
    }

    override fun onInterrupt() = dismiss()
    override fun onDestroy() {
        SkydiveService.accessibilityLost()
        if (service.value === this) {
            service.value = null
            unregisterReceiver(screenOff)
        }
        dismiss()
        scope.cancel()
        super.onDestroy()
    }

    fun dismiss() {
        ListeningService.stop()
        liveEnded(null)
    }

    fun liveEnded(message: String?) {
        chatApproval.clear()
        conversation.reset()
        photos.clear()
        apps?.cancel()
        apps = null
        interruptTools()
        touched = false
        clearMessage?.cancel()
        task?.cancel()
        task = null
        overlay.hide()
        if (message != null) overlay.result(message, ::dismiss)
    }

    fun preparingLive() {
        chatApproval.clear()
        conversation.reset()
        photos.clear()
        apps = scope.async(Dispatchers.IO) { launcherApps() }
        task?.cancel()
        task = null
        overlay.busy("Starting live listening…", ::stop)
    }

    fun pauseLive() {
        liveEnded(null)
        overlay.paused(ListeningService::resume, ::stop)
    }

    internal suspend fun speechHints(): SpeechHints {
        val names = apps?.await() ?: withContext(Dispatchers.IO) { launcherApps() }
        return SpeechHints(names.keys.toList())
    }

    fun listening(text: String) {
        if (!live || task?.isActive == true || review != null) return
        clearMessage?.cancel()
        overlay.listening(text.ifBlank { "Listening…" }, ::stop)
    }

    fun cancelAction() {
        chatApproval.clear()
        interruptTools()
        task?.cancel()
        task = null
        result("Command cancelled.")
    }

    private fun stop() {
        if (live) ListeningService.stop() else showControls()
    }

    private fun result(message: String) {
        if (!live) return overlay.result(message, ::showControls)
        overlay.listening(message, ::stop)
        clearMessage?.cancel()
        clearMessage = scope.launch {
            delay(5500)
            listening("")
        }
    }

    fun showControls() {
        overlay.clearPointer()
        review?.complete(false)
        task?.cancel()
        task = null
        overlay.idle({ compose(true) }, { compose(false) }, ::dismiss)
    }

    private fun compose(voice: Boolean) {
        overlay.hide()
        startActivity(CommandActivity.intent(this, voice))
    }

    fun runCommand(command: String) {
        if (confirmingPhoto) return
        if (!live) conversation.forgetTargets()
        voiceTrace("command ${localSequence(command)?.firstOrNull()?.kind ?: "unmatched"}")
        touched = false
        review?.complete(false)
        clearMessage?.cancel()
        task?.cancel()
        task = scope.launch {
            try {
                overlay.busy(if (live) command else "Preparing command…", ::stop)
                // Wait for the keyboard and our translucent activity to release the other app.
                if (!live) delay(500)
                result(withTimeout(180_000) { execute(command) })
            } catch (_: TimeoutCancellationException) {
                overlay.clearPointer()
                result("Task timed out.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (missing: UnresolvedControl) {
                result(missing.hint)
            } catch (notice: UserNotice) {
                voiceTrace("command stopped before completion")
                overlay.clearPointer()
                result(notice.message.orEmpty())
            } catch (_: java.io.IOException) {
                result("Connection lost. Please try again.")
            } catch (_: Exception) {
                result("Couldn't complete this command safely. Try a shorter request.")
            }
        }
    }

    private var reviewPackage: String? = null

    fun interruptTools() {
        remainingSteps = emptyList()
        chatApproval.endTurn()
        directKind = null
        actionRequest = false
        handled = false
        overlay.clearPointer()
        directTask?.cancel()
        directTask = null
        launchSpeech = ""
        turn.end()
        nextUtterance = true
        review?.complete(false)
        review = null
        reviewPackage = null
        clearMessage?.cancel()
        if (live) listening("")
    }

    fun speechStarted() {
        chatApproval.endTurn()
        turn.newSpeech()
    }

    fun spoken(text: String, final: Boolean) {
        if (!live || text.isBlank() || confirmingPhoto) return
        if (nextUtterance) {
            remainingSteps = emptyList()
            review?.complete(false)
            clearMessage?.cancel()
            actionRequest = false
            handled = false
            directTask?.cancel()
            directTask = null
            launchSpeech = ""
            voiceTrace("speech detected")
            val root = rootInActiveWindow
            turn.begin(root?.packageName?.toString(), root?.windowId)
            touched = false
            nextUtterance = false
        }
        listening(text.takeLast(260))
        if (!final) return
        nextUtterance = true
        if (planner.mode.value == Mode.GEMINI_LIVE) {
            chatApproval.heard(text) { runCatching { readScreen().view }.getOrNull() }
        }
        val plan = if (chatApproval.wantsVisibleDraft) listOf(Step(Kind.SEND_DRAFT))
            else conversation.resolve(text, activePackage).orEmpty()
        val first = plan.firstOrNull()
        directKind = plan.lastOrNull()?.kind
        voiceTrace("speech final ${first?.kind ?: "unmatched"}")
        if (turn.hasActed) return
        actionRequest = first != null || isActionRequest(text)
        if (first?.kind !in setOf(Kind.TYPE, Kind.SEARCH)) launchSpeech = text.take(600)
        val single = plan.size == 1
        val browser = (plan.isBrowserTask() || single && first?.kind == Kind.SEARCH) && isChrome(activePackage)
        val quick = single && (first?.kind in directKinds || first?.kind in deviceKinds || first?.kind == Kind.SEND_DRAFT)
        val compound = plan.isDirectSequence()
        val direct = browser || quick || compound || single && first?.kind == Kind.OPEN
        val vision = planner.visualModel()
        val launch = if (!compound && vision.model != null && (first == null || first.kind == Kind.OPEN))
            launchRequest(text) else null
        if (!direct && !(actionRequest && vision.model != null)) return
        val epoch = turn.epoch
        directTask = scope.async {
            val guard = { turn.check(epoch) }
            var pending = plan
            val track: (List<Step>) -> Unit = { pending = it }
            try {
                val summary = withTimeout(75_000) {
                    fun canUseVision() = vision.model != null
                    suspend fun performSteps(steps: List<Step>): String = try {
                        executeLocal(steps, guard, track)
                    } catch (missing: UnresolvedControl) {
                        val remainder = pending.visualRemainder()
                        if (!canUseVision() || remainder == null) throw missing
                        guard()
                        visualTask(remainder, vision, guard, 8 - (plan.size - pending.size)) ?: throw missing
                    }
                    when {
                        launch != null -> {
                            val opened = openApp(launch.name, spoken = true, beforeLaunch = guard)
                                ?: return@withTimeout null
                            conversation.remember(activePackage, Step(Kind.OPEN, text = opened))
                            guard()
                            visualTask(launch.remaining, vision, guard, 7)
                                ?: throw RemainingGoal(launch.remaining)
                        }
                        !direct || first == null -> if (canUseVision()) visualTask(text, vision, guard) else null
                        first.kind == Kind.OPEN -> {
                            val opened = openApp(first.text, spoken = true, beforeLaunch = guard)
                            if (opened == null) {
                                if (single) {
                                    val page = readScreen().view
                                    val target = localTarget(Step(Kind.TAP, text = first.text), page)
                                    if (target != null && decide(target, page) == Decision.RUN) {
                                        val next = act(page, target, guard)
                                        conversation.remember(next.app, target, page)
                                        conversation.picked(page, target.target, next)
                                        return@withTimeout "Opened ${first.text.take(65)}."
                                    }
                                }
                                return@withTimeout if (canUseVision()) visualTask(text, vision, guard) else null
                            }
                            conversation.remember(activePackage, first)
                            if (single) "Opened $opened." else performSteps(plan.drop(1))
                        }
                        else -> {
                            if (first.kind in setOf(Kind.TAP, Kind.LONG_PRESS, Kind.DOWN, Kind.UP) &&
                                localTarget(first, readScreen().view) == null)
                                return@withTimeout if (canUseVision()) visualTask(text, vision, guard) else null
                            performSteps(plan)
                        }
                    }
                } ?: return@async null
                guard()
                handled = true
                result(summary)
                JSONObject().put("completed", true).put("result", summary)
            } catch (goal: RemainingGoal) {
                guard()
                JSONObject().put("pendingIndex", 1).put("pendingApp", activePackage).put("followUp", goal.text)
            } catch (missing: UnresolvedControl) {
                guard()
                if (pending.isEmpty()) return@async interruptResult(missing.hint)
                remainingSteps = pending
                voiceTrace("sequence needs screen ${pending.first().kind} remaining=${pending.size}")
                result(missing.hint)
                JSONObject().put("pendingIndex", plan.size - pending.size)
                    .put("pendingApp", activePackage)
            } catch (_: TimeoutCancellationException) {
                interruptResult("Action timed out.")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                interruptResult((error as? UserNotice)?.message ?: "Couldn’t verify the request. Check the phone.")
            }
        }
    }

    private fun interruptResult(reason: String): JSONObject {
        handled = true
        overlay.clearPointer()
        voiceTrace("direct task unverified")
        result(reason)
        return JSONObject().put("stopped", true).put("error", reason)
    }

    private class RemainingGoal(val text: String) : Exception()

    private suspend fun visualTask(goal: String, choice: GeminiVision, guard: () -> Unit, budget: Int = 8): String? {
        if (goal.length > 600 || choice.model == null) return null
        val history = conversation.history(activePackage).toMutableList()
        var acted = false
        var waits = 0
        visualPlanning = true
        try {
            repeat(budget) { index ->
                guard()
                if (planner.visualModel() != choice) throw UserNotice("Visual planning stopped.")
                val page = readScreen().view
                val frame = visualFrame(page) ?: run {
                    delay(360)
                    guard()
                    visualFrame(page)
                } ?: if (!acted) return null else throw UserNotice("Visual planning paused on this screen.")
                guard()
                overlay.busy("Checking the screen…", ::stop)
                voiceTrace("visual planning step $index")
                val response = (application as Skytaps).gemini.visualStep(choice, goal, history, frame.jpeg)
                guard()
                checkScreen(page)
                val action = computerStep(response, page, frame.viewport)
                if (action.kind == Kind.DONE) {
                    if (!acted) throw UserNotice("I couldn’t verify a phone action.")
                    return "Done."
                }
                if (action.kind == Kind.WAIT && ++waits > 2) throw UserNotice("The page is still loading.")
                val next = act(page, action, guard)
                if (action.kind != Kind.WAIT) {
                    acted = true
                    conversation.remember(next.app, action, page)
                    if (action.kind == Kind.TAP) conversation.picked(page, action.target, next)
                }
                history.add(page.describe(action))
            }
            throw UserNotice("I paused after eight steps.")
        } finally {
            visualPlanning = false
        }
    }

    fun responseEnded() {
        if (!live || touched || !nextUtterance || !turn.active || !actionRequest ||
            handled || turn.hasActed || toolLock.isLocked || directTask?.isActive == true) return
        voiceTrace("spoken action had no tool")
        turn.end()
        result("No phone action was taken. Try naming the visible control.")
    }

    fun answer(text: String) {
        if (live && !touched && !awaitingAction && text.isNotBlank())
            listening(text.trim().takeLast(500))
    }

    suspend fun tool(arguments: JSONObject): String {
        val action = arguments.optString("action").takeIf { it in PhoneTool.actions }
        voiceTrace("tool ${action ?: "unknown"} active=${turn.active}")
        // A fast tool call can arrive just before the corresponding input transcript.
        // It must still have a spoken turn before receiving any controls.
        if ((!turn.active || !nextUtterance) && !touched && action in setOf("observe", "launch", "back", "home",
                "recents", "new_tab", "up", "down", "scroll_until", "notifications", "quick_settings", "close_shade")) {
            withTimeoutOrNull(950) { while ((!turn.active || !nextUtterance) && live && !touched) delay(25) }
        }
        val epoch = turn.epoch
        return toolLock.withLock {
            try {
                action?.let(turn::finishedResult)?.let { completed ->
                    voiceTrace("late tool ignored")
                    return@withLock completed
                }
                if (!turn.active || epoch != turn.epoch || confirmingPhoto) return@withLock JSONObject()
                    .put("stopped", true).put("error", "No current spoken request.").toString()
                turn.check(epoch)
                if (!nextUtterance) return@withLock JSONObject().put("error", "Wait for the end of the command.").toString()
                val localResult = directTask?.await()
                turn.check(epoch)
                directTask = null
                if (localResult != null) {
                    if (localResult.has("pendingIndex")) {
                        val page = readScreen().view
                        if (page.app != localResult.getString("pendingApp")) throw UserNotice("The app changed.")
                        val rest = if (localResult.has("followUp")) listOf(localResult.getString("followUp"))
                            else remainingSteps.map { it.kind.name.lowercase() }
                        return@withLock turn.continueFrom(page, epoch, localResult.getInt("pendingIndex"),
                            rest, conversation.history(page.app))
                    }
                    voiceTrace("tool reused direct task")
                    return@withLock turn.finish(localResult.toString(), epoch, directKind)
                }
                if (action == "launch" && !turn.hasActed && launchSpeech.isNotBlank() &&
                    (!arguments.has("sensitive") || arguments.opt("sensitive") == false) && arguments.opt("text") is String) {
                    val request = arguments.getString("text")
                    if (request.isBlank() || request.length > 80 || request.any { it.isISOControl() })
                        throw UserNotice("Invalid app name.")
                    val candidate = resolveApp(request, apps?.await()?.keys?.toList().orEmpty(), true)
                    if (candidate == null || !candidate.mentionedIn(launchSpeech)) {
                        val page = readScreen().view
                        return@withLock turn.refresh(page, epoch, conversation.history(page.app))
                    }
                    val opened = openApp(request, spoken = true) { turn.check(epoch) }
                        ?: throw UserNotice("I couldn’t match that app name.")
                    turn.check(epoch)
                    turn.launched(epoch)
                    conversation.remember(activePackage, Step(Kind.OPEN, text = opened))
                    result("Opened $opened.")
                    return@withLock JSONObject().put("opened", opened)
                        .put("next", "Observe the new screen if the user requested more steps.").toString()
                }
                if (action in setOf("notifications", "quick_settings", "close_shade")) {
                    val requested = deviceCommand(launchSpeech)
                    if (requested == null || requested.kind.name.lowercase() != action || turn.hasActed)
                        throw UserNotice("Ask directly to open or close the notification panel.")
                    val outcome = changePanel(requested.kind) { turn.check(epoch) }
                    result(outcome)
                    return@withLock turn.finish(JSONObject().put("completed", true).put("result", outcome).toString(), epoch, requested.kind)
                }
                val screen = readScreen().view
                if (action == "observe") return@withLock turn.observe(screen, epoch, conversation.history(screen.app))
                val step = turn.initialNavigation(arguments, screen, epoch) ?: run {
                    if (turn.requiresObservation(arguments, screen)) {
                        voiceTrace("tool needs current controls")
                        return@withLock turn.refresh(screen, epoch, conversation.history(screen.app))
                    }
                    turn.consume(arguments, screen)
                }
                voiceTrace("tool validated ${step.kind}")
                val after = try {
                    withTimeoutOrNull(75_000) {
                        act(screen, step) { turn.check(epoch) }
                    } ?: throw UserNotice("Approval timed out.")
                } catch (changed: ChangedTarget) {
                    overlay.clearPointer()
                    return@withLock turn.refresh(changed.screen, epoch, conversation.history(changed.screen.app))
                }
                if (step.kind != Kind.WAIT) conversation.remember(after.app, step, screen)
                if (step.kind == Kind.TAP) conversation.picked(screen, step.target, after)
                if (step.kind == Kind.TYPE && planner.mode.value == Mode.GEMINI_LIVE && chatApproval.sendTarget(after) != null) {
                    val summary = sendDraft { turn.check(epoch) }
                    handled = true
                    result(summary)
                    return@withLock turn.finish(JSONObject().put("completed", true).put("result", summary).toString(),
                        epoch, Kind.TAP)
                }
                // Resolve the follow-up in the conversation, never against IDs from the inbox.
                val video = remainingSteps.videoAfterChat(step, screen, after)
                if (video != null) {
                    remainingSteps = listOf(video)
                    try {
                        val summary = activateMedia(video) { turn.check(epoch) }
                        remainingSteps = emptyList()
                        handled = true
                        result(summary)
                        return@withLock turn.finish(JSONObject().put("completed", true)
                            .put("result", summary).toString(), epoch, Kind.TAP)
                    } catch (_: UnresolvedControl) {
                        val current = readScreen().view
                        if (current.app != after.app) throw UserNotice("The app changed.")
                        return@withLock JSONObject(turn.observe(current, epoch, conversation.history(current.app)))
                            .put("completed", false).put("next", "Play the requested video in this chat. Ask if ambiguous.")
                            .toString()
                    }
                }
                val observation = turn.observe(after, epoch, conversation.history(after.app))
                voiceTrace("tool verified ${step.kind}")
                if (step.kind != Kind.WAIT) result(verifiedAction(step))
                observation
            } catch (cancelled: CancellationException) {
                if (live && epoch == turn.epoch && !confirmingPhoto) interruptTools()
                throw cancelled
            } catch (e: Exception) {
                voiceTrace("tool stopped ${e.javaClass.simpleName}")
                val reason = (e as? UserNotice)?.message ?: "Couldn't safely perform that action."
                if (epoch == turn.epoch) {
                    interruptTools()
                    handled = true
                    result(reason)
                }
                JSONObject().put("error", reason).put("stopped", true).toString()
            }
        }
    }

    private suspend fun changePanel(kind: Kind, guard: () -> Unit): String {
        panelTransition = true
        try {
            return showShade(kind, guard)
        } finally {
            panelTransition = false
        }
    }

    private suspend fun reviewPhoto(guard: () -> Unit): String {
        guard()
        if (!photos.hasRecent()) throw UserNotice("There’s no verified photo from this session to delete.")
        val pending = CompletableDeferred<Boolean>()
        confirmingPhoto = true
        review = pending
        reviewPackage = activePackage
        try {
            overlay.review("Delete the photo I just took?", null, { pending.complete(true) },
                { pending.complete(false) }, "Delete", "Keep")
            val approved = withTimeoutOrNull(45_000) { pending.await() } == true
            guard()
            if (!approved) return "Photo kept."
            val outcome = photos.deleteRecent(guard)
            conversation.remember(activePackage, Step(Kind.DELETE_CAPTURE))
            return outcome
        } finally {
            confirmingPhoto = false
            if (review === pending) {
                review = null
                reviewPackage = null
            }
        }
    }

    private suspend fun sendDraft(guard: () -> Unit): String {
        guard()
        if (!live || planner.mode.value != Mode.GEMINI_LIVE || visualPlanning)
            throw UserNotice("Message request expired.")
        val page = readScreen().view
        val send = chatApproval.sendTarget(page) ?: throw UserNotice("The message or chat changed. Please ask again.")
        val after = act(page, send, guard)
        val draft = after.items.singleOrNull { it.editable }
        return if (draft != null && draft.fieldValue.isNullOrBlank() && after.app == page.app)
            "Send pressed. The draft cleared." else "Send pressed. Delivery is unverified."
    }

    private suspend fun screenshot(guard: () -> Unit): String {
        val window = rootInActiveWindow?.windowId ?: throw UserNotice("No visible screen.")
        takingScreenshot = true
        try {
            overlay.hide()
            delay(160)
            guard()
            if (getSystemService(KeyguardManager::class.java).isKeyguardLocked || rootInActiveWindow?.windowId != window)
                throw UserNotice("The screen changed. Screenshot cancelled.")
            // Android owns the image, save notification and secure-window restrictions.
            if (!performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT))
                throw UserNotice("Android couldn’t take a screenshot here.")
            delay(500)
            return "Screenshot requested."
        } finally {
            takingScreenshot = false
        }
    }

    private suspend fun executeLocal(steps: List<Step>, guard: () -> Unit = {}, track: ((List<Step>) -> Unit)? = null): String {
        var summary = "Done."
        for ((index, step) in steps.withIndex()) {
            currentCoroutineContext().ensureActive()
            guard()
            track?.invoke(steps.drop(index))
            voiceTrace("sequence ${index + 1}/${steps.size} ${step.kind}")
            if (getSystemService(KeyguardManager::class.java).isKeyguardLocked)
                throw UserNotice("Unlock your phone first.")
            summary = when (step.kind) {
                Kind.NOTIFICATIONS, Kind.QUICK_SETTINGS, Kind.CLOSE_SHADE -> changePanel(step.kind, guard)
                Kind.SCREENSHOT -> screenshot(guard)
                Kind.SEND_DRAFT -> sendDraft(guard)
                Kind.CAPTURE -> {
                    overlay.busy("Confirm the shot if Camera asks.", ::stop)
                    val saved = photos.capture(guard, useCurrentCamera = step.text != "delete")
                    guard()
                    voiceTrace("camera action completed")
                    conversation.remember(activePackage, Step(Kind.CAPTURE))
                    if (step.text == "delete") reviewPhoto(guard) else saved
                }
                Kind.DELETE_CAPTURE -> reviewPhoto(guard)
                Kind.OPEN -> {
                    val name = openApp(step.text, spoken = live, beforeLaunch = guard)
                        ?: throw UserNotice("No unique app named “${step.text.take(70)}”. Try its launcher name.")
                    "Opened $name."
                }
                Kind.HOME, Kind.PAGE_HOME -> {
                    val page = if (step.text == "phone" || activePackage == packageName && step.kind == Kind.HOME)
                        null else readScreen().view
                    val destination = page?.let { conversation.home(it, step.kind == Kind.PAGE_HOME) }
                    if (page != null && destination?.kind == Kind.TAP) {
                        act(page, destination, guard)
                        "Opened Home."
                    } else {
                        ignoreOwnEventsUntil = SystemClock.uptimeMillis() + 500
                        navigate(Kind.HOME)
                        delay(180)
                        guard()
                        "Phone home requested."
                    }
                }
                Kind.BACK, Kind.RECENTS -> {
                    val previous = rootInActiveWindow?.windowId
                    ignoreOwnEventsUntil = SystemClock.uptimeMillis() + 600
                    navigate(step.kind)
                    voiceTrace("navigation accepted ${step.kind}")
                    for (wait in listOf(90L, 140L, 220L)) {
                        delay(wait)
                        guard()
                        val id = rootInActiveWindow?.windowId
                        if (id != null && id != previous) {
                            voiceTrace("navigation window changed")
                            break
                        }
                    }
                    "Navigation requested."
                }
                Kind.NEW_TAB -> {
                    newTab(guard)
                    "New tab opened."
                }
                Kind.SEARCH -> {
                    var page = readScreen().view
                    if (page.searchField() == null && page.searchButton() == null) {
                        page = awaitView(page, guard) { it.searchField() != null || it.searchButton() != null }
                            ?: throw UnresolvedControl("I couldn’t find a search field.")
                    }
                    if (page.searchField() == null) {
                        val button = page.searchButton() ?: throw UserNotice("Open the search field first.")
                        page = act(page, Step(Kind.TAP, button), guard)
                    }
                    val target = page.searchField() ?: throw UserNotice("Choose a search field first.")
                    submitSearch(page, step.copy(target = target), guard)
                    "Search submitted."
                }
                Kind.INBOX, Kind.OPEN_CHAT, Kind.PLAY_VIDEO -> activateMedia(step, guard)
                Kind.OPEN_RESULT -> openMatchingResult(step.text, guard)
                Kind.RESULT -> selectResult(step.text, conversation, guard)
                Kind.SCROLL_TO -> {
                    conversation.remember(activePackage, step)
                    val reached = scrollUntil(readScreen().view, step.text, guard)
                    if (step.text == "footer" && !reached.hasAnchor("footer")) "Reached the end of the page."
                    else "Reached ${step.text}."
                }
                else -> {
                    var before = readScreen().view
                    var target = localTarget(step, before)
                    for (wait in listOf(160L, 300L, 480L)) {
                        if (target != null) break
                        delay(wait)
                        guard()
                        val fresh = readScreen().view
                        if (fresh.app != before.app) throw UserNotice("The app changed. Please try again.")
                        before = fresh
                        target = localTarget(step, before)
                    }
                    val chosen = target ?: throw UnresolvedControl("I couldn't find that control. Try the visible label.")
                    val after = act(before, chosen, guard)
                    if (chosen.kind == Kind.TAP) conversation.picked(before, chosen.target, after)
                    "Done."
                }
            }
            guard()
            if (step.kind !in setOf(Kind.SCROLL_TO, Kind.CAPTURE, Kind.DELETE_CAPTURE))
                conversation.remember(activePackage, step)
        }
        return summary
    }

    private suspend fun execute(goal: String): String {
        val provider = planner.selected.value
        val steps = conversation.resolve(goal, activePackage)
        if (provider == Provider.LOCAL || steps?.singleOrNull()?.kind in deviceKinds ||
            provider == Provider.GEMINI && steps?.isDirectSequence() == true)
            return executeLocal(steps ?: throw noMatch(goal))
        if (steps != null && steps.isBrowserTask() && isChrome(activePackage))
            return executeLocal(steps)
        val local = steps?.singleOrNull()
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked)
            throw UserNotice("Unlock your phone first.")
        when (local?.kind) {
            Kind.OPEN -> openApp(local.text, spoken = live)?.let {
                conversation.remember(activePackage, local)
                return "Opened $it."
            }
            Kind.BACK, Kind.HOME, Kind.PAGE_HOME, Kind.RECENTS, Kind.SCROLL_TO, Kind.RESULT -> return executeLocal(listOf(local))
            else -> Unit
        }
        val history = conversation.history(activePackage).toMutableList()
        var acted = false
        repeat(8) { index ->
            val before = readScreen().view
            val direct = if (index == 0 && local != null) localTarget(local, before) else null
            val step = direct ?: run {
                overlay.busy("Thinking · Step ${index + 1} of 8", ::stop)
                decodeStep(planner.plan(provider, planRequest(goal, before, history)), before)
            }
            currentCoroutineContext().ensureActive()
            if (step.kind == Kind.STOP) return step.text
            if (step.kind == Kind.DONE) {
                if (isActionRequest(goal) && !acted) throw UserNotice("No phone action was taken.")
                return step.text
            }
            val after = act(before, step) {}
            if (step.kind != Kind.WAIT) {
                acted = true
                conversation.remember(after.app, step, before)
            }
            if (step.kind == Kind.TAP) conversation.picked(before, step.target, after)
            if (direct != null) return "Done."
            history.add(before.describe(step))
        }
        return "Stopped after eight steps. Check the screen before continuing."
    }

    internal class ChangedTarget(val screen: Screen) : Exception()

    internal suspend fun act(before: Screen, step: Step, checkTurn: () -> Unit): Screen {
        before.validate(step)
        chatApproval.observe(before)
        if (step.sensitive && step.kind in setOf(Kind.WAIT, Kind.SCROLL_TO, Kind.NEW_TAB))
            throw UserNotice("Please handle that sensitive step yourself.")
        if (step.kind == Kind.SEARCH) return submitSearch(before, step, checkTurn)
        if (step.kind == Kind.SCROLL_TO) return scrollUntil(before, step.text, checkTurn)
        if (step.kind == Kind.NEW_TAB) return newTab(checkTurn)
        if (step.kind == Kind.WAIT) {
            delay(430)
            checkTurn()
            return readScreen().view.also { if (it.app != before.app) throw UserNotice("The app changed.") }
        }
        val bounds = before.items.getOrNull(step.target)?.bounds
        val geminiLive = live && planner.mode.value == Mode.GEMINI_LIVE && !visualPlanning
        val decision = liveDecision(step, before, geminiLive)
        val message = if (decision == Decision.REVIEW && geminiLive) chatApproval.action(before, step) else null
        val preapproved = message != null && chatApproval.canSkip(message)
        when (decision) {
            Decision.BLOCK -> throw UserNotice("Please handle credentials and permissions yourself.")
            Decision.REVIEW -> if (preapproved) {
                overlay.busy(if (message.send) "Sending to ${message.chat.name}…" else "Entering text…", ::stop, bounds)
                overlay.point(bounds, step.kind)
                delay(160)
            } else {
                checkScreen(before)
                val pending = CompletableDeferred<Boolean>()
                review = pending
                reviewPackage = before.app
                val name = runCatching {
                    packageManager.getApplicationLabel(packageManager.getApplicationInfo(before.app, 0))
                }.getOrDefault(before.app)
                val prompt = message?.prompt(name) ?: "$name · ${before.describe(step)}"
                voiceTrace("review ${step.kind} recognizedChat=${message != null}")
                overlay.review(prompt, bounds, { pending.complete(true) }, ::stop)
                overlay.point(bounds, step.kind)
                try {
                    if (!pending.await()) throw UserNotice("That action was cancelled.")
                } finally {
                    if (review === pending) {
                        review = null
                        reviewPackage = null
                    }
                }
            }
            Decision.RUN -> {
                val status = when (step.kind) {
                    Kind.TYPE -> "Entering text…"
                    Kind.DOWN, Kind.UP -> "Scrolling…"
                    Kind.TAP -> "Tapping ${before.items[step.target].label.take(58)}"
                    Kind.OPEN -> "Opening ${step.text}"
                    else -> "Navigating…"
                }
                overlay.busy(status, ::stop, bounds)
                if (bounds != null) {
                    overlay.point(bounds, step.kind)
                    delay(160)
                }
            }
        }
        currentCoroutineContext().ensureActive()
        checkTurn()
        val current = readScreen()
        var resolved = step.target
        if (current.view != before) {
            if (decision != Decision.RUN || current.view.window != before.window || current.view.app != before.app)
                throw UserNotice("The screen changed. The pending action was cancelled.")
            val scroll = before.rebindScroll(current.view, step)
            if (scroll != null) resolved = scroll
            else if (step.kind in setOf(Kind.UP, Kind.DOWN)) throw ChangedTarget(current.view)
            else if (step.kind !in setOf(Kind.HOME, Kind.BACK, Kind.RECENTS) && !before.sameTarget(current.view, step)) {
                if (live && planner.selected.value.streamsAudio) throw ChangedTarget(current.view)
                throw UserNotice("The target moved. Please try again.")
            }
        }
        // A voice-authorized send never transfers to another target or draft.
        if (message != null) {
            if (!live || planner.mode.value != Mode.GEMINI_LIVE || preapproved && !chatApproval.canSkip(message))
                throw UserNotice("Chat access ended. Please ask again.")
            if (message.send) chatApproval.endTurn()
        }
        ignoreOwnEventsUntil = SystemClock.uptimeMillis() + 760
        when (step.kind) {
            Kind.HOME, Kind.BACK, Kind.RECENTS -> navigate(step.kind)
            Kind.OPEN -> if (openApp(step.text, spoken = live) { checkTurn(); checkScreen(before) } == null)
                throw UserNotice("No unique app named ${step.text}.")
            else -> perform(current.controls[resolved], step)
        }
        if (bounds != null) overlay.acted()
        overlay.busy("Checking the result…", ::stop)
        var after = current.view
        for (wait in listOf(90L, 130L, 230L, 380L, 600L)) {
            delay(wait)
            checkTurn()
            if (rootInActiveWindow == null) continue
            after = readScreen().view
            if (after != current.view && (step.kind != Kind.TYPE || after.items.any { it.fieldValue == step.text })) break
        }
        chatApproval.observe(after)
        if (after == current.view) throw UserNotice("I couldn't verify a change. Stopped to avoid repeating the action.")
        if (step.kind == Kind.TYPE && after.items.none { it.fieldValue == step.text })
            throw UserNotice("I couldn't verify the new text. Please check it.")
        return after
    }

    private fun noMatch(goal: String) = UserNotice(
        "No local match for “${goal.take(80)}”. Try “Open Clock” or “Tap Alarm”."
    )

    private fun checkScreen(expected: Screen) = readScreen().also {
        if (it.view != expected) throw UserNotice("The screen changed. The pending action was cancelled.")
    }

    private fun navigate(kind: Kind) {
        val action = when (kind) {
            Kind.HOME -> GLOBAL_ACTION_HOME
            Kind.BACK -> GLOBAL_ACTION_BACK
            Kind.RECENTS -> GLOBAL_ACTION_RECENTS
            else -> error("Unsupported navigation")
        }
        if (!performGlobalAction(action)) throw UserNotice("Navigation is unavailable.")
    }

    private fun perform(node: AccessibilityNodeInfo, step: Step) {
        val result = when (step.kind) {
            Kind.TAP -> node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Kind.LONG_PRESS -> node.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
            Kind.DOWN -> node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            Kind.UP -> node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            Kind.TYPE -> node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, step.text)
            })
            else -> false
        }
        if (!result) throw UserNotice("The app declined this action.")
    }

    @Suppress("DEPRECATION")
    private fun launcherApps(): Map<AppName, ComponentName> {
        val filter = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(filter, 0)
            .filter { it.activityInfo.packageName != packageName }
            .associate {
                val component = ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                AppName(it.loadLabel(packageManager).toString(), component.packageName) to component
            }
    }

    @Suppress("DEPRECATION")
    private fun visibleIcon(app: AppName): String? {
        val root = rootInActiveWindow ?: return null
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launcher = packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo
        if (launcher == null || launcher.packageName != root.packageName?.toString()) return null
        val icon = root.findAccessibilityNodeInfosByText(app.label).singleOrNull {
            it.isVisibleToUser && it.isClickable && (it.text?.toString() == app.label || it.contentDescription?.toString() == app.label)
        } ?: return null
        return Rect().also(icon::getBoundsInScreen).takeUnless { it.isEmpty }?.flattenToString()
    }

    private suspend fun openApp(name: String, spoken: Boolean = false, beforeLaunch: () -> Unit = {}): String? {
        val launchers = apps?.await() ?: withContext(Dispatchers.IO) { launcherApps() }
        val app = resolveApp(name, launchers.keys.toList(), spoken) ?: return null
        currentCoroutineContext().ensureActive()
        beforeLaunch()
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) throw UserNotice("Unlock the phone first.")
        overlay.busy("Opening ${app.label}…", ::stop)
        val icon = visibleIcon(app)
        if (icon != null) {
            overlay.point(icon, Kind.OPEN)
            delay(160)
            beforeLaunch()
            if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) throw UserNotice("Unlock the phone first.")
        }
        // A newly opened pager can dispatch its initial scroll after the launch animation.
        // Ignore only its layout event. A real tap in the new app still cancels the task.
        openingApp = app.packageName
        layoutUntil = SystemClock.uptimeMillis() + 2_000
        ignoreOwnEventsUntil = SystemClock.uptimeMillis() + 220
        startActivity(Intent.makeMainActivity(launchers.getValue(app)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        if (icon != null) overlay.acted()
        voiceTrace("launch requested")
        repeat(20) {
            delay(100)
            if (rootInActiveWindow?.packageName?.toString() == app.packageName) {
                layoutUntil = SystemClock.uptimeMillis() + 850
                voiceTrace("launch verified")
                return app.label
            }
        }
        throw UserNotice("Couldn’t verify that ${app.label} opened.")
    }
}
