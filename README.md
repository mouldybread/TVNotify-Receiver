<div align="center">

[![GitHub stars](https://img.shields.io/github/stars/mouldybread/TVNotify-Receiver?style=for-the-badge)](https://github.com/mouldybread/TVNotify-Receiver)
[![GitHub release](https://img.shields.io/github/v/release/mouldybread/TVNotify-Receiver?style=for-the-badge)](https://github.com/mouldybread/TVNotify-Receiver/releases)
[![GitHub All Releases](https://img.shields.io/github/downloads/mouldybread/TVNotify-Receiver/total?style=for-the-badge)](https://github.com/mouldybread/TVNotify-Receiver/releases)
[![GitHub license](https://img.shields.io/github/license/mouldybread/TVNotify-Receiver?style=for-the-badge)](https://github.com/mouldybread/TVNotify-Receiver/blob/main/LICENSE)
[![GitHub issues](https://img.shields.io/github/issues/mouldybread/TVNotify-Receiver?style=for-the-badge)](https://github.com/mouldybread/TVNotify-Receiver/issues)

<img src="docs/images/logo.svg" alt="TVNotify Receiver logo" height="200">

# TVNotify Receiver
</div>

A standalone Android TV notification receiver that works with Home Assistant's built-in Notifications for Android TV / Fire TV (`nfandroidtv`) integration. Nothing changes on the Home Assistant side.

I originally used AI to write this as an experiment, because I was sure the existing Android app was the cause of my slow notifications. It wasn't. But this version is fully open source, doesn't need a GUI, and in my testing it's about a second faster. I also fixed the padding around the notification. I've been running it reliably for several months on TCL TVs.

## Install

Needs Android 10 (API 29) or newer.

1. Download the APK from the [Releases](https://github.com/mouldybread/TVNotify-Receiver/releases) page. [docs/releasing.md](docs/releasing.md) shows how to verify it.
2. Uninstall any other receiver first, like the original app or an earlier test build of this one. Two receivers can't use port 7676 at the same time. This has a new app ID, so nothing carries over and the overlay permission has to be granted again.
3. Install it: `adb connect TV_IP:5555`, then `adb install TVNotify-Receiver-vX.Y.Z.apk`.
4. Open TVNotify Receiver and allow "Display over other apps", then go back. It starts and the app closes. If your TV has no permission screen, run `adb shell appops set com.tpn.tvnotify SYSTEM_ALERT_WINDOW allow` and open it again.
5. Check it by opening `http://TV_IP:7676/` in a browser. It should answer `TVNotify Receiver`.
6. In Home Assistant, add the Notifications for Android TV / Fire TV integration with the TV's IP, same as you would for the original app.

It starts again after a reboot or an update, as long as the permission is granted.

## Notes

- **No authentication.** The Home Assistant client doesn't send any, so anyone who can reach port 7676 can put a notification on your TV. Keep it on a network you trust and don't expose the port to the Internet. See [SECURITY.md](SECURITY.md).
- **Behaviour.** A new notification replaces the one on screen. Interactive ones take focus: Back dismisses, OK expands the message. A 200 response means the notification was accepted, not that it's on screen. If nothing shows, check `adb logcat -s TVNotify`.
- **Devices.** I've only used it on TCL Android TVs. Fire TV and other devices are untested.
- **Faster photo alerts.** The original app could take up to 6 seconds to show a photo alert. With this receiver and an optimized image endpoint it can be under one second. If you use go2rtc, preload a dedicated MJPEG stream so JPEG conversion doesn't start for every snapshot:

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

  Restart go2rtc and use `http://GO2RTC_IP:1984/api/frame.jpeg?src=CAMERA_JPEG` as the snapshot URL. My snapshot retrieval dropped from around 3.2 seconds to 50-145 ms. Results vary, and the continuous MJPEG conversion uses CPU even between alerts. In Home Assistant, download the image, wait for `downloader_download_completed`, then send the saved file with `image: path: "/media/snapshots/camera.jpg"`.
- **More.** [docs/api.md](docs/api.md) has the protocol and every option, and [docs/releasing.md](docs/releasing.md) has releases and verifying a download. Licence: see [LICENSE](LICENSE).
