package io.github.himanshujain112.skytaps.control

import io.github.himanshujain112.skytaps.chat.UserNotice
import org.junit.Assert.*
import org.junit.Test

class BrowserActionsTest {
    private val query = "otter games"
    private val box = Item("Search", true, true, false, "0 0 200 40", "browser:id/url_bar", "focused", query)
    private val link = Item("Otter Games", true, false, false, "0 50 200 100", "link", link = true)
    private val typing = Screen("com.android.chrome", 2, listOf(box))
    private val results = typing.copy(items = listOf(box.copy(state = ""), link))

    @Test fun chromeSearchAndOpenUsesTheSubjectInsteadOfTryingToLaunchItAsAnApp() {
        for (words in listOf("Open Chrome, search Google and open the current cricket score.",
            "open chrome search google and open the current cricket score",
            "open Chrome and search Google for current cricket score then open it",
            "Open Google Chrome. Search on Google and open the current cricket score")) {
            val steps = requireNotNull(localSequence(words))
            assertTrue(words, steps.isDirectSequence())
            assertEquals(words, listOf(Kind.OPEN, Kind.SEARCH, Kind.OPEN_RESULT), steps.map { it.kind })
            assertEquals(listOf("current cricket score", "current cricket score"), steps.drop(1).map { it.text })
        }
        assertEquals("Google Maps", localSequence("search Google Maps")!!.single().text)
        assertEquals("open source tools", localSequence("search open source tools")!!.single().text)
        assertEquals("search Google and open the score", localSequence("type search Google and open the score")!!.single().text)
    }

    @Test fun liveScoreResultNeedsStrongNonSponsoredEvidenceAndAmbiguityStaysVisible() {
        val page = results.copy(items = listOf(link.copy(label = "Live Cricket Scores, Results and Schedule"),
            link.copy(label = "Live Football Scores"), link.copy(label = "Cricket highlights"),
            link.copy(label = "Sponsored Live Cricket Scores"), link.copy(label = "Live cricket scores archive")))
        assertEquals(listOf(0), page.matchingLinks("current cricket score"))
        assertEquals(2, page.copy(items = page.items + link.copy(label = "Latest Cricket Score – India"))
            .matchingLinks("current cricket score").size)
    }

    @Test fun recognizesWholeTaskWithoutSearchingForTrailingInstructions() {
        for (words in listOf("open a new tab, search otter games and open it.",
            "open a new tab search otter games and open it",
            "open a new tab and then search for otter games then open it",
            "Open a new tab. Search otter games, and open the matching result.")) {
            val steps = localSequence(words)!!
            assertTrue(steps.isBrowserTask())
            assertEquals(listOf(Kind.NEW_TAB, Kind.SEARCH, Kind.OPEN_RESULT), steps.map { it.kind })
            assertEquals(listOf(query, query), steps.drop(1).map { it.text })
        }
        assertEquals("bread and butter", localSequence("search for bread and butter")!!.single().text)
        assertEquals("search otter games and open it", localSequence("type search otter games and open it")!!.single().text)
        assertFalse(localSequence("open chrome and tap alarm")!!.isBrowserTask())
        assertEquals(Kind.NEW_TAB, localCommand("Open a new tab")?.kind)
    }

    @Test fun permitsOnlySearchFieldsAndNeverReturnsPreviousText() {
        val request = """{"action":"search","target":0,"text":"otter games"}"""
        assertEquals(Kind.SEARCH, decodeStep(request, typing).kind)
        assertTrue(typing.observation().getJSONArray("controls").getJSONObject(0).getBoolean("search"))
        assertFalse(typing.observation().toString().contains(query))
        for (bad in listOf(box.copy(viewId = "account", label = "Message"), link)) {
            assertThrows(UserNotice::class.java) { decodeStep(request, typing.copy(items = listOf(bad))) }
        }
        assertThrows(UserNotice::class.java) { decodeStep(request.replace(query, "x\\ny"), typing) }
    }

    @Test fun onlyAnActualBrowserAddressBarCanIgnoreUnrelatedPagePrompts() {
        val address = box.copy(viewId = "com.android.chrome:id/url_bar", label = "Address bar")
        val page = typing.copy(items = listOf(address, link.copy(label = "Sign in", clickable = false)))
        val step = Step(Kind.TYPE, 0, query)
        assertEquals(Decision.RUN, decide(step, page))
        assertEquals(Decision.REVIEW, decide(step.copy(sensitive = true), page))
        assertEquals(Decision.BLOCK, decide(step, page.copy(app = "other")))
        assertEquals(Decision.BLOCK, decide(step, page.copy(items = listOf(address.copy(label = "Password")))))
    }

    @Test fun typingOrAutocompleteDoesNotMeanTheResultsAreOpen() {
        assertFalse(typing.changedAfterSearch(typing, query))
        assertFalse(typing.copy(items = listOf(box, link)).changedAfterSearch(typing, query))
        assertFalse(results.copy(app = "other").changedAfterSearch(typing, query))
        assertTrue(results.changedAfterSearch(typing, query))
        assertEquals(1, results.matchingLinks(query).single())
        assertTrue(results.matchingLinks("otter").isEmpty())
        assertNull(results.copy(items = listOf(link, link)).matchingLinks(query).singleOrNull())
        assertTrue(results.copy(items = listOf(link.copy(link = false))).matchingLinks(query).isEmpty())
        assertTrue(results.copy(items = listOf(link, link.copy(label = "Sponsored"))).matchingLinks(query).isEmpty())
    }

    @Test fun noApprovalOrControlCanBeReusedAfterATargetMoves() {
        val tap = Step(Kind.TAP, 1)
        assertTrue(results.sameTarget(results.copy(items = results.items + link.copy(label = "Time")), tap))
        assertFalse(results.sameTarget(results.copy(window = 3), tap))
        assertFalse(results.sameTarget(results.copy(items = listOf(box, link.copy(bounds = "0 20 40 60"))), tap))
        assertFalse(results.sameTarget(results, tap.copy(sensitive = true)))
    }
}
