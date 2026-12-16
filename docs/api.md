# Protocol reference

The receiver implements the wire protocol of the `notifications-android-tv` Python client that Home Assistant's `nfandroidtv` integration uses. This page was checked against client version 0.1.5, which is the version CI installs for its contract test, and against the integration's `notify.py`. The client source is [here](https://github.com/engrbm87/notifications_android_tv/blob/0.1.5/notifications_android_tv/notifications.py).

## Connection check

`GET /` on TCP port 7676 answers `200` with the text `TVNotify Receiver`. The client does this when it is created and treats a refused or timed-out connection as a failure.

## Sending a notification

`POST /` with a `multipart/form-data` body. `Content-Length` is required and the body can be at most 8 MiB.

| Part | Meaning | Values | If omitted |
|---|---|---|---|
| `msg` | Message text (required) | Text. `<br>` becomes a line break | Request rejected with 400 |
| `title` | Heading | Text | `Notification` |
| `duration` | Seconds on screen | Whole number, kept within 1 to 86400 | 5 |
| `fontsize` | Text size | 0 = 20, 1 = 16, 2 = 24, 3 = 30 (sp) | 20 |
| `position` | Screen corner | 0 bottom-right, 1 bottom-left, 2 top-right, 3 top-left, 4 centre | 0 |
| `bkgcolor` | Background colour | Hex such as `#F44336` | `#607D8B` (grey) |
| `transparency` | Background see-through level | 1 to 5, kept within that range | 1 (opaque) |
| `interrupt` | Interactive notification | `1` | Not interactive |
| `filename` | Icon | Image bytes | No icon |
| `filename2` | Picture | Image bytes | No picture |

Unknown or non-numeric values for `fontsize`, `position`, `duration` and `transparency` fall back to the defaults. An invalid `bkgcolor` becomes dark grey. Any `interrupt` value other than `1` means not interactive.

The client sends every part as a file part, including plain text, so the receiver reads the uploaded content and ignores the uploaded file name. It always sends `filename`: when there is no icon it is a built-in 1x1 PNG.

Transparency 1 is a fully opaque background and 5 removes the background so that only the text is drawn.

## Responses

| Status | Body | When |
|---|---|---|
| 200 | `Accepted` | The request was valid and is queued for decoding and display. The header `X-TVNotify-Request-ID` carries the request number used in the log. |
| 400 | `Invalid notification` | `msg` is missing, the multipart body is malformed, a part is ambiguous or repeated |
| 403 | `Overlay permission missing` | The overlay permission is not granted |
| 404 | `Not found` | Any path other than `/` |
| 405 | `Use GET or POST` | Any other method |
| 411 | `Content-Length required` | The request has no length |
| 413 | `Maximum request size is 8 MiB` | The body is larger than 8 MiB or empty |
| 503 | `Receiver busy` | Four notifications are already waiting to be decoded |

The client counts only status 200 as success.

## What 200 means

HTTP 200 means the request was accepted. Image decoding and drawing happen afterwards, so a 200 does not prove that anything was shown. If decoding fails, or the overlay permission is revoked in between, the notification is dropped and a line is written to the log under the tag `TVNotify`. Nothing is reported back to Home Assistant.

## What is drawn

- A new notification removes the previous overlay first. There is no queue.
- The overlay is added to the screen as an application overlay at the chosen corner, 16 dp from the edges (centred for position 4). The display time starts once it is attached.
- The message is cut to four lines. In an interactive notification OK or Enter toggles between four lines and the full text, and Back or Escape dismisses it.
- A non-interactive overlay cannot take focus and does not react to the remote.
- The picture is scaled to fit 320 x 180 dp and the icon to at most 40 dp. Both are decoded at no more than about 1280 px on the long side.
- The content is at most 388 dp wide, or less on narrow screens.

## What Home Assistant sends

The entity action `nfandroidtv.send_message` and the older `notify.<name>` action both call the client's `send` method. The client maps the option names to the numbers and colours in the table above:

| Option | Values | Sent as |
|---|---|---|
| `fontsize` | small, medium, large, max | `fontsize` 1, 0, 2, 3 |
| `position` | bottom-right, bottom-left, top-right, top-left, center | `position` 0, 1, 2, 3, 4 |
| `transparency` | 0%, 25%, 50%, 75%, 100% | `transparency` 1, 2, 3, 4, 5 |
| `background_color` (legacy: `color`) | grey, black, indigo, green, red, cyan, teal, amber, pink | `bkgcolor` `#607d8b`, `#000000`, `#303F9F`, `#4CAF50`, `#F44336`, `#00BCD4`, `#009688`, `#FFC107`, `#E91E63` |
| `interactive` (legacy: `interrupt`) | true | `interrupt` 1 |
| `duration` | seconds | `duration` as a whole number |
| `image`, `icon` | media, a file or a URL that Home Assistant loads itself | `filename2`, `filename` with the bytes |

Home Assistant converts line breaks in the message to `<br>` before sending, and the receiver turns them back into line breaks. Home Assistant fetches images and icons itself and uploads the bytes, so the receiver never downloads anything.

## Open points

- The background colour default is grey, as the client's own documentation says. The other defaults for omitted options (position, text size, transparency, duration) match that documentation but have not been compared with the original app on a TV yet.
- Duration, position and the other numeric options are checked against the 0.1.5 client only. A later client version may change them; the contract test in CI uses the pinned version on purpose.
