package io.github.himanshujain112.skytaps.control

import io.github.himanshujain112.skytaps.chat.UserNotice
import org.junit.Assert.*
import org.junit.Test

class ConversationTest {
    private var now = 12L
    private val memory = Conversation { now }
    private val home = Item("Home", true, false, false, "10 30 65 85", "button", link = true)
    private val page = Screen("com.android.chrome", 2, listOf(home))
    private val main = Item("Article", false, false, true, "0 200 720 1536", "feed", directions = "up down")
    private val carousel = main.copy(label = "News", directions = "left right", bounds = "0 20 720 155")
    private val links = page.copy(items = listOf(home.copy(label = "Second", bounds = "0 560 720 660"), home.copy(label = "First")))

    @Test fun distinguishesWebsiteFromPhoneAndRemembersAClarification() {
        assertEquals(Kind.HOME, localCommand("Go home")?.kind)
        assertEquals("phone", localCommand("Go to my phone's home screen")?.text)
        assertEquals(Kind.PAGE_HOME, localCommand("Go to the homepage")?.kind)
        assertThrows(UserNotice::class.java) { memory.home(page, false) }
        assertEquals(Kind.PAGE_HOME, memory.resolve("the website", page.app)?.single()?.kind)
        memory.remember(page.app, Step(Kind.SEARCH, text = "otter games"))
        assertEquals(Step(Kind.TAP, 0), memory.home(page, false))
        assertEquals(Kind.HOME, memory.home(Screen("clock", 3, listOf(main)), false).kind)
        assertThrows(UserNotice::class.java) { memory.home(page.copy(items = listOf(home, home)), true) }
    }

    @Test fun selectsVerticalViewportRegardlessOfTreeOrderAndAvoidsHorizontalRows() {
        for (items in listOf(listOf(carousel, main), listOf(main, carousel))) {
            val view = page.copy(items = items)
            assertEquals(main, items[localTarget(localCommand("scroll")!!, view)!!.target])
        }
        assertNull(page.copy(items = listOf(carousel)).verticalTarget(Kind.DOWN))
        assertNull(page.copy(items = listOf(main.copy(directions = "up"))).verticalTarget(Kind.DOWN))
        assertEquals(0, page.copy(items = listOf(main)).verticalTarget(Kind.UP))
        assertEquals(1, page.copy(items = listOf(carousel.copy(directions = ""), main)).verticalTarget(Kind.DOWN))
    }

    @Test fun followUpsAreBoundToTheActiveAppAndExpire() {
        val goal = Step(Kind.SCROLL_TO, text = "footer")
        for (phrase in listOf("scroll to the footer", "go to footer", "scroll all the way down to the footer of the page"))
            assertEquals(goal, localCommand(phrase))
        memory.remember(page.app, goal)
        assertEquals(listOf(goal), memory.resolve("keep going", page.app))
        assertNull(memory.resolve("keep going", "other.app"))
        memory.remember(page.app, goal)
        now += 121_000
        assertNull(memory.resolve("keep going", page.app))
        memory.remember(page.app, Step(Kind.TYPE, text = "private draft"))
        assertFalse(memory.history(page.app).toString().contains("private draft"))
        memory.reset()
        assertTrue(memory.history(page.app).isEmpty())
    }

    @Test fun canReacquireTheSameScrollContainerAfterLayoutButNeverAnotherWindow() {
        val before = page.copy(items = listOf(main))
        val now = before.copy(items = listOf(home, main))
        val down = Step(Kind.DOWN, 0)
        assertEquals(1, before.rebindScroll(now, down))
        assertNull(before.rebindScroll(now.copy(window = 8), down))
        assertNull(before.rebindScroll(now.copy(items = listOf(main, main)), down))
        assertNull(before.rebindScroll(now, down.copy(sensitive = true)))
        assertNull(before.rebindScroll(now, Step(Kind.TAP, 0)))
    }

    @Test fun resultOrderUsesTheScreenAndCorrectionsNeedAnUnambiguousPair() {
        assertEquals(Step(Kind.RESULT, text = "second"), localCommand("Open the second one"))
        assertEquals(Step(Kind.RESULT, text = "other"), localCommand("No, the other one"))
        assertEquals(0, links.resultTarget("second"))
        assertEquals(1, links.resultTarget("first"))
        assertNull(links.resultTarget("other"))
        memory.picked(links, 0, page)
        assertEquals(1, links.resultTarget("other", memory.choice?.position))
        assertNull(links.copy(items = links.items + home).resultTarget("other", 1))
        assertNull(links.copy(items = links.items + home.copy(label = "Sponsored")).resultTarget("first"))
        assertNull(links.copy(items = listOf(home.copy(label = "Delete"))).resultTarget("first"))
        memory.enter("other.app")
        assertNull(memory.choice)
    }

    @Test fun untrustedToolClaimsDoNotAuthorizeArbitraryLongPressOrNavigation() {
        assertThrows(UserNotice::class.java) { decodeStep("""{"action":"long_press","target":0}""", page) }
        val button = page.copy(items = listOf(home.copy(longClickable = true)))
        assertEquals(Decision.REVIEW, decide(Step(Kind.LONG_PRESS, 0), button))
        assertThrows(UserNotice::class.java) { decodeStep("""{"action":"scroll_until","text":""}""", page) }
        assertEquals(Kind.SCROLL_TO, decodeStep("""{"action":"scroll_until","text":"footer"}""", page).kind)
        assertTrue(isActionRequest("Please find the next match"))
        assertFalse(isActionRequest("What can I do here?"))
    }
}
