package io.github.himanshujain112.skytaps.control

import io.github.himanshujain112.skytaps.chat.UserNotice
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PhoneTurnTest {
    private var now = 1_000L
    private val turn = PhoneTurn { now }
    private val screen = Screen("test.app", 1, listOf(Item("Alarm", true, false, false, "4 5 7 9", "clock_id")))
    private fun revision() = JSONObject(turn.observe(screen, turn.epoch)).getInt("revision")

    @Test fun partialSequenceReturnsRemainingInstructionsAndFreshControlsWithoutReplayingTheLaunch() {
        turn.begin()
        val next = JSONObject(turn.continueFrom(screen, turn.epoch, 2, listOf("open_result"), listOf("SEARCH")))
        assertFalse(next.getBoolean("completed"))
        assertEquals("open_result", next.getJSONArray("remaining").getString(0))
        assertEquals(2, next.getInt("stepsCompleted"))
        assertTrue(turn.hasActed)
        assertEquals(Kind.TAP, turn.consume(action(next.getInt("revision")), screen).kind)
        assertThrows(UserNotice::class.java) { turn.consume(action(next.getInt("revision")), screen) }
    }
    private fun action(id: Int) = JSONObject().put("revision", id).put("action", "tap").put("target", 0)

    @Test fun aModelCannotStartItsOwnTask() {
        assertThrows(UserNotice::class.java) { revision() }
        turn.begin()
        assertThrows(UserNotice::class.java) { turn.consume(action(0), screen) }
    }

    @Test fun controlsExpireOnUseAndOnScreenChanges() {
        turn.begin()
        val first = revision()
        assertEquals(Kind.TAP, turn.consume(action(first), screen).kind)
        assertThrows(UserNotice::class.java) { turn.consume(action(first), screen) }
        val second = revision()
        assertThrows(UserNotice::class.java) { turn.consume(action(second), screen.copy(window = 2)) }
        assertThrows(UserNotice::class.java) { turn.consume(action(second), screen) }
    }

    @Test fun interruptionInvalidatesEvenAnIdenticalScreen() {
        turn.begin()
        val firstTurn = turn.epoch
        val id = revision()
        turn.end()
        turn.begin()
        revision()
        assertThrows(UserNotice::class.java) { turn.check(firstTurn) }
        assertThrows(UserNotice::class.java) { turn.consume(action(id), screen) }
    }

    @Test fun limitsApplyToTimeAndActionCount() {
        turn.begin()
        repeat(8) { turn.consume(action(revision()), screen) }
        assertThrows(UserNotice::class.java) { turn.consume(action(revision()), screen) }
        turn.begin()
        val last = revision()
        now += 180_001
        assertThrows(UserNotice::class.java) { turn.consume(action(last), screen) }
    }

    @Test fun changedSuggestionsRequestANewDecisionWithoutEndingTheTurn() {
        turn.begin()
        val id = revision()
        val updated = screen.copy(items = listOf(screen.items.first().copy(label = "New suggestion")))
        assertTrue(turn.requiresObservation(action(id), updated))
        val next = JSONObject(turn.refresh(updated, turn.epoch)).getInt("revision")
        assertNotEquals(id, next)
        assertTrue(turn.requiresObservation(action(id), updated))
        assertFalse(turn.requiresObservation(action(next), updated))
        val numeric = action(next).put("revision", next.toDouble()).put("target", 0.0)
        assertEquals(Kind.TAP, turn.consume(numeric, updated).kind)
    }

    @Test fun directResultAnswersDuplicatesOnlyForTheSameRecentUtterance() {
        turn.begin()
        val result = """{"completed":true}"""
        turn.finish(result, turn.epoch)
        assertFalse(turn.active)
        assertEquals(result, turn.finishedResult())
        assertThrows(UserNotice::class.java) { turn.consume(action(1), screen) }
        now += 12_001
        assertNull(turn.finishedResult())
        turn.begin()
        turn.finish(result, turn.epoch)
        turn.begin()
        assertNull(turn.finishedResult())
    }

    @Test fun aLateToolCannotReuseAnotherOperationOrANewUtterance() {
        turn.begin()
        turn.finish("verified", turn.epoch, Kind.NOTIFICATIONS)
        assertNull(turn.finishedResult("observe"))
        assertNull(turn.finishedResult("launch"))
        assertEquals("verified", turn.finishedResult("notifications"))
        turn.newSpeech()
        assertNull(turn.finishedResult("notifications"))
    }

    @Test fun initialScrollUsesLocalGeometryInsteadOfStaleModelIds() {
        val feed = screen.copy(items = screen.items + Item("Feed", false, false, true, "0 10 100 400", "feed"))
        val down = JSONObject().put("action", "down").put("target", 0).put("revision", 100)
        turn.begin(feed.app, feed.window)
        assertNull(turn.initialNavigation(down, feed.copy(window = 7), turn.epoch))
        assertNull(turn.initialNavigation(action(1), feed, turn.epoch))
        assertEquals(Step(Kind.DOWN, 1), turn.initialNavigation(down, feed, turn.epoch))
        assertNull(turn.initialNavigation(down, feed, turn.epoch))
        turn.begin(feed.app, feed.window)
        assertEquals(Step(Kind.SCROLL_TO, text = "footer"), turn.initialNavigation(
            JSONObject().put("action", "scroll_until").put("text", "Footer"), feed, turn.epoch))
        turn.begin(feed.app, feed.window)
        turn.observe(feed, turn.epoch)
        assertNull(turn.initialNavigation(down, feed, turn.epoch))
    }

    @Test fun aWindowBoundFirstNavigationNeverAuthorizesScreenTargetsOrDuplicates() {
        for (kind in listOf(Kind.HOME, Kind.BACK, Kind.RECENTS)) {
            turn.begin(screen.app, screen.window)
            val args = JSONObject().put("action", kind.name.lowercase())
            assertNull(turn.initialNavigation(args, screen.copy(app = "another"), turn.epoch))
            assertNull(turn.initialNavigation(JSONObject(args.toString()).put("sensitive", true), screen, turn.epoch))
            assertNull(turn.initialNavigation(JSONObject().put("action", "type").put("target", 0), screen, turn.epoch))
            assertEquals(Step(kind), turn.initialNavigation(args, screen, turn.epoch))
            assertNull(turn.initialNavigation(args, screen, turn.epoch))
        }
    }

    @Test fun directLaunchInvalidatesThePreviousScreenAndConsumesOneAction() {
        turn.begin()
        val id = revision()
        turn.launched(turn.epoch)
        assertTrue(turn.hasActed)
        assertTrue(turn.requiresObservation(action(id), screen.copy(app = "new.app")))
        assertThrows(IllegalStateException::class.java) { turn.launched(turn.epoch) }
        repeat(7) { turn.consume(action(revision()), screen) }
        assertThrows(UserNotice::class.java) { turn.consume(action(revision()), screen) }
    }

    @Test fun recoveringAnObservationCannotCrossAppsOrLoopForever() {
        turn.begin()
        val id = revision()
        assertThrows(UserNotice::class.java) { turn.requiresObservation(action(id), screen.copy(app = "other")) }
        repeat(3) { turn.refresh(screen, turn.epoch) }
        assertThrows(UserNotice::class.java) { turn.refresh(screen, turn.epoch) }
    }
}
