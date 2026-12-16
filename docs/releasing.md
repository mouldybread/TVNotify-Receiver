# Releasing TVNotify Receiver

A release is made by pushing a version tag. The workflow `.github/workflows/build-release.yml` builds, signs and checks the APK, attests its build provenance, then creates a draft release and checks the asset on it. Nothing is published until you publish the draft yourself.

Three jobs run for a tag: `build` (holds the signing secrets, read-only), `attest` (writes the build provenance attestation) and `publish` (writes the draft release). A manual dry run only runs `build`.

## One-time repository setup

- **Secrets** (Settings, Secrets and variables, Actions, Secrets): `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.
- **Variable** (same page, Variables tab): `EXPECTED_CERT_SHA256`, the SHA-256 fingerprint of the release signing certificate, in hex (colons are fine). It is a variable, not a secret, because a fingerprint is public.
- **Tag protection**: a tag ruleset on `v*` that limits who can create, update and delete release tags.

### Creating the signing key

Android only installs an update that is signed with the same certificate as the installed app, so the key has to be kept for as long as the app is updated. Keep a backup of the keystore and its passwords outside the repository (`*.jks` and `*.keystore` are ignored by git). If the key is lost, every installation has to be uninstalled before a new build can be installed.

With the JDK's `keytool` (the key password is the same as the keystore password for the default PKCS12 type):

```powershell
keytool -genkeypair -v -keystore keystore.jks -alias tvnotify -keyalg RSA -keysize 4096 -validity 10000
```

`KEY_ALIAS` is the alias (`tvnotify` above). Get the certificate fingerprint for `EXPECTED_CERT_SHA256`:

```powershell
keytool -list -v -keystore keystore.jks -alias tvnotify | Select-String 'SHA256'
```

Encode the keystore for the `KEYSTORE_BASE64` secret (this copies it to the clipboard). Run it in the folder that holds `keystore.jks`; `Resolve-Path` is needed because .NET resolves a relative path against the process's working directory, which is not always PowerShell's current folder:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes((Resolve-Path 'keystore.jks'))) | Set-Clipboard
```

## Version rules

The tag is the only version input. The tag `vMAJOR.MINOR[.PATCH]` gives versionName `MAJOR.MINOR[.PATCH]`, with no suffixes, and minor and patch must be at most 99. The `versionCode` is derived from it:

```text
versionCode = major * 1000000 + minor * 10000 + patch * 100 + build
```

`build` is 0 for a tag build. For an untagged build made from a git checkout it is the number of commits since the last tag, capped at 99, so builds on top of a release have a higher code and install over it. Examples:

| Version | versionCode |
|---|---|
| 0.1.0 | 10000 |
| 0.1.1 | 10100 |
| 0.1.1-5-gabc1234 | 10105 |
| 0.2.0 | 20000 |
| 1.0 | 1000000 |

A build with no tags available is `0.0.0-dev` with code 1. `scripts/ci/test-version-rules.sh` tests these rules and runs in CI. Run it locally with `bash scripts/ci/test-version-rules.sh`.

## Dry run

Start the workflow by hand: Actions, Build and Release APK, Run workflow, and pick a branch. A manual run builds, signs and checks the APK but never attests it and never creates a release. The log of the step "Verify signature, version and manifest" shows the signing certificate fingerprint and the APK's package, `versionName` and `versionCode`.

## Making a release

1. Merge the changes to `main` and wait for the PR gate to pass.
2. Tag the merge commit and push the tag:

   ```bash
   git tag v0.1.0
   git push origin v0.1.0
   ```

3. Wait for all three jobs to pass. The `publish` job creates a draft release with the APK and a `.sha256` file, downloads the APK back from the draft, and checks its signing certificate and its attestation.
4. Open the draft on the Releases page, check the generated notes, and publish it as a pre-release or as the latest release.
5. Check a downloaded APK against the checksum file with `sha256sum -c TVNotify-Receiver-v0.1.0.apk.sha256`.

## Verifying a downloaded APK

Every release made with this workflow carries a build provenance attestation. With the [GitHub CLI](https://cli.github.com/) installed and signed in:

```bash
gh attestation verify TVNotify-Receiver-v0.1.0.apk --repo mouldybread/TVNotify-Receiver
```

The command passes when GitHub holds a signed attestation that this repository's workflow built that exact file. It does not say the code is safe, only where the file came from. To see the signing certificate as well, run `apksigner verify --print-certs <apk>` and compare the SHA-256 with `EXPECTED_CERT_SHA256`.

## What the workflow refuses

- A tag that is not `vMAJOR.MINOR[.PATCH]`, or has a minor or patch above 99.
- A tag lower than an existing `v*` tag.
- A tagged commit that is not on `main`.
- Missing signing secrets or a missing `EXPECTED_CERT_SHA256` variable.
- An APK that is not signed by the certificate in `EXPECTED_CERT_SHA256`. This keeps installed copies able to update.
- An APK whose package is not `com.tpn.tvnotify`, whose minSdk is not 29 or targetSdk is not 35, or that is debuggable.
- An APK whose `versionName`, or for tag builds `versionCode`, differs from what the tag implies.
- A release asset that differs from the built APK, is not signed by the expected certificate, or has no valid attestation. The draft stays unpublished.

A failed run publishes nothing. Fix the cause and push the tag again after deleting it and any draft release it created, or tag the next version.
