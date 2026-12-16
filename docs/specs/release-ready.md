# Release readiness

Status: the code, CI, release workflow and documentation are in place. The first release (v0.1.0) is waiting for the checklist at the end of this page.

## Decisions

- Application ID `com.tpn.tvnotify`. The debug build is `com.tpn.tvnotify.debug` and installs next to the release build, but both listen on port 7676, so only one can run at a time. The old ID `io.github.mouldybread.tvnotify` is a different app: nothing migrates and the overlay permission is granted again.
- minSdk 29, targetSdk 35, compileSdk 35.
- The version comes from the tag `vMAJOR.MINOR[.PATCH]`. `versionCode = major * 1000000 + minor * 10000 + patch * 100 + build`. See [../releasing.md](../releasing.md).
- No pairing and no authentication. The Home Assistant client sends no credentials, so a mandatory login would break compatibility. The risk is documented in [../../SECURITY.md](../../SECURITY.md).
- The protocol target is the `notifications-android-tv` 0.1.5 client. CI installs that exact version and sends with it. See [../api.md](../api.md).
- When no background colour is sent, the overlay is grey (`#607D8B`), as the client documents.
- `LICENSE` stays. There are no issue or pull request templates and no CODEOWNERS file.
- The logo mark was traced to vector drawables, so the launcher icon, banner and notification icon are text files.

## What is checked automatically

- Every pull request: Gradle wrapper validation, build, lint and unit tests, dependency review, and a gate job that branch protection can require.
- Pull requests that touch app code: an emulator smoke test on API 29 and 34 that sends every option with the real Home Assistant client, and CodeQL for Kotlin.
- Dependabot updates for Gradle and GitHub Actions, with every action pinned to a commit.
- The release workflow, on a `v*` tag: the tag format, that no higher tag exists and that the commit is on `main`. Then a signed build, the signing certificate against `EXPECTED_CERT_SHA256`, package name, version, minSdk 29, targetSdk 35 and not debuggable. Then a build provenance attestation, a draft release, and a check of the asset downloaded back from the draft. A manual run does the build and checks only.

## Known limits

- Nothing here tests real TV hardware. Reboot, update, standby and overlays over protected screens depend on the TV.
- A notification whose image or icon cannot be decoded is dropped and only logged.
- HTTP 200 means accepted, not displayed.
- Fire TV and devices other than TCL Android TVs are untested.

## Checklist for v0.1.0

Set up by the repository owner: the four signing secrets, the `EXPECTED_CERT_SHA256` variable, the tag ruleset for `v*`, the security settings and the social preview image.

Before tagging:

- [ ] The pull request that brings this work into `main` is merged and the PR gate passed.
- [ ] Dependabot alerts have been looked at and anything real is fixed or noted.
- [ ] Dry run: Actions > Build and Release APK > Run workflow on `main`. All steps pass and the log shows the signing fingerprint that is stored in `EXPECTED_CERT_SHA256`.
- [ ] The APK from that run (the artifact `TVNotify-Receiver-v...`) is installed on a TCL TV and these work: the browser check at `http://TV_IP:7676/`, connecting from Home Assistant, a text notification, a notification with a title and a line break, a JPEG image, an icon, every position, font size and transparency, a background colour and the grey default, a duration, an interactive notification with the remote, a second notification replacing the first, a reboot, an app update over the installed build, the TV in standby, a missing overlay permission and a second receiver on port 7676.

Release:

- [ ] Tag the merge commit on `main` as `v0.1.0` and push the tag.
- [ ] The build, attest and publish jobs pass.
- [ ] The draft release holds the APK and its `.sha256` file, and the notes read correctly.
- [ ] Publish the draft, as a pre-release or as the latest release.

After publishing:

- [ ] Download the published APK, check the checksum and run `gh attestation verify`.
- [ ] Install it over the dry-run build to confirm that updates work with the release signature.
- [ ] Delete the finished `release-ready-*` branches.
