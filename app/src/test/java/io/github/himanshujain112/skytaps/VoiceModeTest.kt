package io.github.himanshujain112.skytaps

import org.junit.Assert.*
import org.junit.Test

class VoiceModeTest {
    @Test fun onlyTheExplicitLiveModesStreamMicrophoneAudio() {
        assertTrue(Provider.GEMINI.streamsAudio)
        assertTrue(Provider.OPENAI.streamsAudio)
        assertFalse(Provider.LOCAL.streamsAudio)
        assertTrue(Mode.SKYDIVE.streamsAudio)
        assertFalse(Mode.LOCAL.streamsAudio)
    }
}
