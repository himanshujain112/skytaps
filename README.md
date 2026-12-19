# Skytaps

[![Android checks](https://github.com/himanshujain112/skytaps/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/himanshujain112/skytaps/actions/workflows/android.yml)
[![AGPL-3.0-or-later](https://img.shields.io/badge/license-AGPL--3.0--or--later-5544DC)](NOTICE.md)
[![Download APK](https://img.shields.io/github/v/release/himanshujain112/skytaps?label=Download%20APK)](https://github.com/himanshujain112/skytaps/releases/latest)

**Skytaps is an open-source Skydive alternative for Android with Gemini Live support.** Use your voice or type a request to open apps, tap buttons, scroll and enter text.

Skytaps is designed for people who control their phones without touch or need spoken feedback. [Report an accessibility barrier](https://github.com/himanshujain112/skytaps/issues/new?template=accessibility.yml) or [see what changed](CHANGELOG.md).

**Nimbus** sits at the screen edge, shows short replies and steps aside for actions. Tap the cloud for **Stop**. Speak back while a live model is talking to change direction. The **unofficial ChatGPT Skydive integration** shares your screen with ChatGPT over WebRTC so it can tap, type, scroll and draw while you talk or type.

<p align="center">
  <img src="docs/images/home.png" width="23%" alt="Skytaps Home with Nimbus and ChatGPT Skydive selected">
  <img src="docs/images/setup.png" width="23%" alt="Setup with ChatGPT Skydive, Gemini Live, GPT Realtime and Local controls">
  <img src="docs/images/live.png" width="23%" alt="Nimbus confirms that it opened Clock">
  <img src="docs/images/settings.png" width="23%" alt="Settings with ChatGPT sign-in, Android permissions and automatic update checks">
</p>

<details>
<summary>Gemini Live settings and hands-free Local controls</summary>

<p align="center">
  <img src="docs/images/gemini.png" width="30%" alt="Gemini Live settings with Speak replies and Share screen images">
  <img src="docs/images/screenshot.png" width="30%" alt="A local screenshot request with Android’s saved screenshot thumbnail">
  <img src="docs/images/camera.png" width="30%" alt="Nimbus pressing the photo shutter in the Android emulator’s camera">
</p>

The Android 11 emulator saved both a screenshot and a photo from its simulated camera. Camera controls vary by device.

</details>

**Requires Android 11 (API 30) or newer.** Skytaps uses Kotlin, Jetpack Compose and Material 3. It runs without root or a desktop companion. Local controls work without an account.

**All modes except ChatGPT Skydive are in beta.** To help improve them, [report a missed command](https://github.com/himanshujain112/skytaps/issues/new?template=bug.yml) or [contribute a fix](CONTRIBUTING.md). Include the mode, Android version, a non-sensitive example and what happened.

## Try a live session

1. Download the signed APK from the [latest GitHub release](https://github.com/himanshujain112/skytaps/releases/latest) and install it on Android 11 or newer. See [how to verify it](SECURITY.md#verify-a-release) or [build from source](#build-and-test). If you have a debug build, switching to the release requires uninstalling it first, which clears app data.
2. Open **Settings** to enable Accessibility and microphone access. For typed input, hold Nimbus on Home and choose **Type a command**.
3. Tap the current mode, choose **Local controls**, then tap Nimbus or **Start automating**. On first use, download the English speech model (about 40 MB) and confirm **Start listening**.
4. Say “Open Clock”, wait for Clock, then say “Tap Alarm”. Both actions run in the same session without confirmation.
5. Say “cancel” to interrupt a task. Tap Nimbus for **Pause** and **Stop**. Pause releases the microphone and closes the current connection. **Resume** starts a fresh connection. To end the session you can also say “stop listening” or use the notification.

Tap **?** on Home for a quick guide. Hold Nimbus for shortcuts. **Show Nimbus** opens the floating companion without starting live audio. Drag it between edges. **Speak once** lets you review a transcript before running a single command. Switching providers or enabling image sharing can show a new explanation.

Try “Go back”, “Recent apps”, “Scroll down” or “Open Clock and tap Alarm”. Local mode matches installed app names and visible labels. It can join short commands with “and” or “then”. The cursor points at the control before a tap, scroll or edit.

In Chrome, try “Open a new tab, search for otter games and open it”. Skytaps looks for a search field, checks the submitted query and only opens a uniquely matching link. Browser versions, menus and result labels vary. If the target is ambiguous, name the visible control or tap it yourself. [Voice reliability notes](docs/voice-reliability.md) cover the test results and limitations.

## ChatGPT Skydive

**Unofficial integration.** Skytaps is independent of OpenAI. [OpenAI documents Skydive for Mac and Windows](https://help.openai.com/en/articles/20001745-using-skydive-on-mac-and-windows). This Android client uses a private service that can change or stop working at any time. The source license grants no access to OpenAI services.

New installs start with **ChatGPT Skydive** selected. Sign in during setup or from **Settings** and tap **Start automating** on Home. Grant microphone and screen capture access when asked. ChatGPT sees your screen, hears you and can tap, drag, scroll, type and draw through Accessibility. Use the on-screen bar for the microphone, typing or **Stop**. The quick settings tile and the assistant entry point can also start or stop Skydive.

Skydive requires an eligible account. The integration uses the Codex CLI OAuth client and identifies itself as a desktop client. Voice replies use the downloaded Phonon voice model when available and fall back to the system text-to-speech voice.

## Choose a provider

The [last setup screen](docs/images/setup.png) lists all modes available on your phone. Tap a row to choose it. You can connect an account or API key later in Settings.

| Mode | Live experience | Phone actions |
| --- | --- | --- |
| ChatGPT Skydive | WebRTC voice and screen stream with a ChatGPT account | Direct taps, typing, scrolling and drawings through Accessibility |
| [Gemini Live](https://aistudio.google.com/docs/live-api) | Two-way voice with `gemini-live-1`, optional screen images | Direct phone tool calls |
| [GPT Realtime](https://developers.openai.com/api/docs/guides/realtime-conversations) | Two-way voice with `gpt-realtime-2.1`, optional screen images | Direct phone tool calls |
| Local controls | English on the device using [Vosk](https://alphacephei.com/vosk/models) | Built-in commands on the device |

Updates keep your existing choice except for retired text-only modes. Those open in **Local controls** so you choose whether to start sharing live audio. GPT-Live 1.2 and Gemini Live Duplex remain in the source for testing. The picker omits these variants pending live phone verification.

**Mode** shows the active choice on Home and in Settings. In a cloud voice session the live model hears microphone audio continuously. It requests the current controls, selects one action and receives the updated screen state. Each control ID is scoped to one observation. New speech can interrupt playback and pending work.

Typed commands, single-command dictation and local speech sessions try built-in actions first. The OpenAI API option uses `gpt-6-luna` for other typed requests. Gemini uses [Gemini Flash](https://ai.google.dev/gemini-api/docs/models/gemini-3.8-flash). Skytaps never silently switches providers.

- **ChatGPT Skydive** uses the ChatGPT account you connect during setup. See [access and limitations](#chatgpt-skydive).
- **GPT Realtime** uses your personal [OpenAI API key](https://platform.openai.com/api-keys). Live voice requires separate API access and billing.
- **Gemini Live** uses a personal [Google AI Studio key](https://aistudio.google.com/apikey). Restrict the key to the Gemini API. Live voice and Flash require access and quota for their respective models. Check [AI Studio project limits](https://aistudio.google.com/rate-limit) if Live reports a quota problem. A WebSocket 1011 can also indicate a temporary server failure.

## Gemini controls

Start with **Gemini Live**. Nimbus displays replies by default. Turn on **Speak replies** for audible answers. Muting playback does not reduce model audio charges. Enable **Share screen images** in Settings to send changed screenshots to Gemini during the session. Skytaps checks about once a second and skips protected screens.

Try “Open the first chat and play the video” or “Open Chrome, search Google and open the current cricket score”. Skytaps checks the new screen after each action. If a control is missing, the live model can continue from the current screen and the remaining steps. Say “cancel” to interrupt or “stop listening” to end the session.

Try “Scroll to the footer”, “Scroll to the top”, “Go to my phone’s home screen”, “Go to the website homepage” and “Open the second link”. Scrolling stops when progress stalls or the task reaches its limit. Link selection depends on the visible order and the labels the app exposes. Nimbus can ask which Home you mean. Answer “phone” or “website”.

Turn on **Share screen images** to see the optional visual planning choices. **Live tools only** uses the voice session’s phone tool. **Computer Use** sends eligible screenshots with a command to [Gemini Flash or Flash-Lite](https://aistudio.google.com/docs/computer-use#mobile-environment) for separate, billable steps. Android matches suggested clicks to individual controls. Ambiguous, blocked or stale targets stop the action. Password screens and populated or focused text fields can prevent visual planning.

For “Open Instagram and open chat”, Skytaps asks Android to launch the installed app and checks that Instagram is in front. It then looks for the inbox. With Computer Use enabled, a missing control can trigger visual planning for the unfinished part of the request.

Live uses [context compression and session resumption](https://aistudio.google.com/docs/live-api/session-management). Google may keep session context temporarily. The reconnection handle stays in memory. Pending actions are cancelled on reconnect and previous audio is never replayed. Stop, lock or pause clears the on-device conversation context.

Model availability varies by account. Checking a key does not guarantee live session access. Use personal keys only on a trusted device. Never bundle shared project keys in an APK or paste keys into issues or commits.

## Device actions

Say “Take a screenshot” to request Android’s normal screenshot. Nimbus hides while Android captures the screen. Android controls where the image is saved and can refuse protected screens.

Say “Click a photo in Camera” to press a recognized photo shutter. If the system camera is already open, it keeps its current lens and saves the photo itself. Otherwise Skytaps can accept the captured image when it recognizes the camera’s paired Retake and Done controls. A camera’s first-run setup may still need attention.

“Slide the status bar” opens the notification panel. “Open Quick Settings” requests the tiles. Skytaps checks the Android system window before reporting that the panel opened. It does not send notification contents to the planner.

For “Open camera, take a photo and then delete it”, Skytaps starts the system camera with a unique output location. It can press a recognized shutter once. Some cameras require you to take or confirm the shot. The app checks the returned JPEG, then shows **Delete** and **Keep**. Approval is on the device. Saying “yes” cannot authorize deletion. The reference expires after two minutes. If the photo changed, the screen locked or the session ended, the command stops. Skytaps never searches the gallery for the newest file. Photos are saved in `Pictures/Skytaps`.

## Updates

Enable **Auto-update** in Settings to check GitHub for a newer stable APK when Home opens, at most once a day. When an update is available, tap **Update available** on Home to review the release on GitHub. You choose whether to download and install it. [Android requires compatible signing keys](https://developer.android.com/google/play/app-updates) for in-place upgrades. A local debug APK and a published release may be signed differently.

## Privacy and controls

- **Live listening** processes nearby speech continuously after you start it. Speech can trigger actions without a wake word. GPT Realtime and Gemini Live send audio to the selected provider. Local controls process live speech on the phone. Single-command dictation uses Android’s recognizer, which may process audio online.
- **Screen access** uses accessibility nodes. Connected tasks can share your request, app package, visible labels, control states and recent steps. Labels may include private messages. Skytaps does not upload an inventory of installed apps. Games and custom views can expose few usable controls.
- **Share screen images** starts off. With GPT Realtime or Gemini Live active, enable it under **Settings**. During live sessions, changing images can go to the selected provider at up to one per second. Android 14 and newer capture the active window. Older supported versions capture the display and may include notifications and other apps. Images can contain private data and increase cost. Stop before opening sensitive screens.
- **Action review** uses target labels, control metadata, surrounding text and model risk signals. Routine actions run automatically. Tap **Allow** for one reviewed action or **Stop** to cancel. Credential and system permission prompts are blocked when detected. These checks are heuristic, particularly on localized or unlabeled screens. Avoid using automation for sensitive accounts or financial transactions.
- **Hands-free messages** in Gemini Live work with recognizable native chat or SMS controls. Ask to send a specific message to a named recipient, or say “send it” in the open chat for the currently visible draft. A matching voice request covers one send. “Type” alone leaves a draft. Nearby speech can trigger actions, so pause in shared spaces. Unclear recipients, payments, security prompts, attachments, deletion and required Computer Use confirmations never use this shortcut.
- **Taking over** by clicking, scrolling or editing can cancel pending work. A changed window or control invalidates a pending step. Recognition and interruption can be imperfect. Use the notification or tap Nimbus for immediate manual control.
- **Stopping** cancels pending work. It cannot undo an action that already ran. Locking the phone, returning to Skytaps or losing the accessibility service stops the live session. Each task has a limit of eight steps and three minutes. Stop the session explicitly after a task.
- **ChatGPT Skydive** streams screen video and microphone audio to ChatGPT only while a session runs. The screen can include private messages, passwords or notifications; stop the session before opening sensitive screens. Typing is refused in password fields and on Skytaps, permission and lock screens. Replies can be drawn or shown on screen and read aloud. The optional Phonon voice model is downloaded from Hugging Face and checksum-verified.
- **Storage** uses Android Keystore to protect credentials and excludes them from backups. There is no persistent task history. The optional speech model is checksum-verified before installation. Skytaps uses an accessibility overlay and needs no separate draw-over-apps permission.

## Build and test

Use JDK 17, Android SDK command-line tools and the included Gradle wrapper. Set `ANDROID_HOME` or configure the SDK in Android Studio.

```sh
sdkmanager 'platforms;android-37.2' 'build-tools;37.0.0' 'platform-tools'
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

The installable debug APK is in `app/build/outputs/apk/debug/`. The local release APK in `app/build/outputs/apk/release/` is unsigned. Debug and release builds use the same application ID. Android requires matching signing keys for updates.

## GitHub Actions and releases

[Android CI](.github/workflows/android.yml) tests, lints and builds both APKs on pull requests and pushes to `main`. Merging a PR leaves the published version unchanged. PR builds have read-only access and receive no signing credentials.

To publish, open [Actions → Release](https://github.com/himanshujain112/skytaps/actions/workflows/release.yml), select **Run workflow** on **main**, choose a bump and run it. **Patch** is the default. Check **Preview only** to see the next tag in the run summary without creating it.

| Bump from `v0.1.0` | Result |
| --- | --- |
| Patch | `v0.1.1` |
| Minor | `v0.2.0` |
| Major | `v1.0.0` |

The [Release workflow](.github/workflows/release.yml) tags the selected commit and starts Android CI on that tag. The tag supplies the app version. The Android workflow run number plus one supplies the version code for updates. After checks pass, CI signs the APK and verifies its certificate, version and uploaded files. It publishes the APK, SHA-256 checksum and [generated changelog](CHANGELOG.md) together. The Release run links to the build and waits for publication.

If the build fails before a draft exists, retry the same bump on the same commit to reuse the tag. If a draft exists, check its assets and the failed step before publishing. Pushing a version tag manually still produces a draft for review.

### Signing setup for forks

Use your own key and keep an encrypted offline backup. Restrict the `release` environment to tags matching `v*`. Add the public signing certificate's lowercase SHA-256 digest without separators as the environment **variable** `RELEASE_CERT_SHA256`. Update [the verification instructions](SECURITY.md#verify-a-release) to match. Add these environment **secrets**.

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded release keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Private key password |

Before considering Play distribution, review [Google Play’s AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) on autonomous planning and execution.

## Contributing

Read the [contributing guide](CONTRIBUTING.md) and [community guidelines](CODE_OF_CONDUCT.md) before opening a pull request. [Report vulnerabilities privately](SECURITY.md). Keep screenshots and examples free of personal data.

## License and credits

The combined app is distributed under [AGPL-3.0-or-later](LICENSE). Original, independent Skytaps code remains available under [MIT](app/src/main/assets/licenses/MIT.txt). The Skydive integration adapts [MobileRun Portal](https://github.com/droidrun/mobilerun-portal/pull/236) by RasulOs and contributors. See [credits and source](NOTICE.md) and [third-party notices](app/src/main/assets/licenses/Third-party.txt).
