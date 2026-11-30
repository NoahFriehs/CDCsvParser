#!/usr/bin/env bash
# Regenerates the committed baseline + startup profiles on the emulator.
#
# The generator runs against the DEBUG app: the AVD has no root, and
# run-as (debuggable app only) is the one channel into the app's
# filesDir, where the journeys need their seeded fixture CSV. The
# release build's R8 pass remaps the profile at packaging time.
#
# The startup profile = the startup-marked cold-start journey; the
# baseline profile = every journey merged, deduplicated in order.
set -euo pipefail

PKG=at.msd.friehs_bicha.cdcsvparser
TEST_PKG="${PKG}.benchmark"
SERIAL=emulator-5554
ADB=(adb -s "$SERIAL")
MEDIA=/storage/emulated/0/Android/media/$TEST_PKG
OUT=app/src/main/generated/baselineProfiles
WORK=appbenchmark/build/profile-run
SEED_NAME=2026-01-15-12-00-00.csv

./gradlew :app:assembleDebug :appbenchmark:packageNonMinifiedRelease --no-daemon

# Release and debug share the package with different signatures.
"${ADB[@]}" uninstall "$PKG" >/dev/null 2>&1 || true
"${ADB[@]}" uninstall "$TEST_PKG" >/dev/null 2>&1 || true
"${ADB[@]}" install app/build/outputs/apk/debug/app-debug.apk
"${ADB[@]}" install appbenchmark/build/outputs/apk/nonMinifiedRelease/appbenchmark-nonMinifiedRelease.apk
"${ADB[@]}" shell pm clear "$PKG"
# The journeys match the German strings.
"${ADB[@]}" shell cmd locale set-app-locales "$PKG" --locales de

# The seed: a trade booking BTC and a deposit booking ETH (BlockPit,
# detected from the header).
rm -rf "$WORK" && mkdir -p "$WORK"
cat >"$WORK/seed.csv" <<'CSV'
Date (UTC);Integration Name;Label;Outgoing Asset;Outgoing Amount;Incoming Asset;Incoming Amount;Fee Asset (optional);Fee Amount (optional);Comment (optional);Trx. ID (optional);Source Type;Source Name
15.01.2026 10:00:00;UI Test Wallet;Trade;EUR;50;BTC;0.5;;;UI test purchase;ui-tx-1;Manual;CITest
20.01.2026 11:00:00;UI Test Wallet;Deposit;;;ETH;0.1;;;UI test deposit;ui-tx-2;Manual;CITest
CSV
"${ADB[@]}" push "$WORK/seed.csv" /data/local/tmp/seed.csv
"${ADB[@]}" shell "run-as $PKG mkdir -p files && cat /data/local/tmp/seed.csv | run-as $PKG sh -c 'cat > files/$SEED_NAME'"
"${ADB[@]}" shell rm -rf "$MEDIA"

"${ADB[@]}" shell am instrument -w -e class "$TEST_PKG.BaselineProfileGenerator" \
  "$TEST_PKG/androidx.test.runner.AndroidJUnitRunner" | tee "$WORK/instrument.log"
# The runner reports -1 even on failure; the JUnit4 summary is the gate.
grep -q "^OK (" "$WORK/instrument.log" || { echo "profile generation failed" >&2; exit 1; }

# Each journey also writes a timestamped copy; the plain names are enough.
for f in $("${ADB[@]}" shell ls "$MEDIA" | grep -v -- '-20[0-9][0-9]-'); do
  "${ADB[@]}" pull "$MEDIA/$f" "$WORK/" >/dev/null
done
awk '!seen[$0]++' "$WORK"/*coldStartToMain-startup-prof.txt >"$OUT/startup-prof.txt"
awk '!seen[$0]++' "$WORK"/*coldStartToMain-startup-prof.txt "$WORK"/*-baseline-prof.txt >"$OUT/baseline-prof.txt"
wc -l "$OUT"/*.txt
