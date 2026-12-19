# Skytaps

[![Android checks](https://github.com/himanshujain112/skytaps/actions/workflows/android.yml/badge.svg?branch=main)](https://github.com/himanshujain112/skytaps/actions/workflows/android.yml)
[![MIT license](https://img.shields.io/badge/license-MIT-5544DC)](LICENSE)

**Skytaps is an open-source Skydive alternative for Android with Gemini Live support.** Use your voice or type a request to open apps, tap buttons, scroll and enter text.

Skytaps is designed for people who control their phones without touch or need spoken feedback. [Report an accessibility barrier](https://github.com/himanshujain112/skytaps/issues/new?template=accessibility.yml) or [see what changed](CHANGELOG.md).

**Nimbus** sits at the screen edge, shows short replies and steps aside for actions. Tap the cloud for **Stop**. Speak back while a live model is talking to change direction.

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

*These screenshots preview the development build. The public branch still uses the previous controls. ChatGPT Skydive and the new Local capture commands are in development.*

**Requires Android 11 (API 30) or newer.** Skytaps uses Kotlin, Jetpack Compose and Material 3. It runs without root or a desktop companion. Local controls work without an account.

## Try a live session

1. [Build from source](#build-and-test) or download **skytaps-debug** from a successful [Android workflow run](https://github.com/himanshujain112/skytaps/actions/workflows/android.yml). Unzip the artifact and install the APK. GitHub requires sign-in for artifact downloads.
2. Enable Skytaps in Android Accessibility settings. Grant microphone access to use voice, or select **Type instead**.
3. Choose **Local** and press **Start live listening**. On first use, download the English speech model (about 40 MB) and confirm **Start listening**.
4. Say “Open Clock”, wait for Clock, then say “Tap Alarm”. Both actions run in the same session without confirmation.
5. Say “cancel” to interrupt a task. To end the session, say “stop listening”, tap Nimbus and press **Stop**, or use the notification. The microphone stays on between tasks.

Drag Nimbus between edges. Bubbles disappear after a few seconds. **Show Nimbus** opens the floating companion without starting live audio. Tap Nimbus on the home screen to dictate a single command and review the transcript before running it. After the initial explanation, the same live configuration starts in one tap. Switching live providers or enabling image sharing can show a new explanation.

Local commands also include “Go home”, “Go back”, “Recent apps”, “Scroll down”, “Scroll up”, “Open” followed by a launcher name and “Tap” followed by an exact visible label.

## Choose a provider

| Mode | Live experience | Phone actions |
| --- | --- | --- |
| Local | English on the device using [Vosk](https://alphacephei.com/vosk/models) | Built-in commands on the device |
| ChatGPT | English on the device using Vosk | [OpenAI Responses API](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference) through an eligible ChatGPT plan |
| OpenAI · [GPT Realtime](https://developers.openai.com/api/docs/guides/realtime-conversations) | Two-way voice with `gpt-realtime-2.1`, optional screen images | Direct phone tool calls |
| OpenAI · [GPT-Live 1.2](https://developers.openai.com/api/docs/guides/live) | Full-duplex voice with `gpt-live-1.2` over WebSocket | [Responses delegation](https://developers.openai.com/api/docs/guides/live-delegation) to `gpt-6-luna`, using accessibility controls |
| [Gemini Live](https://aistudio.google.com/docs/live-api) | Two-way voice with `gemini-live-1`, optional screen images | Direct phone tool calls |

Open **Settings** to change providers. **Active** identifies your current choice. In a cloud voice session the live model hears microphone audio continuously. It requests the current controls, selects one action and receives the updated screen state. Each control ID is scoped to one observation. New speech can interrupt playback and pending work.

Typed commands, single-command dictation and local speech sessions try built-in actions first. The OpenAI API option uses `gpt-6-luna` for other typed requests. Gemini uses [Gemini Flash](https://ai.google.dev/gemini-api/docs/models/gemini-3.8-flash). Skytaps never silently switches providers.

- **ChatGPT** uses the [open-source sign-in flow](https://developers.openai.com/siwc/token-sharing-open-source). Continue in your browser, grant plan usage and return to Skytaps. The app uses the first listed model available to your account. Check **Manage usage** for plan limits.
- **OpenAI** uses your personal [OpenAI API key](https://platform.openai.com/api-keys). Select GPT Realtime or GPT-Live before connecting. Live voice requires separate API access and billing. ChatGPT plan sign-in covers the [eligible Responses API workflow](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations). GPT-Live delegation can incur both voice and backend charges.
- **Gemini** uses a personal [Google AI Studio key](https://aistudio.google.com/apikey). Restrict the key to the Gemini API. Live voice and Flash require access and quota for their respective models.

Model availability varies by account. Checking a key does not guarantee live session access. Use personal keys only on a trusted device. Never bundle shared project keys in an APK or paste keys into issues or commits.

## Privacy and controls

- **Live listening** processes nearby speech continuously after you start it. Speech can trigger actions without a wake word. Audio goes to OpenAI or Google in their API modes. In Local and ChatGPT modes live audio stays on the phone. Single-command dictation uses Android’s recognizer, which may process audio online.
- **Screen access** uses accessibility nodes. Connected tasks can share your request, app package, visible labels, control states and recent steps. Labels may include private messages. Skytaps does not upload an inventory of installed apps. Games and custom views can expose few usable controls.
- **Share screen images** starts off. With GPT Realtime or Gemini Live active, enable it under **Settings**. During live sessions, changing images can go to the selected provider at up to one per second. Android 14 and newer capture the active window. Older supported versions capture the display and may include notifications and other apps. Images can contain private data and increase cost. Stop before opening sensitive screens.
- **Action review** uses target labels, control metadata, surrounding text and model risk signals. Routine actions run automatically. When Nimbus flags a consequential action such as sending, deleting or paying, tap the cloud to review it. Only an explicit tap on **Allow** confirms it. Credential and system permission prompts are blocked when detected. These checks are heuristic, particularly on localized or unlabeled screens. Avoid using automation for sensitive accounts or financial transactions.
- **Taking over** by clicking, scrolling or editing can cancel pending work. A changed window or control invalidates a pending step. Recognition and interruption can be imperfect. Use the notification or tap Nimbus for immediate manual control.
- **Stopping** cancels pending work. It cannot undo an action that already ran. Locking the phone, returning to Skytaps or losing the accessibility service stops the live session. Each task has a limit of eight steps and three minutes. Stop the session explicitly after a task.
- **Storage** uses Android Keystore to protect credentials and excludes them from backups. There is no persistent task history. The optional speech model is checksum-verified before installation. Skytaps uses an accessibility overlay and needs no separate draw-over-apps permission.

## Build and test

Use JDK 17, Android SDK command-line tools and the included Gradle wrapper. Set `ANDROID_HOME` or configure the SDK in Android Studio.

```sh
sdkmanager 'platforms;android-37.2' 'build-tools;37.0.0' 'platform-tools'
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

The installable debug APK is in `app/build/outputs/apk/debug/`. The local release APK in `app/build/outputs/apk/release/` is unsigned. Debug and release builds use the same application ID. Android requires matching signing keys for updates.

## GitHub Actions and releases

[Android CI](.github/workflows/android.yml) runs on pull requests, pushes to main, manual runs and version tags. It tests, lints, builds both APKs and uploads reports and artifacts. Pull requests have read-only repository access and receive no release credentials.

The `release` environment accepts only version tags matching `v*`. Maintainers must add these environment secrets before tagging a release. Forks need their own environment and signing key.

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | Base64-encoded release keystore |
| `KEYSTORE_PASSWORD` | Keystore password |
| `KEY_ALIAS` | Signing key alias |
| `KEY_PASSWORD` | Private key password |

Keep a secure backup of the signing key. A tag like `v0.1.0` supplies the version name. The workflow run number plus one supplies the version code. After checks pass, a separate job signs and verifies the APK, calculates its SHA-256 checksum and creates a **draft** GitHub release. Publication is manual.

Before considering Play distribution, review [Google Play’s AccessibilityService policy](https://support.google.com/googleplay/android-developer/answer/10964491?hl=en) on autonomous planning and execution.

## Contributing

Read the [contributing guide](CONTRIBUTING.md) and [community guidelines](CODE_OF_CONDUCT.md) before opening a pull request. [Report vulnerabilities privately](SECURITY.md). Keep screenshots and examples free of personal data.

Skytaps is [MIT licensed](LICENSE). [Third-party components](app/src/main/assets/licenses/Third-party.txt) retain their respective licenses.
