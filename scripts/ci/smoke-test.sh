#!/usr/bin/env bash
# Smoke test for the notification receiver, run against the debug APK on an Android TV emulator
# by the "smoke" job in .github/workflows/pr.yml.
#
# Requests reach the app through `adb forward`, so they arrive from loopback. Statuses and bodies
# follow docs/INITIAL-IMPLEMENTATION.md: HTTP 200 means the request was accepted for decoding and
# display, and later failures are only logged. Whether an overlay is attached is therefore checked
# separately, with dumpsys, and logged failures are matched by the request id that the receiver
# returns in X-TVNotify-Request-ID (the log is not cleared between checks, because clearing it
# did not reliably work on API 29).
#
# scripts/ci/ha-contract.py sends with the pinned Home Assistant client (notifications-android-tv).
#
# Order matters: the checks that turn the overlay permission off run last.

set -u

# A debug build is installed as com.tpn.tvnotify.debug, but its classes keep the namespace
# com.tpn.tvnotify, so the activity is started with its full class name.
PKG=com.tpn.tvnotify.debug
MAIN=com.tpn.tvnotify.MainActivity
PORT=7676
BASE=http://127.0.0.1:$PORT
OUT=${SMOKE_OUT:-smoke-artifacts}
APK=${APK:-app/build/outputs/apk/debug/app-debug.apk}
NATV_PYTHON=${NATV_PYTHON:-python3}
STATUS=000
failures=0

mkdir -p "$OUT"
: > "$OUT/results.log"

log() { printf '%s\n' "$*" | tee -a "$OUT/results.log"; }
pass() { log "PASS  $1"; }
fail() { log "FAIL  $1"; failures=$((failures + 1)); }

collect() {
  adb logcat -d > "$OUT/logcat.txt" 2>&1 || true
  adb shell dumpsys window windows > "$OUT/dumpsys-window.txt" 2>&1 || true
  adb exec-out screencap -p > "$OUT/screen.png" 2>/dev/null || true
}
trap collect EXIT

# http METHOD PATH [curl args...]: sets STATUS, and leaves the body and headers in $OUT.
http() {
  local method=$1 path=$2
  shift 2
  STATUS=$(curl -sS -o "$OUT/body.txt" -D "$OUT/headers.txt" -w '%{http_code}' --max-time 15 \
    -X "$method" "$@" "$BASE$path" 2>>"$OUT/curl-errors.log") || STATUS=000
}

# expect LABEL EXPECTED_STATUS
expect() {
  if [ "$STATUS" = "$2" ]; then pass "$1 (HTTP $STATUS)"; else fail "$1: expected HTTP $2, got $STATUS"; fi
}

# check LABEL COMMAND...: passes when the command succeeds.
check() {
  local label=$1
  shift
  if "$@"; then pass "$label"; else fail "$label"; fi
}

# The request id the receiver returned for the last request.
request_id() {
  tr -d '\r' < "$OUT/headers.txt" | sed -n 's/^x-tvnotify-request-id: *\([0-9][0-9]*\).*/\1/Ip' | head -n 1
}

# True when the app has an overlay window attached; waits up to 10 seconds for it.
overlay_attached() {
  local i
  for i in $(seq 1 10); do
    if adb shell dumpsys window windows | tr -d '\r' | grep -q "$PKG"; then return 0; fi
    sleep 1
  done
  return 1
}

# no_errors_for_request ID: true when the receiver logged no error line for that request. Any
# lines it did log are kept in logged-errors.txt and shown in the results.
no_errors_for_request() {
  [ -n "$1" ] || return 1
  adb logcat -d -s TVNotify:E 2>&1 | tr -d '\r' > "$OUT/logged-errors.txt"
  if grep -q "id=$1 " "$OUT/logged-errors.txt"; then
    grep -A 6 "id=$1 " "$OUT/logged-errors.txt" | head -n 30 | sed 's/^/  logged: /' | tee -a "$OUT/results.log"
    return 1
  fi
  return 0
}

# image_failure_logged ID: true when the receiver logged that decoding the images of that request
# failed after it had accepted the request.
image_failure_logged() {
  [ -n "$1" ] || return 1
  adb logcat -d -s TVNotify:E 2>&1 | tr -d '\r' | grep -q "id=$1 image processing failed after acceptance"
}

# ---- Setup ----------------------------------------------------------------------------------

if [ ! -f "$APK" ]; then
  echo "APK not found: $APK" >&2
  exit 2
fi

adb wait-for-device
adb install -r -g "$APK" || { echo "APK install failed" >&2; exit 2; }
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb shell am start -W -n "$PKG/$MAIN" > "$OUT/am-start.txt" 2>&1 || true
adb forward tcp:$PORT tcp:$PORT

up=0
for i in $(seq 1 45); do
  if [ "$(curl -s -o /dev/null -w '%{http_code}' --max-time 5 "$BASE/" 2>/dev/null)" = "200" ]; then
    up=1
    break
  fi
  if [ $((i % 5)) -eq 0 ]; then
    adb shell am start -n "$PKG/$MAIN" > /dev/null 2>&1 || true
  fi
  sleep 4
done
if [ "$up" -ne 1 ]; then
  log "FAIL  receiver did not answer GET / within 180 s"
  exit 1
fi

python3 - "$OUT/pixel.png" <<'PY'
import struct
import sys
import zlib


def chunk(kind, data):
    body = kind + data
    return struct.pack('>I', len(data)) + body + struct.pack('>I', zlib.crc32(body) & 0xffffffff)


width = height = 64
raw = b''.join(b'\x00' + b'\xff\x00\x00' * width for _ in range(height))
png = (b'\x89PNG\r\n\x1a\n'
       + chunk(b'IHDR', struct.pack('>IIBBBBB', width, height, 8, 2, 0, 0, 0))
       + chunk(b'IDAT', zlib.compress(raw))
       + chunk(b'IEND', b''))
open(sys.argv[1], 'wb').write(png)
PY

# ---- Connection check and routing -----------------------------------------------------------

http GET /
expect "connection check answers" 200
check "connection check names the app" grep -q 'TVNotify Receiver' "$OUT/body.txt"

http GET /missing
expect "unknown path is refused" 404

http PUT /
expect "PUT is refused" 405

# ---- Request validation ---------------------------------------------------------------------

http POST / -F 'title=No message'
expect "a notification without msg is refused" 400

BIG=$(python3 - <<'PY'
import socket
request = (
    b"POST / HTTP/1.1\r\n"
    b"Host: 127.0.0.1:7676\r\n"
    b"Content-Type: multipart/form-data; boundary=x\r\n"
    b"Content-Length: 9437184\r\n"
    b"Connection: close\r\n\r\n"
)
sock = socket.create_connection(("127.0.0.1", 7676), timeout=10)
sock.sendall(request)
data = b""
try:
    while True:
        chunk = sock.recv(4096)
        if not chunk:
            break
        data += chunk
except socket.timeout:
    pass
print(data.split(b"\r\n", 1)[0].decode("latin-1"))
PY
)
case "$BIG" in
  *" 413 "*) pass "declared body over 8 MiB is refused before it is read ($BIG)" ;;
  *) fail "declared body over 8 MiB: expected 413, got '$BIG'" ;;
esac

# ---- Accepted notifications -----------------------------------------------------------------

http POST / -F 'msg=Smoke test' -F 'title=TVNotify' -F 'duration=30'
expect "text notification is accepted" 200
check "response carries a request id" grep -qi '^x-tvnotify-request-id: [0-9]\+' "$OUT/headers.txt"
check "an overlay window is attached" overlay_attached

http POST / -F 'msg=With pictures' -F 'duration=30' \
  -F "filename=@$OUT/pixel.png;filename=icon.png" \
  -F "filename2=@$OUT/pixel.png;filename=image.png"
expect "notification with icon and image is accepted" 200
PICTURE_ID=$(request_id)
check "the picture request has an id" test -n "$PICTURE_ID"
sleep 3
check "icon and image decode without logged errors (request $PICTURE_ID)" no_errors_for_request "$PICTURE_ID"

# ---- Home Assistant client contract (pinned notifications-android-tv) -----------------------

RECEIVER_HOST=127.0.0.1 PYTHONUNBUFFERED=1 "$NATV_PYTHON" scripts/ci/ha-contract.py 2>&1 | tee -a "$OUT/results.log"
if [ "${PIPESTATUS[0]}" -ne 0 ]; then
  failures=$((failures + 1))
  log "FAIL  Home Assistant client contract check (see the ha-contract lines above)"
fi

# ---- Failures after acceptance are logged, not returned -------------------------------------

printf 'not an image' > "$OUT/not-an-image.bin"
http POST / -F 'msg=Broken image' -F "filename2=@$OUT/not-an-image.bin;filename=image.png"
expect "a broken image is still accepted (HTTP 200 is not proof of rendering)" 200
BROKEN_ID=$(request_id)
sleep 3
check "the broken image is logged (request $BROKEN_ID)" image_failure_logged "$BROKEN_ID"
rm -f "$OUT/not-an-image.bin"

# ---- Missing overlay permission (last: it changes the app's permission) ---------------------

adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW deny
http POST / -F 'msg=No permission'
expect "a notification is refused while the overlay permission is off" 403
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow

# ---- Result ---------------------------------------------------------------------------------

log ""
if [ "$failures" -ne 0 ]; then
  log "$failures check(s) failed"
  exit 1
fi
log "All smoke checks passed"
