package io.github.himanshujain112.skytaps.control

import org.junit.Assert.*
import org.junit.Test

class ChatControlsTest {
    private val app = "com.whatsapp"
    private fun item(name: String, id: String, y: Int) =
        Item(name, true, false, false, "0 $y 1000 ${y + 80}", "$app:id/$id")
    private val inbox = Screen(app, 1, listOf(
        item("Archived", "conversation_row", 2), item("Second", "conversation_row", 190),
        item("First", "contact_row_container", 100), item("Search", "search", 0)))
    private val thread = Screen(app, 2, listOf(
        item("Message", "entry", 1600).copy(editable = true),
        item("Voice message", "play_audio", 460),
        item("Play video", "video_play", 280)))

    @Test fun instagramLaunchComesBeforeInboxAndOnlyUnfinishedActionsNeedVision() {
        val instagram = AppName("Instagram", "com.instagram.android")
        for (words in listOf("Open Instagram and open chat", "open Instagram open chat",
            "open Instagram, then go to my DMs", "Open Instagram and open messages", "Open Insta and open inbox")) {
            val plan = requireNotNull(localSequence(words))
            assertTrue(words, plan.isDirectSequence())
            assertEquals(listOf(Kind.OPEN, Kind.INBOX), plan.map { it.kind })
            assertEquals(instagram, resolveApp(plan.first().text, listOf(instagram), true))
            assertEquals("Open the chat inbox in the current app", plan.drop(1).visualRemainder())
        }
        assertEquals(LaunchRequest("Instagram", "check my unread conversations"),
            launchRequest("Open Instagram and check my unread conversations"))
        assertNull(launchRequest("Type open Instagram and open chat"))
        assertNull(launchRequest("Search for Instagram and open chat"))
        assertEquals(Kind.OPEN, localCommand("open messages")?.kind)
    }

    @Test fun inboxUsesAnUnambiguousNativeControlNotAProfileOrSendButton() {
        val page = Screen("com.instagram.android", 1, listOf(
            item("Send message", "send", 0), item("Direct messages, 3 unread", "tab_direct", 100),
            item("Message", "profile", 150)))
        assertEquals(1, page.inboxButton())
        assertNull(page.copy(items = page.items + page.items[1].copy(bounds = "1 1 99 99")).inboxButton())
        assertNull(page.copy(items = page.items.take(1)).inboxButton())
    }

    @Test fun opensTheTopConversationThenResolvesTheVideoOnTheNewScreen() {
        for (voice in listOf("open the first chat and play the video", "Open first chat, then play video.",
            "select the 1st conversation and then watch the video")) {
            val steps = requireNotNull(localSequence(voice))
            assertTrue(steps.isDirectSequence())
            assertEquals(listOf(Kind.OPEN_CHAT, Kind.PLAY_VIDEO), steps.map { it.kind })
            assertEquals(2, inbox.chatRow(steps.first().text))
            assertNull(inbox.videoButton(""))
            assertEquals(2, thread.videoButton(""))
            val tap = Step(Kind.TAP, 2)
            assertEquals(steps.last(), steps.videoAfterChat(tap, inbox, thread))
            assertNull(steps.videoAfterChat(tap, inbox, inbox))
            assertNull(steps.videoAfterChat(tap, inbox, thread.copy(app = "another.app")))
        }
    }

    @Test fun avoidsAmbiguousOrDangerousTargetsAndRespectsOrder() {
        assertEquals(1, inbox.chatRow("second"))
        assertNull(inbox.copy(app = "example.bank").chatRow("first"))
        assertNull(thread.chatRow("first"))
        val videos = thread.copy(items = thread.items + item("Play video", "video_play", 500))
        assertNull(videos.videoButton(""))
        assertEquals(3, videos.videoButton("latest"))
        for (label in listOf("Delete video", "Video call", "Download video", "Play audio", "Share video")) {
            assertNull(thread.copy(items = listOf(item(label, "video_play", 80))).videoButton(""))
        }
        assertEquals(Kind.TYPE, localSequence("type open first chat and play video")!!.single().kind)
        assertNull(mediaCommand("don't play the video"))
    }
}
