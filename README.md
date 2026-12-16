# TVNotify Receiver

<p align="center"><img src="docs/images/logo.svg" width="128" alt="TVNotify Receiver logo"></p>

A small Android TV app that receives notifications from Home Assistant's built-in **Notifications for Android TV / Fire TV** (`nfandroidtv`) integration and shows them as an overlay on top of whatever is playing. It listens on port 7676 and speaks the same HTTP protocol as the original receiver app, so Home Assistant needs no changes. There is no settings screen.

I originally used AI to write this as an experiment, because I was sure the existing Android app was the cause of my slow notifications. It wasn't. But this version is fully open source, doesn't need a GUI, and in my testing it is about a second faster. I also fixed the padding around the notification. I have run it for several months on TCL TVs.

## Requirements

- A TV or streaming box running Android 10 (API 29) or newer.
- The "Display over other apps" permission. The app asks for it on first start.
- Home Assistant with the Notifications for Android TV / Fire TV integration.
- A network you trust. The receiver has no authentication, because the Home Assistant client sends none. See [SECURITY.md](SECURITY.md).

It has only been used on TCL Android TVs. Fire TV and other devices are untested, and some devices do not allow overlays over certain apps or system screens.

## Install

1. Download `TVNotify-Receiver-vX.Y.Z.apk` from the [Releases](https://github.com/mouldybread/TVNotify-Receiver/releases) page. [docs/releasing.md](docs/releasing.md) shows how to verify it.
2. Stop and uninstall any other receiver first: the original Notifications for Android TV app, or an earlier TVNotify test build (package `io.github.mouldybread.tvnotify`). Two receivers cannot listen on port 7676 at the same time. This release has a new application ID, so it installs as a new app: nothing carries over and the overlay permission has to be granted again.
3. Install it, for example with `adb connect TV_IP:5555` followed by `adb install TVNotify-Receiver-vX.Y.Z.apk`, or sideload it with a file manager.
4. Open TVNotify Receiver. Android shows the overlay permission screen: allow it and go back. The receiver starts and the app closes. If the firmware has no such screen, grant the permission with `adb shell appops set com.tpn.tvnotify SYSTEM_ALERT_WINDOW allow` and open the app again.
5. Check it: open `http://TV_IP:7676/` in a browser. It answers `TVNotify Receiver`.

While the receiver runs, Android shows a low-priority notification ("Listening for local notifications on port 7676"). The receiver starts again after a reboot and after an app update, as long as the overlay permission is granted. Some TV vendors block background starts; if it is not running after a reboot, open the app once.

## Home Assistant

Add the integration under Settings > Devices & services > Add integration > Notifications for Android TV / Fire TV, and enter the TV's IP address. Then send notifications as you did before:

```yaml
action: nfandroidtv.send_message
target:
  entity_id: notify.living_room_tv
data:
  title: Front door
  message: Someone is at the door
  duration:
    seconds: 10
  position: top-right
  background_color: red
  fontsize: large
  transparency: "25%"
  interactive: true
```

Every option of the integration is supported: title, message, image, icon, position, duration, interactive, background colour, font size and transparency. The older `notify.<name>` action, which Home Assistant now marks as deprecated, sends the same requests. [docs/api.md](docs/api.md) lists exactly what is sent and what the receiver does with it.

## Faster photo alerts

In my testing, the original Android app could take up to 6 seconds to display a photo alert. This receiver, combined with an optimized image endpoint, can bring that below one second.

If you use go2rtc, preload a dedicated MJPEG stream to avoid starting JPEG conversion for every snapshot:

```yaml
streams:
  CAMERA_SUB:
    - "rtsp://USERNAME:PASSWORD@CAMERA_IP:554/YOUR_SUBSTREAM_PATH"
  CAMERA_JPEG:
    - "ffmpeg:CAMERA_SUB#video=mjpeg#raw=-vf fps=3"

preload:
  CAMERA_SUB: "video"
  CAMERA_JPEG: "video=mjpeg"
```

Restart go2rtc, then use this snapshot URL:

```text
http://GO2RTC_IP:1984/api/frame.jpeg?src=CAMERA_JPEG
```

My snapshot retrieval dropped from around 3.2 seconds to 50-145 ms before applying the 3 fps limit. Results vary; 3 fps reduces JPEG-encoding work but may increase snapshot latency.

For Home Assistant, download the image, wait for `downloader_download_completed`, then send the saved file:

```yaml
image:
  path: "/media/snapshots/camera.jpg"
```

Continuous MJPEG conversion uses CPU even between alerts.

## How it behaves

- A new notification replaces the one on screen. There is no queue.
- The display time starts when the overlay appears on screen.
- Non-interactive notifications never take focus, so the remote keeps controlling the app underneath.
- Interactive notifications take focus. Back or Escape dismisses them, and OK or Enter expands or collapses the message, which is cut to four lines by default.
- `<br>` in the title or message becomes a line break. Home Assistant sends line breaks that way.
- Images and icons are decoded away from the UI thread and scaled down when they are large.
- HTTP 200 means the notification was accepted, not that it is on screen. Problems after acceptance, such as an image that cannot be decoded, are only written to the log.

## Limitations

- Anyone who can reach port 7676 can show a notification on the TV. Do not expose the port to the Internet.
- The server uses plain HTTP without authentication, so the notifications can be read on the local network.
- If an image or icon cannot be decoded, the whole notification is dropped and the error is logged.
- The overlay cannot appear over apps or system screens that block overlays.
- Defaults for options that Home Assistant leaves out are provisional and have not been compared with the original app on a TV.
- There is no automated test on real TV hardware. Reboot, update and standby behaviour depend on the TV vendor.

## Troubleshooting

- Home Assistant cannot connect: check the IP address, that the foreground notification is present on the TV, and that no other receiver uses port 7676. `http://TV_IP:7676/` must answer in a browser.
- Home Assistant reports success but nothing shows: the overlay permission may have been revoked, or the image may be broken. Read the log with `adb logcat -s TVNotify`.
- A debug build has the package name `com.tpn.tvnotify.debug` and can be installed next to the release build, but only one of the two can run at a time.

## Building from source

You need JDK 17. The Gradle wrapper is included.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :app:lintDebug
```

On Windows use `gradlew.bat`. Pull requests build, lint and test the app and run an emulator smoke test with the real Home Assistant client; [docs/INITIAL-IMPLEMENTATION.md](docs/INITIAL-IMPLEMENTATION.md) has the details. Releases are built, signed and attested by GitHub Actions when a version tag is pushed: see [docs/releasing.md](docs/releasing.md).

## More

- [docs/api.md](docs/api.md): the HTTP protocol and how each option is handled.
- [docs/releasing.md](docs/releasing.md): releases, signing and verifying a download.
- [SECURITY.md](SECURITY.md): reporting a vulnerability and the known limits.
- [The original project brief](https://github.com/mouldybread/TVNotify-Receiver/blob/e058a7da91574b438fd3b2d3dea2a14c5fd15682/README.md): the goals this project started from. It is a wish list and not a description of what is implemented.

## License

See [LICENSE](LICENSE).
