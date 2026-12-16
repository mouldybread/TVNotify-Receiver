# Initial implementation / test notes

This is an unverified development implementation, not a claim of full compatibility.

## Application ID

The application ID is `com.tpn.tvnotify`. Before release-ready it was `io.github.mouldybread.tvnotify`. Android treats a new ID as a different app, so an old install does not update: nothing migrates, the overlay permission has to be granted again, and the old app must be stopped or uninstalled first because both bind port 7676. Debug builds are `com.tpn.tvnotify.debug` with the label "TVNotify Receiver (debug)". They install next to a release build, but only one of the two can run at a time, since both listen on port 7676.

## Protocol target

Home Assistant 2026.11's pinned notifications-android-tv 0.1.5 client. Source inspected at tag 0.1.5: https://github.com/engrbm87/notifications_android_tv/blob/0.1.5/notifications_android_tv/notifications.py

GET / on TCP 7676 answers 200. POST / accepts multipart parts. Python requests sends scalar values as file parts too; the receiver reads their temporary files, not the uploaded filename. filename is the icon and filename2 is the image. msg, title, duration, fontsize, position, bkgcolor, transparency, interrupt follow the pinned client mappings.

HTTP 200 means accepted for asynchronous decoding/display, NOT proof of rendering. Later failures are logged. Maximum request body: 8 MiB; maximum pending decode jobs: four. Local-network HTTP has no authentication because the existing client supplies none. Use trusted-network firewall rules. Do not expose port 7676 to the Internet.

## Build

Actions > Build test APK > Run workflow. No automatic builds or releases. Gradle 8.9 is provisioned by CI; a binary Gradle wrapper is not committed yet (it is added by hand in the CP1 pull request). Local builds need Gradle 8.9 and JDK 17.

Debug key is cached between runs, but GitHub caches can expire or be evicted. If that happens the signing key changes and an installed APK cannot be updated without uninstalling. This cache is a temporary convenience, not durable signing-key storage. A repository-secret-backed signing key is needed before relying on in-place upgrades long term.

## Setup

Install APK and launch TVNotify Receiver. It opens Android's overlay-permission settings if needed; after returning with permission granted, it starts the receiver and closes its activity. It has no custom settings UI. If firmware has no overlay settings, grant via adb:

    adb shell appops set com.tpn.tvnotify SYSTEM_ALERT_WINDOW allow

For a debug build use `com.tpn.tvnotify.debug` instead.

Launch the app again after granting. The foreground-service system notification remains. No pairing or receiver configuration.

Configure HA's existing Notifications for Android TV / Fire TV integration with this TV's IP. Stop/uninstall the old receiver first; both cannot bind port 7676.

    adb logcat -s TVNotify

## Current behaviour and limitations

Newly rendered notifications replace the previous overlay. Noninteractive overlays do not take focus. Interactive overlays accept Back/Escape to dismiss and OK/Enter to expand/collapse the message. Duration starts at overlay attachment. This interaction is an initial approximation and needs reference-app comparison. Images decode off the UI thread with bounded dimensions. A posted-view timestamp is not a measured first rendered frame. response_ready measures when the response is returned to NanoHTTPD, not actual socket flush.

Boot/update restart is implemented, but vendor process management, standby, Android foreground-start restrictions, and Fire TV behaviour need physical testing. No screensaver-dismiss or playback-control behaviour is implemented. Defaults for omitted styling are provisional where the client leaves values unspecified. A single renderer cannot guarantee overlays over protected apps/system screens.

## Validation required

Compile with the manual workflow, install on one TCL, verify connection, text, uploaded JPEG/icon, all mapped positions/sizes/colours/transparencies, duration, interactive remote handling, replacing overlays, reboot, update, standby, missing permissions and port conflicts. Compare display latency against the old receiver on the same TV and same image. Add automated protocol and lifecycle tests before claiming full compatibility.
