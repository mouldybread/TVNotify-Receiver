#!/usr/bin/env python3
"""Sends notifications to the receiver with the pinned Home Assistant client.

Run by scripts/ci/smoke-test.sh with the Python that has notifications-android-tv installed.
Home Assistant's nfandroidtv integration uses that library, so a change in the receiver that
breaks what the library sends fails CI. RECEIVER_HOST is the address of the receiver
(default 127.0.0.1, reached through adb forward on port 7676), and
NOTIFICATIONS_ANDROID_TV_VERSION is the version CI installed. The script also checks that
docs/INITIAL-IMPLEMENTATION.md names the same version. Prints PASS/FAIL lines; exits 1 if any
check failed.
"""
import importlib.metadata
import os
import struct
import sys
import time
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VERSION = os.environ.get("NOTIFICATIONS_ANDROID_TV_VERSION", "0.1.5")
HOST = os.environ.get("RECEIVER_HOST", "127.0.0.1")

failures = 0


def check(label, condition, detail=""):
    global failures
    if condition:
        print(f"PASS  ha-contract: {label}")
    else:
        failures += 1
        print(f"FAIL  ha-contract: {label} {detail}".rstrip())


def chunk(kind, data):
    body = kind + data
    return struct.pack(">I", len(data)) + body + struct.pack(">I", zlib.crc32(body) & 0xFFFFFFFF)


def make_png(width=64, height=64):
    raw = b"".join(b"\x00" + b"\x00\x80\xff" * width for _ in range(height))
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw))
            + chunk(b"IEND", b""))


installed = importlib.metadata.version("notifications-android-tv")
check(f"the installed client is {VERSION}", installed == VERSION, f"(found {installed})")

notes = (ROOT / "docs" / "INITIAL-IMPLEMENTATION.md").read_text(encoding="utf-8")
check(f"docs/INITIAL-IMPLEMENTATION.md names notifications-android-tv {VERSION}",
      f"notifications-android-tv {VERSION}" in notes)

# 0.1.5 exports only Notifications from the package; ConnectError lives in the submodule.
from notifications_android_tv import Notifications  # noqa: E402
from notifications_android_tv.notifications import ConnectError  # noqa: E402

try:
    notifier = Notifications(HOST)
except ConnectError as error:
    check("the client connects (GET /)", False, f"({error!r})")
    sys.exit(1)
check("the client connects (GET /)", True)


def send(label, *args, **kwargs):
    detail = ""
    try:
        result = notifier.send(*args, **kwargs)
    except Exception as error:  # the library raises ConnectError for connection problems
        result = False
        detail = f"({error!r})"
    check(label, result is True, detail)
    time.sleep(0.3)


send("message only", "Contract: message only")
send("title and duration", "Contract: title and duration", title="Title", duration=20)
send("every option together", "Contract: all options", title="Title", duration=20,
     fontsize="large", position="top-left", bkgcolor="teal", transparency="50%", interrupt=True)

for name in Notifications.FONTSIZES:
    send(f"font size {name}", f"Contract: font size {name}", fontsize=name)
for name in Notifications.POSITIONS:
    send(f"position {name}", f"Contract: position {name}", position=name)
for name in Notifications.BKG_COLORS:
    send(f"background colour {name}", f"Contract: colour {name}", bkgcolor=name)
for name in Notifications.TRANSPARENCIES:
    send(f"transparency {name}", f"Contract: transparency {name}", transparency=name)

picture = make_png()
send("icon", "Contract: icon", icon=picture)
send("image", "Contract: image", image_file=picture)
send("icon and image", "Contract: icon and image", icon=picture, image_file=picture)

sys.exit(1 if failures else 0)
