# Skytaps changelog

This log covers user-visible changes on `main`. Screenshots of work in development are labeled in the [README](README.md). See [GitHub Releases](https://github.com/himanshujain112/skytaps/releases) for published APKs.

## Unreleased

### Added

- Voice and typed Android controls with Nimbus, a floating companion that shows progress and lets you stop.
- Offline English commands and connected voice modes, including Gemini Live and GPT Realtime.
- Optional screen images for supported live modes. Review what is shared in [Privacy and controls](README.md#privacy-and-controls).
- An [accessibility issue form](https://github.com/himanshujain112/skytaps/issues/new?template=accessibility.yml) for reporting tasks that are hard to complete by voice or with a screen reader.

### Changed

- Android 11 (API 30) is now the minimum supported version. Android 9 and 10 devices cannot install new builds.
- The README includes examples of voice settings, screen capture and camera controls.

### Fixed

- Android CI provisions the SDK command-line tools before installing the packages needed to build and sign the app.
