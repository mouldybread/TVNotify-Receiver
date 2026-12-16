#!/usr/bin/env bash
# Tests the version rules in app/build.gradle.kts through the real Gradle build.
#
# Each case runs `:app:printVersion` with -PCI_VERSION_NAME=<version> and checks the versionName
# and versionCode it prints, or the error for an invalid version. Run it locally with
# `bash scripts/ci/test-version-rules.sh`; the PR workflow runs it in a later checkpoint.
#
# The rules: versionCode = major*1000000 + minor*10000 + patch*100 + build, where minor and patch
# are at most 99 and build is the number of commits since the tag read from a git describe name,
# capped at 99. A release is the lowest code of its patch level, and codes only go up.
#
# Not covered here: the tag format, highest-tag and main-ancestry checks in build-release.yml,
# and the git describe path (no -PCI_VERSION_NAME). Those first run on a real tag.

set -u
cd "$(dirname "$0")/../.."

ERR=$(mktemp)
trap 'rm -f "$ERR"' EXIT
failures=0
declare -A CODES
OUT=
RC=0

run() {
  OUT=$(bash ./gradlew -q --console=plain :app:printVersion -PCI_VERSION_NAME="$1" 2>"$ERR")
  RC=$?
}

field() { printf '%s\n' "$OUT" | sed -n "s/^$1=\\(.*\\)\$/\\1/p" | head -n 1; }

pass() { echo "PASS  $1"; }
fail() { echo "FAIL  $1"; failures=$((failures + 1)); }

expect_code() {
  local version=$1 want=$2
  run "$version"
  local got_code got_name
  got_code=$(field versionCode)
  got_name=$(field versionName)
  CODES["$version"]=$got_code
  if [ "$RC" -eq 0 ] && [ "$got_code" = "$want" ] && [ "$got_name" = "$version" ]; then
    pass "$version gives versionCode $want"
  else
    fail "$version: expected versionCode $want, got '$got_code' (name '$got_name', exit $RC)"
    sed 's/^/      /' "$ERR" | head -n 15
  fi
}

expect_error() {
  local version=$1 message=$2
  run "$version"
  if [ "$RC" -ne 0 ] && grep -q -- "$message" "$ERR"; then
    pass "'$version' is refused ($message)"
  else
    fail "'$version': expected a failure mentioning '$message' (exit $RC)"
    sed 's/^/      /' "$ERR" | head -n 15
  fi
}

expect_less() {
  local lower=$1 higher=$2
  if [ -n "${CODES[$lower]:-}" ] && [ -n "${CODES[$higher]:-}" ] \
    && [ "${CODES[$lower]}" -lt "${CODES[$higher]}" ]; then
    pass "$lower (${CODES[$lower]}) is below $higher (${CODES[$higher]})"
  else
    fail "$lower (${CODES[$lower]:-?}) should be below $higher (${CODES[$higher]:-?})"
  fi
}

# Release versions
expect_code 0.1.0 10000
expect_code 0.1.1 10100
expect_code 0.2.0 20000
expect_code 1.0 1000000
expect_code 1.2.3 1020300
expect_code 0.99.99 999900

# Untagged builds: commits since the tag add to the code, capped at 99
expect_code 0.1.0-5-gabc1234 10005
expect_code 0.1.0-99-gabc1234 10099
expect_code 0.1.0-150-gabc1234 10099
expect_code 0.1.0-ci-abc1234 10000
expect_code 0.1.1-5-gabc1234 10105

# Refused versions
expect_error 0.100.0 'must be <= 99'
expect_error 0.1.100 'must be <= 99'
expect_error abc 'must look like'
expect_error v0.1.0 'must look like'

# Codes only go up: a release is the lowest code of its patch level, untagged builds on top of
# it install over it, and the next release is higher than all of them.
expect_less 0.1.0 0.1.0-99-gabc1234
expect_less 0.1.0-99-gabc1234 0.1.1
expect_less 0.1.1 0.1.1-5-gabc1234
expect_less 0.1.1-5-gabc1234 0.2.0
expect_less 0.2.0 1.0

echo
if [ "$failures" -ne 0 ]; then
  echo "$failures version rule check(s) failed"
  exit 1
fi
echo "All version rule checks passed"
