# TVNotify Receiver

A standalone Android TV / Fire TV notification receiver compatible with Home Assistant’s built-in `nfandroidtv` integration.

I originally used AI to write this as an experiment because I was sure the existing Android app was the cause of my slow notifications. It wasn't. But this version is fully open source and doesnt even have/need a gui, plus it does seem to be about a second faster in my testing. I also fixed the padding around the notification.

I've been running it reliably for several months so I'm opening this repo. Github generated releases and polish to follow.

## Project objective

Build a reliable, responsive, drop-in replacement for the existing Notifications for Android TV / Fire TV receiver.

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

My snapshot retrieval dropped from around 3.2 seconds to 50–145 ms before applying the 3 fps limit. Results vary; 3 fps reduces JPEG-encoding work but may increase snapshot latency.

For Home Assistant, download the image, wait for `downloader_download_completed`, then send the saved file:

```yaml
image:
  path: "/media/snapshots/camera.jpg"
```

Continuous MJPEG conversion uses CPU even between alerts. 

## Architecture

```text
Home Assistant core nfandroidtv integration — unchanged
                         ↓
Existing Python notification client — unchanged
                         ↓
TVNotify Receiver
                         ↓
Android TV notification overlay
```

## Compatibility requirements

Implement every notification capability exposed by the `nfandroidtv` integration:

- Notification title and message.
- Image attachments.
- Custom notification icons.
- Display duration.
- Screen position.
- Font size.
- Background colour.
- Transparency.
- Interactive/interrupt behaviour.
- Corresponding remote-control interaction and dismissal behaviour.

Match the HTTP protocol expected by Home Assistant’s existing client, including:

- Connection checks.
- Request endpoints and methods.
- Multipart request parsing.
- Text fields and binary image/icon attachments.
- Numeric and textual option mappings.
- Defaults and handling of omitted options.
- Expected HTTP success and error responses.

Support the current entity-based notification actions and legacy actions for as long as Home Assistant provides them.

Compatibility must be verified against the client’s actual implementation and requests, rather than inferred from YAML examples.

### Image handling boundary

The receiver must accept the image and icon data supplied by the existing client.

It must not depend on adding URL-fetching features or other changes to Home Assistant’s integration. Any optional receiver-side URL API is outside the compatibility requirements.

## Android behaviour

The receiver must:

- Display notifications over the currently running app.
- Avoid unnecessarily interrupting playback.
- Avoid stealing remote-control focus for non-interactive notifications.
- Respect interactive behaviour when explicitly requested.
- Load and decode images without blocking the UI thread.
- Handle repeated or simultaneous notifications predictably.
- Dismiss notifications and release overlay resources reliably.
- Remain available in the background.
- Recover appropriately after reboot, app updates, or process termination.
- Provide clear setup guidance and status for required permissions.
- Report genuine failures accurately rather than silently accepting notifications it cannot display.

Device-specific restrictions must be documented. Support for overlays over every application or system screen must not be assumed.

## Performance requirements

Responsiveness is a core requirement:

- No intentional delay before displaying a notification.
- No waiting for the notification’s display duration before completing the HTTP response.
- Prompt, protocol-correct HTTP responses after successful acceptance.
- No network operations or image decoding on the UI thread.
- Explicit handling of image-processing and rendering failures.
- Predictable resource usage and cleanup.

Request acceptance and successful rendering are distinct events. The application must define and document what its HTTP success response guarantees.

Performance must be measured on the target TCL TVs. Replacing the receiver must not be assumed to eliminate the existing delay until measurements demonstrate it.

## Diagnostics

Provide timing logs that distinguish:

1. Request received.
2. Request body fully received.
3. Request parsed and validated.
4. Image/icon decoding started and completed.
5. Overlay scheduled.
6. Overlay attached.
7. HTTP response sent.
8. Notification dismissed.

Where practical, measure first visible rendering separately from overlay attachment.

Logs should include a notification/request identifier so events can be correlated.

Diagnostic output must avoid exposing sensitive notification content or credentials unnecessarily.

## Notification lifecycle

Define and test:

- What happens when another notification arrives while one is visible.
- Whether notifications queue, replace, or coexist.
- When the display-duration timer starts.
- How interactive notifications are dismissed.
- What happens when image or icon decoding fails.
- What happens when the screen is off or the TV is in standby.
- How overlays are cleaned up after errors or service restarts.

Where the existing protocol defines behaviour, preserve compatibility. Where it does not, choose predictable behaviour and document it.

## Scope boundaries

### In scope

- Android notification receiver.
- Existing `nfandroidtv` client-protocol compatibility.
- Text, image, and icon overlays.
- Integration-exposed appearance and interaction settings.
- Background operation and recovery.
- Permission setup and status.
- Performance instrumentation.
- Compatibility tests and device testing.

### Out of scope for the initial implementation

- A custom Home Assistant integration.
- HACS distribution.
- MQTT or cloud notification infrastructure.
- A new mandatory notification API.
- Live camera streaming.
- Web-page overlays.
- TV control or launcher features.
- Unrelated PiPup ecosystem functionality.

Additional features must not compromise compatibility or complicate the basic receiver.

## Implementation principles

- Keep the application focused and maintainable.
- Treat the existing Python client as the wire-protocol compatibility contract.
- Use the existing Android receiver as a behavioural reference, not a dependency.
- Verify protocol details before implementation.
- Use clearly licensed dependencies and source code.
- Keep request handling, image processing, and overlay rendering separated.
- Prefer observable failures over silent failures.
- Do not claim performance improvements without measurements.

## Acceptance criteria

The replacement is successful when:

1. Home Assistant can configure and connect to it using the built-in `nfandroidtv` integration.
2. Existing notification actions work by changing only the receiver installation and, if necessary, the configured address.
3. Every integration-exposed notification option is implemented and tested.
4. Both current entity-based actions and available legacy actions are compatible.
5. Text, images, and icons display correctly during normal TV usage.
6. Non-interactive notifications do not unnecessarily steal focus or interrupt playback.
7. Successful notifications do not generate spurious connection errors.
8. Genuine failures produce useful diagnostic information.
9. Display latency and HTTP request-completion latency are measured separately.
10. The receiver passes the agreed reboot, standby, update, and process-recovery tests.
11. Repeated notifications do not leak windows, image resources, or background work.

## Initial development sequence

1. Inspect and document the existing Python client’s wire protocol.
2. Capture representative connection-check and notification requests.
3. Create compatibility fixtures for all supported options.
4. Implement the minimal compatible HTTP receiver.
5. Implement text overlays and timed dismissal.
6. Add image and icon attachments.
7. Implement appearance and interaction options.
8. Add lifecycle recovery and permission/status UI.
9. Test on the target TCL TVs.
10. Measure latency and compare with the existing receiver.

## Definition of done

TVNotify Receiver can replace the existing Android receiver while Home Assistant remains unchanged, with complete integration-feature coverage, reliable operation, and measured performance.
