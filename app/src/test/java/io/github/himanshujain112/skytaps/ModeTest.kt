package io.github.himanshujain112.skytaps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModeTest {
    @Test fun onlySkydiveIsOutsideBetaAndBadgesAreSeparateFromNames() {
        assertEquals(listOf(Mode.SKYDIVE), Mode.entries.filterNot { it.isBeta })
        assertTrue(Mode.entries.none { "beta" in it.title.lowercase() })
    }

    @Test fun restoresEveryChoiceEvenWithPreferencesFromOtherProviders() {
        for (mode in Mode.entries) {
            val restored = Mode.restore(
                mode.provider.name,
                mode.openAi ?: OpenAiVoice.LIVE,
                (mode.gemini ?: GeminiVoice.DUPLEX).name,
                skydive = mode == Mode.SKYDIVE
            )
            assertEquals(mode, restored)
        }
    }

    @Test fun newInstallDefaultsToTheFirstSupportedChoiceWhileUpgradesRespectExistingModes() {
        assertEquals(Mode.SKYDIVE, Mode.initial(null, setupComplete = false))
        assertEquals(Mode.LOCAL, Mode.initial(null, setupComplete = true))
        for (saved in Mode.entries) {
            assertEquals(saved, Mode.initial(saved, setupComplete = true))
            assertEquals(saved, Mode.initial(saved, setupComplete = false))
        }
    }

    @Test fun retiredChoicesStayOfflineUntilTheUserPicksAnotherMode() {
        assertEquals(Mode.LOCAL, Mode.restore("CHATGPT", OpenAiVoice.REALTIME, "LIVE", false))
        assertEquals(Mode.LOCAL, Mode.restore("GEMINI", OpenAiVoice.REALTIME, "COMMANDS", false))
        assertEquals(Mode.SKYDIVE, Mode.restore("LOCAL", OpenAiVoice.REALTIME, "COMMANDS", true))
        assertEquals(Mode.GEMINI_LIVE, Mode.restore("GEMINI", OpenAiVoice.REALTIME, null, false))
    }

    @Test fun thePickerOffersSupportedModesWithoutExperimentalTransports() {
        assertEquals(listOf(Mode.SKYDIVE, Mode.GEMINI_LIVE, Mode.REALTIME, Mode.LOCAL), Mode.available)
        assertEquals(setOf(Mode.GPT_LIVE, Mode.DUPLEX), Mode.entries.toSet() - Mode.available.toSet())
        assertEquals(Mode.entries.size, Mode.entries.distinctBy { it.title }.size)
    }

    @Test fun skydiveDoesNotSendStandaloneCommandsToAnotherAccount() {
        assertEquals(Provider.LOCAL, Mode.SKYDIVE.provider)
        assertTrue(Mode.SKYDIVE.streamsAudio)
        assertEquals(listOf(Mode.LOCAL), Mode.entries.filterNot { it.streamsAudio })
    }
}
