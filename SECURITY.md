# Reporting a vulnerability

Please report suspected vulnerabilities privately. Examples include an action running without required approval, exposure of sign-in credentials or private screen data leaving the device unexpectedly.

Use GitHub’s [private vulnerability report form](https://github.com/himanshujain112/skytaps/security/advisories/new). Keep security details out of public issues and pull requests.

Include the Skytaps version or commit, Android version, affected flow, potential impact and minimal steps to reproduce with dummy data. Mention whether you used local controls or signed in.

Keep real tokens, sign-in redirects, keys, personal commands and sensitive screen contents out of the report, even when reporting privately. Use a short, sanitized error excerpt in place of raw logs or accessibility dumps.

## Verify a release

Get the APK and its matching `.sha256` file from [GitHub Releases](https://github.com/himanshujain112/skytaps/releases). With Android SDK Build Tools on your path, run these commands in the download directory. Replace the version for later releases.

```sh
sha256sum -c Skytaps-v0.1.0.apk.sha256
apksigner verify --verbose --print-certs Skytaps-v0.1.0.apk
```

Check that verification succeeds and the signer certificate SHA-256 digest matches this fingerprint for official Skytaps releases.

```text
125e4c3bea9d1abbbb7362b58c1fe7cc32fdea55644108c13ff7446c98be2574
```

The APK checksum changes with each build. The signing certificate identifies the publisher across updates. Debug builds use a different key.
