# Contributing to Skytaps

Check existing issues before filing a bug or suggesting a feature. For changes to permissions, sign-in or action approval, describe the user flow and privacy impact before starting a large patch. Report vulnerabilities through the [security policy](SECURITY.md).

Please follow the [community guidelines](CODE_OF_CONDUCT.md). If a task requires a tap, loses focus or gives no usable feedback, use the [accessibility report](https://github.com/himanshujain112/skytaps/issues/new?template=accessibility.yml). A short written example is sufficient.

## Make a change

1. Fork the repository and branch from `main`. Keep each pull request focused on one change.
2. Follow the existing Kotlin and Compose style. Add a regression test for a bug when possible. Use synthetic commands and screen labels in fixtures.
3. Set up JDK 17 and the [Android SDK packages](README.md#build-and-test). Run the same checks as CI from the project root.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleRelease
```

The release build is unsigned. You don't need signing credentials to contribute.

## Submit a pull request

All changes to `main`, including maintainer changes, go through a pull request. Update your branch from `main` and wait for **Test, lint and build** to pass. The release signing job runs only for version tags. Direct pushes, force pushes and deletion of `main` are blocked.

The [changelog](CHANGELOG.md) for each release uses merged PR titles and [label categories](.github/release.yml). Write a title that describes what users can now do. Mention any changes to permissions, costs or supported Android versions in the description.

## Check the behavior

For accessibility changes, try the complete task without touching the screen and describe any step that still needs touch. Check that TalkBack announces controls and status changes, that text can grow without hiding Stop, and that cancellation works during a multi-step command. Record which paths you tested and which remain untested.

For changes to controls, check that ordinary navigation runs without a prompt. Use a disposable test fixture to check that sensitive actions pause, tapping Nimbus reveals **Stop**, and switching screens cancels pending approval. For voice changes, check that typing works with the mic denied, two commands run in a single live session, and locking the phone stops capture. Test providers with synthetic data. Keep the default test suite independent of accounts and API keys.

In your pull request, explain what changed, link any related issue and list the checks you ran or skipped. Keep credentials, private screen content and raw logs out of reports, attachments and commits.

Contributions follow the license of the code they change. Independent Skytaps code remains available under [MIT](app/src/main/assets/licenses/MIT.txt). The MobileRun-derived integration and the combined app use [AGPL-3.0-or-later](LICENSE). Preserve upstream notices and document modifications with their dates. See [licensing and source](NOTICE.md).
