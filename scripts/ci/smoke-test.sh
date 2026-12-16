#!/usr/bin/env bash
# Smoke test for the notification receiver, run against the debug APK on an Android TV emulator
# by the "smoke" job in .github/workflows/pr.yml.
#
# Requests reach the app through `adb forward`, so they arrive from loopback. Statuses and bodies
# follow docs/INITIAL-IMPLEMENTATION.md: HTTP 200 means the request was accepted for decoding and
# display, and later failures are only logged. Whether an overlay is attached is therefore checked
# separately, with dumpsys.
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

# True when the app has an overlay window attached; waits up to 10 seconds for it.
overlay_attached() {
  local i
  for i in $(seq 1 10); do
    if adb shell dumpsys window windows | tr -d '\r' | grep -q "$PKG"; then return 0; fi
    sleep 1
  done
  return 1
}

# True when the receiver logged no error since the log was last cleared. The error lines are
# kept in logged-errors.txt and shown in the results when there are any.
no_logged_errors() {
  adb logcat -d -s TVNotify:E 2>&1 | tr -d '\r' > "$OUT/logged-errors.txt"
  if grep -q 'TVNotify' "$OUT/logged-errors.txt"; then
    head -n 30 "$OUT/logged-errors.txt" | sed 's/^/  logged: /' | tee -a "$OUT/results.log"
    return 1
  fi
  return 0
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

# The rejected request above is logged at error level on purpose, so start from a clean log.
adb logcat -c
http POST / -F 'msg=With pictures' -F 'duration=30' \
  -F "filename=@$OUT/pixel.png;filename=icon.png" \
  -F "filename2=@$OUT/pixel.png;filename=image.png"
expect "notification with icon and image is accepted" 200
sleep 3
check "icon and image decode without logged errors" no_logged_errors

# ---- Home Assistant client contract (pinned notifications-android-tv) -----------------------

RECEIVER_HOST=127.0.0.1 PYTHONUNBUFFERED=1 "$NATV_PYTHON" scripts/ci/ha-contract.py 2>&1 | tee -a "$OUT/results.log"
if [ "${PIPESTATUS[0]}" -ne 0 ]; then
  failures=$((failures + 1))
  log "FAIL  Home Assistant client contract check (see the ha-contract lines above)"
fi

# ---- Failures after acceptance are logged, not returned -------------------------------------

printf 'not an image' > "$OUT/not-an-image.bin"
adb logcat -c
http POST / -F 'msg=Broken image' -F "filename2=@$OUT/not-an-image.bin;filename=image.png"
expect "a broken image is still accepted (HTTP 200 is not proof of rendering)" 200
sleep 3
check "the broken image is logged" bash -c "adb logcat -d -s TVNotify | grep -qi 'image'"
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
