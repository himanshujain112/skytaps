package io.github.himanshujain112.skytaps.control

import io.github.himanshujain112.skytaps.chat.UserNotice

internal val messagingApps = setOf("com.whatsapp", "com.whatsapp.w4b", "com.google.android.apps.messaging",
    "com.android.messaging", "com.samsung.android.messaging", "org.thoughtcrime.securesms", "org.telegram.messenger")

private val inboxRequest = Regex("""(?:open|show|go to|tap|click)(?: on)? (?:the |my )?(?:chats?|inbox|direct messages?|dms|dm|message requests inbox)(?: tab| section)?""")
private val inboxNames = setOf("action_bar_inbox_button", "direct_inbox", "direct_inbox_button", "inbox_button",
    "tab_direct", "tab_chats", "messages_tab", "direct_tab", "chat_tab")
private val inboxLabel = Regex("""(?:direct|direct inbox|direct messages?|messenger|messages|inbox|chats|dms)(?: (?:tab|button))?(?: \d+(?: unread| new)?(?: messages?)?)?""")
private val ordinalChat = Regex("""(?:open|tap|select|go to|click)(?: on)? (?:the |my )?(first|second|third|fourth|fifth|last|top|1st|2nd|3rd|4th|5th) (?:chat|conversation|thread)(?: in (?:the )?list)?""")
private val playVideo = Regex("""(?:play|watch|open) (?:the |that |this |a )?(?:(first|last|latest|most recent) )?(?:video|vid)(?: in (?:(?:this|the|that) chat|it))?""")
private val rowNames = setOf("contact_row_container", "conversation_row", "conversation_row_container",
    "conversation_list_item", "conversation_list_item_view", "conversation_item", "chat_item",
    "chat_row", "thread_row", "dialog_cell", "conversations_row", "conversation_container")
private val playNames = setOf("video_play", "play_video", "video_play_button", "media_play_button",
    "video_thumbnail", "video_preview", "video_play_overlay", "video_message")
private val excluded = Regex("""\b(archived|stories|status|channels|calls|broadcast|new chat|compose|drafts|requests|sponsored|advertisement)\b""")
private val videoLabel = Regex("""\b(play video|play the video|video message|video clip)\b""")
private val notVideo = Regex("""\b(call|download|record|audio|voice|pause|delete|forward|share|camera|ad)\b""")

internal fun mediaCommand(text: String): Step? {
    val value = canonical(text)
    if (inboxRequest.matches(value)) return Step(Kind.INBOX)
    ordinalChat.matchEntire(value)?.let { return Step(Kind.OPEN_CHAT, text = it.groupValues[1]) }
    playVideo.matchEntire(value)?.let { return Step(Kind.PLAY_VIDEO, text = it.groupValues[1]) }
    return null
}

internal fun Screen.inboxButton(): Int? {
    val choices = items.indices.filter { i ->
        val item = items[i]
        val label = canonical(item.label)
        val id = item.viewId.substringAfterLast('/')
        safeButton(i) && (inboxLabel.matches(label) ||
            item.viewId.startsWith("$app:id/") && id in inboxNames && label.isBlank())
    }
    return choices.singleOrNull { items[it].viewId.substringAfterLast('/') in inboxNames } ?: choices.singleOrNull()
}

private fun Screen.safeButton(index: Int): Boolean {
    val item = items[index]
    return item.clickable && !item.editable && !item.link && item.box() != null &&
        decide(Step(Kind.TAP, index), this) == Decision.RUN
}

internal fun Screen.chatRow(rank: String): Int? {
    if (items.any { it.editable && !isSearchField(it) }) return null
    val candidates = items.indices.filter { i ->
        val item = items[i]
        if (!safeButton(i) || item.label.isBlank() || excluded.containsMatchIn(canonical(item.label))) return@filter false
        val box = item.box()!!
        (item.viewId.startsWith("$app:id/") && item.viewId.substringAfterLast('/') in rowNames) ||
            (app in messagingApps && item.row != null && box.width > box.height * 2 && items.any { it.scrollable })
    }.sortedBy { items[it].box()!!.top }.distinctBy { items[it].bounds }
    val index = when (rank) {
        "top", "first", "1st" -> 0
        "second", "2nd" -> 1
        "third", "3rd" -> 2
        "fourth", "4th" -> 3
        "fifth", "5th" -> 4
        "last" -> candidates.lastIndex
        else -> return null
    }
    return candidates.getOrNull(index)
}

internal fun Screen.videoButton(rank: String): Int? {
    val candidates = items.indices.filter { i ->
        val item = items[i]
        val label = canonical(item.label)
        val id = item.viewId.substringAfterLast('/')
        if (!safeButton(i) || notVideo.containsMatchIn(label)) return@filter false
        id in playNames || videoLabel.containsMatchIn(label) ||
            (app in messagingApps && (label == "video" || label.startsWith("video ") && label.any(Char::isDigit)))
    }.sortedBy { items[it].box()!!.top }.distinctBy { items[it].bounds }
    return when (rank) {
        "first" -> candidates.firstOrNull()
        "last", "latest", "most recent" -> candidates.lastOrNull()
        else -> candidates.singleOrNull()
    }
}

/** No input was dispatched for this step. Live can continue from a fresh observation. */
internal class UnresolvedControl(val hint: String) : Exception(hint)

internal fun List<Step>.videoAfterChat(step: Step, before: Screen, after: Screen): Step? {
    if (size != 2 || first().kind != Kind.OPEN_CHAT || last().kind != Kind.PLAY_VIDEO ||
        step.kind != Kind.TAP || before.app != after.app || before == after) return null
    return last().takeIf { after.items.any { it.editable && !isSearchField(it) } &&
        before.items.none { it.editable && !isSearchField(it) } }
}

internal suspend fun PhoneService.activateMedia(step: Step, guard: () -> Unit): String {
    fun match(view: Screen) = when (step.kind) {
        Kind.INBOX -> view.inboxButton()
        Kind.OPEN_CHAT -> view.chatRow(step.text)
        else -> view.videoButton(step.text)
    }
    val hint = when (step.kind) {
        Kind.INBOX -> "I couldn’t identify the inbox on this screen."
        Kind.OPEN_CHAT -> "Which conversation should I open?"
        else -> "Which video should I play?"
    }
    val page = awaitView(readScreen().view, guard) { match(it) != null } ?: throw UnresolvedControl(hint)
    val index = match(page) ?: throw UnresolvedControl(hint)
    val after = act(page, Step(Kind.TAP, index), guard)
    if (step.kind != Kind.PLAY_VIDEO) {
        if (after.app != page.app) throw UserNotice("The chat app changed.")
        return if (step.kind == Kind.INBOX) "Inbox opened." else "Chat opened."
    }
    // A thumbnail can open a viewer that still needs a separate Play action.
    val pause = after.items.any { it.clickable && canonical(it.label) in setOf("pause", "pause video") }
    if (!pause && after.app == page.app && after.items.none { it == page.items[index] }) {
        val play = after.items.indices.singleOrNull { i ->
            canonical(after.items[i].label) in setOf("play", "play video") && after.safeButton(i)
        }
        if (play != null) act(after, Step(Kind.TAP, play), guard)
    }
    return if (pause) "Video playing." else "Video playback requested."
}
