# Development and validation notes

The README describes how to install and use the receiver and [api.md](api.md) describes the protocol. This page keeps the notes that matter to someone building or testing the app.

## Application ID

The application ID is `com.tpn.tvnotify`. Before release-ready it was `io.github.mouldybread.tvnotify`. Android treats a new ID as a different app, so an old install does not update: nothing migrates, the overlay permission has to be granted again, and the old app must be stopped or uninstalled first because both bind port 7676. Debug builds are `com.tpn.tvnotify.debug` with the label "TVNotify Receiver (debug)". They install next to a release build, but only one of the two can run at a time, since both listen on port 7676.

## Protocol and limits

The protocol target is the pinned notifications-android-tv 0.1.5 client; [api.md](api.md) has the details. HTTP 200 means accepted for asynchronous decoding and display, not proof of rendering. The maximum request body is 8 MiB and at most four notifications can wait for decoding. The HTTP server has no authentication because the existing client supplies none. Use trusted-network firewall rules and do not expose port 7676 to the Internet.

The CI smoke test installs exactly the pinned client version and sends with it (`scripts/ci/ha-contract.py`). The version is set in `.github/workflows/pr.yml` and has to match this page, written as notifications-android-tv followed by a space and the version; the test fails if it does not. A pull request that changes this file always runs the full checks.

## Build

Local builds need JDK 17 and use the committed Gradle 8.9 wrapper: `bash ./gradlew :app:assembleDebug`. On Windows, `gradlew.bat` works the same way.

Every pull request and every push to `main` builds a debug APK in CI and uploads it as the `debug-apk` artifact (kept for 14 days). Each CI run signs with its own newly generated debug key, so a CI APK cannot be installed over a CI APK from another run, or over a local debug build: uninstall first. Release builds are signed with the release key by the release workflow; see [releasing.md](releasing.md).

## Setup on a device

Install the APK and launch TVNotify Receiver. It opens Android's overlay-permission settings if needed; after returning with the permission granted, it starts the receiver and closes its activity. It has no custom settings screen. If the firmware has no overlay settings, grant the permission with adb:

    adb shell appops set com.tpn.tvnotify SYSTEM_ALERT_WINDOW allow

For a debug build use `com.tpn.tvnotify.debug` instead. Launch the app again after granting. The foreground-service notification stays while the receiver runs. There is no pairing and no receiver configuration. Read the log with:

    adb logcat -s TVNotify

The log has error and warning lines with the request number from the `X-TVNotify-Request-ID` header. It has no timing diagnostics and does not log notification text.

## Behaviour that still needs a device

Interactive overlays accept Back or Escape to dismiss and OK or Enter to expand or collapse the message. This is an approximation and needs a comparison with the original app. Boot and update restart is implemented, but vendor process management, standby, Android's foreground-start restrictions and Fire TV behaviour need testing on real hardware. No screensaver-dismiss or playback-control behaviour is implemented. A single overlay cannot be guaranteed over protected apps or system screens. Display latency has not been measured against the original receiver in a controlled way.

## Validation

CI covers the build, lint, unit tests and an emulator smoke test (API 29 and 34) with the pinned Home Assistant client. It does not cover real TV hardware. On a TV, verify the connection, text, an uploaded JPEG and icon, all mapped positions, sizes, colours and transparencies, duration, interactive remote handling, replacing overlays, reboot, update, standby, a missing permission and a port conflict.
