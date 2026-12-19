# Realtime Android control with Gemini and ChatGPT

Research snapshot, 19 December 2026. The baseline below predates the Gemini implementation. See [Gemini controls](../README.md#gemini-controls) for current usage.

## Implementation status

Gemini Live now uses session resumption, compression, English voice conditioning and blocking phone calls. A separate Duplex beta uses Live Interactions. Both route actions through the Android controller, which tracks recent actions in memory and supports bounded scrolling, site and launcher Home, ordinal links, waiting and long press. Optional Computer Use runs one stateless visual planning request per step. It can only dispatch supported actions through the guarded controller. No decision classifier or new sign-in service is required.

Tests cover simulated Live and Duplex events, quota handling, deduplication, resume, visual control matching and ambiguous navigation. The Android emulator opened Clock and selected Alarm. It also scrolled a vertical article to its footer without moving the horizontal cards above it. These were typed commands on the Android controller.

During a Gemini Live session on a physical Android 16 phone, a launch reached the requested package 0.89 seconds after the final transcript. The trace also showed a verified tap and a search submission followed by a changed view. These are individual observations. They do not establish end-to-end accuracy. The trace exposed duplicate scroll requests and first navigation calls missing the screen revision. Follow-up changes covered those cases with unit tests. Duplex and external Computer Use still need independent live verification.

## Why Skydive feels different

[OpenAI describes Skydive](https://openai.com/index/meet-skydive/) as a GPT‑6 family system with a direct audio stream and a continuous view of the desktop, including during actions. It can start an initial step before the instruction ends. The user can interrupt or redirect it. OpenAI reports a large speed improvement even against earlier computer use with the same model. Its desktop benchmarks do not establish Android performance or reveal its full internal design.

The Android Skydive integration in this checkout [requests 30 fps capture](../app/src/main/java/io/github/himanshujain112/skytaps/skydive/SkydivePeer.kt#L176) and [checks frame identity and freshness](../app/src/main/java/io/github/himanshujain112/skytaps/skydive/SkydiveSession.kt#L422). Capture rate alone does not tell us how many frames reach inference. Its command stream includes gestures, keys, cursor movement and drawings. These capabilities are separate from the supported ChatGPT sign-in flow.

## Behavior at the time of the review

| Path | What the model receives | What can go wrong |
| --- | --- | --- |
| [Gemini Live](../app/src/main/java/io/github/himanshujain112/skytaps/live/GeminiLive.kt#L291) | Streaming audio, optional JPEG frames, numbered controls through a custom tool | The tool is asynchronous. The model can reply before a result. The app also intercepts some transcripts. A new speech turn clears the previous action state. |
| [ChatGPT plan and Gemini commands](../app/src/main/java/io/github/himanshujain112/skytaps/control/PhoneService.kt#L423) | A completed local transcript, current screen labels and descriptions of prior steps in this request | Each command starts fresh. Recognition errors reach the planner as text. A shortcut can run before the model sees ambiguity. |
| [OpenAI Realtime](../app/src/main/java/io/github/himanshujain112/skytaps/live/OpenAiRealtime.kt#L54) | Audio, optional still images, phone tools | The same small set of actions and limited observations apply. Requires an API project. |
| [GPT-Live 1.2](../app/src/main/java/io/github/himanshujain112/skytaps/live/GptLive.kt#L18) | WebSocket audio and delegated phone tools | This implementation ignores the frame stream. The public WebRTC API also supports video. Requires an API project. |

[ScreenReader](../app/src/main/java/io/github/himanshujain112/skytaps/control/ScreenReader.kt#L31) withholds images when an editable field is focused or populated. This protects private text but can remove the visual signal in Chrome. [ScreenFrames](../app/src/main/java/io/github/himanshujain112/skytaps/control/ScreenFrames.kt#L23) also drops changed captures and waits 1.1 seconds between samples. The [tool schema](../app/src/main/java/io/github/himanshujain112/skytaps/live/Realtime.kt#L49) has no explicit wait, drag, long press, site home or scroll-to-target operation. The [turn manager](../app/src/main/java/io/github/himanshujain112/skytaps/control/PhoneTurn.kt#L17) caps work at eight steps and three minutes per request.

### Reproduced without a cloud call

I passed 14 English phrases to the compiled Kotlin parser and tested two orders of synthetic accessibility controls. These are routing tests. Unmatched phrases can still go to a connected planner. They do not measure transcription or model accuracy.

| Request | Current behavior | Desired behavior |
| --- | --- | --- |
| Go home | Always Android Home | Use the active goal. During site navigation, prefer a verified site Home link. Explicit “phone home” always means the launcher. If both destinations are plausible, ask once. |
| Go back | Always Android Back | Respect visible keyboard, modal and app history. “Back to the results” means reach the prior results screen and verify it. |
| Scroll | No direct match | Choose the main vertical content area, move one viewport and report actual movement. |
| Scroll to the footer | No direct match | Find the footer or bottom of a finite page. Stop if progress stalls or content loads endlessly. |
| Open the second one | Attempts to resolve an app called “the second one” | Refer to the last result list, check the current list still matches, then open the second eligible item. |
| No, the other one | No direct match | Stop pending work, retain the alternatives, and resolve the correction against fresh controls. |

In the two-container test, [localTarget](../app/src/main/java/io/github/himanshujain112/skytaps/control/Steps.kt#L103) always selected index zero. Reordering a small recommendations strip and a large article reversed the target. The planner receives a scroll flag but lacks direction, geometry and progress. Add these signals before asking a model to infer which region to scroll.

## Recommended implementation order

1. **Stabilize Gemini Live first.** Stay on `gemini-live-1` initially. Add context compression, in-memory session resumption, and handling for the server's `GoAway` warning. Without compression, Google documents 15 minutes for audio or 2 minutes for audio plus video on the [current WebSocket protocol](https://aistudio.google.com/docs/live-api/session-management). Connection lifetime is separate. Reconnect with fresh observations and never replay an uncertain action. Keep Stop available on the device. These duration limits cannot explain failures before setup.
2. **Give one Kotlin controller ownership of each task.** Preserve the current goal, last verified screen, active app, chosen result, recent alternatives, outstanding action and its outcome for the user-started session. Cancel pending work on interruption without erasing the referents needed for “the other one”. Keep only the minimum in memory. Clear it on Stop, lock or account change. Let partial speech prepare context. Require a complete, unambiguous instruction before changing the phone.
3. **Make the model choose a goal and let Android handle routine steps.** Use a task like “find the footer” instead of paying for one round trip per swipe. Use [Android scroll actions](https://developer.android.com/reference/android/view/accessibility/AccessibilityNodeInfo.AccessibilityAction#ACTION_SCROLL_TO_POSITION) when the collection exposes positions. Otherwise watch scroll events and new visible content. Bound time, detect repeated content and allow immediate interruption. Keep sensitive-action review and protected-screen checks.
4. **Report evidence, including failure.** Distinguish a request, a dispatched action, a changed screen and a verified destination. Prevent speech from claiming success before verification. Test [blocking calls in minimal thinking mode](https://aistudio.google.com/docs/live-api/tools#async-function-calling) for short operations. Keep longer jobs interruptible. Set an explicit [English output locale](https://aistudio.google.com/docs/live-api/capabilities#change-voice-and-language) and test Indian English separately from language detection.
5. **Add visual reasoning where it helps.** With consent, pair fresh controls and a privacy-filtered image with a screen revision. Google limits [individual Live video frames](https://aistudio.google.com/docs/live-api/live-interactions#live-video) to one per second. Use Android events between frames. Test [Gemini Computer Use for mobile](https://aistudio.google.com/docs/computer-use#mobile-environment) on difficult screens using a [supported model](https://aistudio.google.com/docs/computer-use#model-versions) such as Gemini 3.8 Flash or 3.5 Flash-Lite. It is a separate planner. Validate every proposed action locally and avoid sending installed app lists or private inputs.
6. **Reuse that controller for ChatGPT.** [Plan-backed Responses](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations) supports text, eligible images and custom functions. It excludes native computer use, audio, video and transcription. Keep device speech recognition and add optional device speech output. Pass a compact history across commands, including corrections. [GPT-Live 1.2 with WebRTC](https://developers.openai.com/api/docs/guides/voice-webrtc?api=live) is the separate paid option for native duplex speech and video. Its [delegated planner](https://developers.openai.com/api/docs/guides/live-delegation) can receive sampled images, not the continuous track.

For overlapping speech, benchmark [Gemini Live Duplex 1](https://aistudio.google.com/docs/models/gemini-live-duplex-1) after the controller works. It requires Live Interactions and a different interruption protocol. Use a clearly started and stopped session. Google advises against always-on applications.

## Does Gemini Decision 2 help?

[Decision 2](https://aistudio.google.com/docs/models/gemini-decision-2) scores predefined alternatives. It cannot independently generate a phone plan or run tools. Start without it. Test it only where a closed list exists, such as choosing between launcher, website, app home and “unclear”, or checking whether a result page has loaded. Include “unclear” and compare wrong actions, time and cost against the existing planner on the same cases. Never use model confidence as permission for a consequential action.

## Diagnosing 429, 499 and 1011

Google's [Live close-code mapping](https://aistudio.google.com/api-reference/live#websocket-close-codes) allows 429, 500, 503 or 504 to appear as 1011. The connected phone previously saw 1011 before setup, twice with retry. The reported 429 makes quota a plausible cause. Matching project, model, method and timestamp is necessary to confirm it. A 499 indicates cancellation and can accompany normal closure. Inspect unexpected ones against Stop, speech interruption, reconnects and timeouts.

The [published Gemini Live 1 limits](https://aistudio.google.com/docs/rate-limits#gemini-live-1) list 5 requests per minute, 65,000 tokens per minute and 20 requests per day on the free tier. The [project dashboard](https://aistudio.google.com/rate-limit) is authoritative for a specific key's project. Respect retry hints, back off temporary failures, and stop reconnecting on a daily limit. Treat intentional cancellation as final. Record only status category, phase, model, timing and an ephemeral session ID. Never log credentials, raw server reasons, transcripts or screens.

## What would prove an improvement

Run the same English tasks on a real Android phone with both providers. Include a 20-minute session with screen sharing, a simulated connection interruption, a loaded search page with misleading ads, a page with nested scrolling, a feed without a footer, “home” in three contexts, and “no, the second one” during an active task. Record end-of-speech to first action, time to verified completion, wrong targets, duplicate actions, unanswered commands and cancellations. Report median and 95th percentile separately. Require zero duplicate submissions and no action after Stop in the test suite. Compare the Decision model only after establishing the baseline.
