# Security Policy

## Supported versions

Only the latest release receives security fixes.

## Reporting a vulnerability

Please report vulnerabilities privately through GitHub:
**Security** tab > **Report a vulnerability**
(https://github.com/mouldybread/TVNotify-Receiver/security/advisories/new).

Do not open a public issue for security problems.

Include the app version, the device and Android version, steps to reproduce, and the impact you expect.

I aim to acknowledge reports within 7 days and will credit reporters in the fix unless you prefer otherwise.

## Scope

In scope: the app, its HTTP server on port 7676, how it parses requests and decodes images, what it writes to the log, and the release build and signing process.
Out of scope: issues that need an already-compromised device or network position that the documented limitations below already assume, and the behavior of Android's own permission screens.

## Network interface

The receiver accepts notifications over plain HTTP on TCP port 7676 on all network interfaces. It has no authentication, because the Home Assistant client it is compatible with (`notifications-android-tv`, used by the `nfandroidtv` integration) sends no credentials, and requiring any would break that compatibility. [docs/INITIAL-IMPLEMENTATION.md](docs/INITIAL-IMPLEMENTATION.md) describes the protocol, the request limits and what an HTTP 200 does and does not mean.

Reports about these are especially useful:

- Requests that crash the service, exhaust memory or leave the overlay stuck, for example through malformed multipart bodies or crafted images. The receiver limits a request to 8 MiB and four pending decode jobs.
- Ways to make the receiver display something while the overlay permission is off, or to start it without the user having granted that permission.
- Anything that writes notification text, images or other private content to the log.
- Problems in the release workflow, the signing process or the build provenance attestation.

Known limitations that are already documented:

- Anyone who can reach port 7676 can show a notification on the TV. Use the receiver only on a network you trust, restrict the port with firewall rules, and do not expose it to the Internet.
- The server uses plain HTTP, so someone who can watch the local network can read the notifications.
- Notification text is shown as it was sent. The receiver does not tell the viewer where it came from.
