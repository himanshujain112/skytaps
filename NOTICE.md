# Skytaps licensing and source

Copyright © 2026 Skytaps contributors.

The combined Skytaps application is free software under the [GNU Affero General Public License, version 3 or later](LICENSE) (AGPL-3.0-or-later). You may use, modify and redistribute it under those terms. It comes without warranty.

## MobileRun Portal

Mobilerun Portal, Copyright (C) 2025 Niels Schmidt.

Skytaps includes a modified version of the ChatGPT Skydive integration contributed by RasulOs and the MobileRun Portal contributors. See [the Android client](https://github.com/droidrun/mobilerun-portal/pull/236), [the voice integration](https://github.com/droidrun/mobilerun-portal/pull/240) and [the upstream license](https://github.com/droidrun/mobilerun-portal/blob/d467a96388965eeeabbea7f66c58ebf1116fe995/LICENSE).

The Android client is unofficial. OpenAI operates Skydive separately. These licenses grant no rights to OpenAI services or trademarks.

On 2026-12-19, Skytaps contributors adapted the integration for the Skytaps namespace, sign-in flow, Compose interface, accessibility service, audio replies, lifecycle and tests. The following material is covered by AGPL-3.0-or-later.

- The [Skydive package](app/src/main/java/io/github/himanshujain112/skytaps/skydive) and [its tests](app/src/test/java/io/github/himanshujain112/skytaps/skydive).
- The Skydive icon, strings, Android component declarations, accessibility input configuration and Skydive input and disconnect hooks in PhoneService.

## Independent code and dependencies

Original, independent Skytaps code remains available under the [MIT license](app/src/main/assets/licenses/MIT.txt). That grant excludes the MobileRun material above and other third-party works. See the [bundled notices](app/src/main/assets/licenses/Third-party.txt) for dependency licenses and provider credits.

## Get the source

Each [GitHub release](https://github.com/himanshujain112/skytaps/releases) includes the corresponding source code as ZIP and tar.gz archives for its tag. The source includes the Gradle wrapper, build scripts and [instructions](README.md#build-and-test). To install your own modified version, build the debug APK or sign a release build with your own Android key. Changing the signing key for the same package requires removing the existing installation first, which clears its local data.
