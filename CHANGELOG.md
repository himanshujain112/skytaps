# Skytaps changelog

See the [latest changelog](https://github.com/himanshujain112/skytaps/releases/latest) or [browse all releases](https://github.com/himanshujain112/skytaps/releases). For versions after 0.1.0, GitHub generates notes from merged pull requests. Each release includes a downloadable `CHANGELOG.md` alongside the signed APK and checksum.

## [0.1.0](https://github.com/himanshujain112/skytaps/releases/tag/v0.1.0)

### Added

- Voice and typed Android controls with Nimbus, a floating companion that shows progress and lets you stop.
- ChatGPT Skydive with sign-in, live screen sharing, spoken replies and direct interaction. This unofficial integration depends on account access and may change without notice.
- Offline English commands and connected voice modes, including Gemini Live and GPT Realtime.
- Gemini Live can open apps directly, continue multi-step commands and send a matching plain message after an explicit voice request. See [approval and privacy limits](README.md#privacy-and-controls).
- Local controls for screenshots and camera capture, plus optional daily checks for signed releases.
- Optional screen images for supported live modes. Review what is shared in [Privacy and controls](README.md#privacy-and-controls).
- An [accessibility issue form](https://github.com/himanshujain112/skytaps/issues/new?template=accessibility.yml) for reporting tasks that are hard to complete by voice or with a screen reader.

### Changed

- Android 11 (API 30) is now the minimum supported version. Android 9 and 10 devices cannot install new builds.
- The combined app uses AGPL-3.0-or-later for the [MobileRun integration](NOTICE.md). Independent Skytaps code remains available under MIT.
- The README includes examples of voice settings, screen capture and camera controls.

### Fixed

- Android CI provisions the SDK command-line tools before installing the packages needed to build and sign the app.
