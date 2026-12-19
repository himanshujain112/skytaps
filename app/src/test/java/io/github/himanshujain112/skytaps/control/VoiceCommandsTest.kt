package io.github.himanshujain112.skytaps.control

import io.github.himanshujain112.skytaps.chat.UserNotice
import org.junit.Assert.*
import org.junit.Test

class VoiceCommandsTest {
    private val chrome = AppName("Chrome", "com.android.chrome")
    private val clock = AppName("Clock", "com.android.deskclock")
    private val apps = listOf(chrome, clock, AppName("Maps", "com.google.android.apps.maps"),
        AppName("YouTube", "com.google.android.youtube"))
    private val hints = SpeechHints(apps)

    @Test fun offlineGrammarIncludesCameraAndScreenAndRefusesUnrelatedCorrections() {
        assertTrue("take a screen shot" in hints.grammar)
        assertTrue("click a photo in camera" in hints.phrases(false))
        assertEquals("take a screen shot", hints.choose("take a screen short", "take a screen shot", .98))
        assertEquals("click a picture", hints.choose("click a pick", "click a picture", .94))
        assertEquals("click a photo in camera", hints.choose("click a vote or in camera", "click a photo in camera", .99))
        assertEquals("click on the camera", hints.choose("click on the camera", "click a photo in camera", .99))
        assertEquals("click a camera icon", hints.choose("click a camera icon", "click a photo in camera", .99))
        assertEquals("click a photo in camera", hints.choose("click a photo in camera", "open camera", 1.0))
        assertEquals("take a screen short", hints.choose("take a screen short", "take a screen shot", .68))
        assertEquals("type take a screenshot", hints.choose("type take a screenshot", "take a screenshot", .96))
        assertEquals("don't click a photo", hints.choose("don't click a photo", "click a photo", .95))
    }

    @Test fun cameraAlternativesNeedIndependentEvidenceAndMustPreserveNonCaptureRequests() {
        val command = "open camera and click a picture"
        assertEquals(command, hints.choose(listOf("open camera and clear picture", command), command, .97))
        assertEquals(command, hints.choose(listOf("when camera and click a picture"), "[unk] $command", .98))
        for (first in listOf("open camera", "delete a picture", "search camera and click a picture",
            "don't take a photo", "type take a photo", "stop")) {
            assertEquals(first, hints.choose(listOf(first, command), command, .99))
        }
    }

    @Test fun resolvesSpokenChromeButNeverOverridesAnotherApp() {
        assertEquals(chrome, resolveApp("groom", apps, true))
        assertNull(resolveApp("groom", apps, false))
        assertEquals(chrome, resolveApp("Google Chrome", apps, false))
        val groom = AppName("Groom", "example.groom")
        assertEquals(groom, resolveApp("Groom", apps + groom, true))
        assertNull(resolveApp("Groom", apps + groom + groom.copy(packageName = "other.groom"), true))
        assertNull(resolveApp("groom", listOf(clock), true))
        assertNull(resolveApp("some unknown app", apps, true))
    }

    @Test fun aFreeFormLaunchMustBeGroundedInAWholeAppName() {
        assertTrue(chrome.mentionedIn("Could you go into Google Chrome and look this up?"))
        assertTrue(apps.last().mentionedIn("Take me to YouTube."))
        assertFalse(chrome.mentionedIn("Find a monochrome image"))
        assertFalse(clock.mentionedIn("Take me to the browser"))
    }

    @Test fun useAlternativeRecognitionAndAliasesForLauncherNames() {
        assertEquals("Open Chrome", hints.draft(listOf("open groom", "open Chrome")))
        assertEquals("Open YouTube", hints.draft(listOf("Launch you tube.")))
        assertEquals("Open Maps", hints.draft(listOf("Could you open the Google Maps app?")))
        assertEquals("type groom", hints.draft(listOf("type groom", "open chrome")))
        assertEquals("open Chrome", hints.choose("open rome", "open chrome", .92))
        assertEquals("open clock", hints.choose("open clock", "open chrome", .95))
        assertEquals("open rome", hints.choose("open rome", "open chrome", .3))
    }

    @Test fun preserveFreeSpeechAndNeverTreatAnUncertainPhraseAsAnAction() {
        listOf("type open chrome", "search for chrome", "open chrome and search for weather",
            "call Alice", "cancel", "stop listening").forEach {
            assertEquals(it, hints.choose(it, "open chrome", .9))
        }
        assertEquals("open unknown", hints.choose("open unknown", "open [unk]", .99))
        assertEquals("open clock", hints.choose("open clock", "tap alarm", .99))
    }

    @Test fun canRecoverShortNavigationButNotOverrideAnInstruction() {
        assertEquals("go back", hints.choose("go bag", "go back", .99))
        assertEquals("go back", hints.choose("to mark", "go back", .95))
        assertEquals("go bag", hints.choose("go bag", "go back", .65))
        assertEquals("go home", hints.choose("go home", "go back", .99))
        assertEquals("type back", hints.choose("type back", "go back", .99))
        assertEquals("open clock and tap timer", hints.choose("open clock and tab tyler", "open clock and tap timer", .98))
        assertEquals("open clock and type pause", hints.choose("open clock and type pause", "open clock and tap timer", .98))
    }

    @Test fun compoundCommandsPreserveOrderAndPayload() {
        val sequence = localSequence("Please open Clock, then tap on Alarm and scroll down")!!
        assertEquals(listOf(Kind.OPEN, Kind.TAP, Kind.DOWN), sequence.map { it.kind })
        assertEquals("Alarm", sequence[1].text)
        val search = localSequence("open Google Chrome and search for Android updates")!!
        assertEquals(Kind.SEARCH, search.last().kind)
        assertEquals("Android updates", search.last().text)
        assertEquals("Open Chrome and tap something!", localSequence("type Open Chrome and tap something!")!!.single().text)
        assertNull(localSequence("tell me a joke"))
        assertNull(localSequence(List(9) { "go home" }.joinToString(" then ")))
    }

    @Test fun matchingUsesOneVisibleControlAndDoesNotGuessDestructiveLabels() {
        val button = Item("Alarm", true, false, false, "10 20 30 40", "id")
        val field = button.copy(label = "Search", editable = true, state = "focused")
        val screen = Screen("app", 1, listOf(button, field))
        assertEquals(0, localTarget(localCommand("Tap the alarm tab")!!, screen)?.target)
        assertEquals(1, localTarget(localCommand("type test")!!, screen)?.target)
        assertTrue(isSearchField(field))
        assertFalse(isSearchField(field.copy(label = "Recipient")))
        assertNull(localTarget(localCommand("tap remove")!!, screen))
        assertThrows(UserNotice::class.java) {
            localTarget(localCommand("tap alarm")!!, screen.copy(items = listOf(button, button)))
        }
    }

    @Test fun keepsInstalledAppHintsOnDevice() {
        val local = SpeechHints(apps + AppName("Example Secret", "private.test"))
        assertTrue(local.phrases(true).contains("open example secret"))
        assertFalse(local.phrases(false).contains("open example secret"))
    }
}
