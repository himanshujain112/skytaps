# Voice control reliability

## What the current build does

Skytaps recognizes English commands and resolves app names against the launcher on the phone. An installed app's exact name takes precedence over a speech correction. Dictation keeps its original text. The cursor points to the actual control and a changed target invalidates the action. If autocomplete changes a Live observation, the model can inspect the new controls before acting again.

In **Gemini Live**, Nimbus asks for English replies and supplies the phone tool. The app can handle explicit short commands before the spoken response arrives. On Android 11 and newer, you can share changing screen images in addition to the visible controls. A failed live session does not trigger a switch to another paid API.

**ChatGPT Skydive** uses a separate live session with microphone audio and screen video. **GPT Realtime** uses a separately billed [OpenAI API project](https://developers.openai.com/api/docs/guides/voice-webrtc). The two former text-only modes used local speech recognition. Upgrading from either leaves audio on the phone until the user explicitly chooses a live mode.

## Measurements and limits

### Follow-up checks on Android 11

The Android 11 emulator saved a screenshot under `Pictures/Screenshots`. With its synthetic camera already open, “Click a photo in camera” pressed the shutter and the camera saved a JPEG. Starting from the launcher also produced a JPEG in `Pictures/Skytaps` after the system camera exposed its paired Retake and Done buttons. Camera setup dialogs and other manufacturers’ button names still need device testing.

The local controller completed two typed tasks in an offline test app. “Open the first chat and play the video” reached a simulated playing state after the video control appeared. The browser task launched a test browser, submitted “current cricket score” and opened the matching sample link. These tests exercised Android accessibility actions without a live Gemini connection, real messages, media playback or a live search.

Five eSpeak NG voices at 150 words per minute were decoded with Vosk small English 0.15. The test compared the resulting Kotlin steps with the expected steps. It used a fixed launcher vocabulary and a six-candidate transcription pass alongside the command grammar.

| Spoken request | Correct actions out of five |
| --- | --- |
| Take a screenshot | 5 |
| Click a photo in camera | 4 |
| Take a photo | 5 |
| Open camera and click a picture | 3 |
| Go back | 2 |

Use the shorter “Take a photo” for now. More natural voices, background noise and device microphones need separate coverage.

### Earlier recognizer comparison

A desktop test ran five eSpeak NG voices through nine short commands and one longer search each. The voices were en-us, en-us+f3, en-gb, en-gb+f2 and en-gb-scotland. The short set covered opening Chrome, Clock, WhatsApp and YouTube, launching Google Maps, tapping Alarm, scrolling down, going back and stopping listening. The longer sentence was “open chrome and search for weather”. Scores count exact transcripts after ignoring case, whitespace and punctuation. The desktop Vosk test used the app's Kotlin selection logic and a small synthetic launcher list.

| Recognizer | Short commands | Open Chrome | Longer search |
| --- | ---: | ---: | ---: |
| Vosk small English 0.15 | 23/45 | 1/5 | 1/5 |
| Same model with two decoding passes | 42/45 | 5/5 | 1/5 |
| Multilingual Whisper Base, int8 | 34/45 | 5/5 | 5/5 |

[Vosk's dynamic vocabulary](https://alphacephei.com/vosk/adaptation) helps short commands. [Whisper Base](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base) is worth benchmarking on longer requests before replacing the installed model. Five renditions of a single search are too few to estimate real speech accuracy. None of these results measure reasoning, noise tolerance, battery use or task success.

An Android 9 emulator accepted synthetic “go back”, opened Chrome, and pointed at and tapped Alarm. A disposable offline test app exposed a browser menu, new tab, search field, submit button and matching link. The typed request “open a new tab, search otter games and open it” reached the expected destination twice. The test used a visible Search button. The Android 13+ [editor action](https://developer.android.com/reference/android/accessibilityservice/InputMethod.AccessibilityInputConnection#performEditorAction(int)) and a live Chrome result page still need physical-device coverage. Ads, competing links and missing accessibility labels can require user input.

On a physical Android 16 phone, an early Gemini Live test verified the requested app in the foreground 0.69 seconds after the final transcript. Later attempts returned WebSocket 1011 before session setup finished, including one bounded retry. [Google maps several failures to 1011](https://aistudio.google.com/api-reference/live#websocket-close-codes), including 429 quota errors. The reported 429 is a possible explanation. A 499 can reflect a normal cancellation. See the [realtime control review](realtime-control.md) for the diagnosis, routing tests and provider recommendations.

## Findings from related projects

- [MobileRun Portal](https://github.com/droidrun/mobilerun-portal/pull/236) ties actions to screen state. Re-check the target when the cursor arrives. The unofficial Skydive client adapts MobileRun code under [AGPL-3.0-or-later](../NOTICE.md).
- [Freedive](https://github.com/LarryWg/freedive/blob/e50b6d51755466e813936e1e98b158ad22122da8/src/control/kotlin/dev/freedive/AgentScreen.kt#L12-L36) checks page evidence beyond the text field. Track query entry, submission, results and destination as separate outcomes.
- [Skydive Fold](https://github.com/dafaaifiando/skydive-fold/blob/50cfe8441498f70aaa96b4435fbd3c8ef6853686/app/src/main/java/com/skydive/fold/core/routing/AgentOrchestrator.kt#L337-L359) illustrates a model-driven completion loop. Require fresh Android evidence before reporting an action as complete.

## Next measurements

1. With consenting speakers, test English commands in quiet and noisy conditions on multiple phones. Include similar app names, pauses, non-command conversation, interruptions, “stop listening” and manual takeover. Count wrong actions separately from missed commands.
2. Measure median and 95th percentile time from end of speech to the first input and to verified completion. Include cold starts. Debug events record action types and connection status codes. Keep audio, transcripts, UI labels and credentials out of logs.
3. Replay browser cases with delayed suggestions, incorrect links, ads, redirects and ambiguous results. A disconnect after dispatch must never repeat a tap or search. Track connection failures separately from speech and action failures.
4. Benchmark [FunctionGemma](https://ai.google.dev/gemma/docs/functiongemma) only for a small set of trained intents. Compare it with rule-based actions and cloud planning on the same tasks. Measure wrong actions, memory, heat and latency before shipping a model.

## Subscription feasibility

A budget product could cover a fixed number of planned tasks per month, with a separate allowance for live voice. Keep app launches, short navigation commands, stops and verification on-device. Use server-side credentials and per-account limits for sponsored usage. Let users keep their own API keys as a separate option.

For example, [Gemini 3.5 Flash-Lite](https://aistudio.google.com/docs/pricing#gemini-3.5-flash-lite) lists $0.30 per million input tokens and $2.50 per million output tokens. At 5,000 input and 1,000 output tokens across an entire task, that is $0.004 per task or $1.20 for 300 tasks. This is a planning estimate for a candidate model. The app currently uses Gemini 3.8 Flash for text planning. Budget separately for audio, extra turns, retries, screenshots, hosting, taxes, support and store fees. Measure spend per verified completion before setting a price.

[Google Play's Accessibility policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) restricts autonomous planning and execution through AccessibilityService in general assistants. Scope a Play build to explicit rules and supported Android intents, with the required declarations and disclosures. A general-purpose assistant does not qualify as a disability tool merely because it accepts voice commands. Review [Play payments](https://support.google.com/googleplay/android-developer/answer/9858738?hl=en), [Gemini API terms](https://aistudio.google.com/docs/terms) and [ChatGPT commercial eligibility](https://developers.openai.com/siwc/quickstart) before launch.
