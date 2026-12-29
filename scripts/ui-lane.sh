#!/usr/bin/env bash
# The UI test lane: the plain Compose suite, then the persistence-
# across-restart sequence (one instrumentation invocation per leg).
#
# The process death between a setup leg and its assertion leg cannot be
# driven from a test: the connected instrumentation shares ONE process
# and ONE uid with the app, so any kill a test reaches either takes the
# runner down with the app or is refused to the app uid. The host (root
# context, on the CI emulator and on a local one alike) owns the
# force-stop, so this script is the orchestrator:
#
#     setup leg runs  ->  host: am force-stop  ->  assertion leg runs
#
# The legs are plain `am instrument` invocations (no per-leg gradle
# run) on the APKs gradle built once up front, freshly installed at
# the lane start so every run begins from a clean install. Each leg's
# `am instrument` output is captured to
# app/build/outputs/androidTest-results/lane/<leg>.log; the JUnit4
# summary is the gate (the runner's exit code reports -1 even on
# failure): success prints "OK (N tests)", a failure prints
# "FAILURES" (see instrument()).
set -euo pipefail

PKG=at.msd.friehs_bicha.cdcsvparser
TEST_PKG="${PKG}.test"
SERIAL=emulator-5554
RUNNER=androidx.test.runner.AndroidJUnitRunner
APP_APK=app/build/outputs/apk/debug/app-debug.apk
TEST_APK=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
LANE_DIR=app/build/outputs/androidTest-results/lane

mkdir -p "$LANE_DIR"

instrument() {
  # $1 = leg name (the log file), $2 = the class filter
  # (Class or Class#method); empty = every class of the test APK,
  # $3 = the app language the test must find itself in (optional).
  local log="$LANE_DIR/$1.log"
  local args=(adb -s "$SERIAL" shell am instrument -r -w)
  if [ -n "${2:-}" ]; then
    args+=(-e class "$2")
  fi
  if [ -n "${3:-}" ]; then
    args+=(-e lang "$3")
  fi
  "${args[@]}" "$TEST_PKG/$RUNNER" >"$log" 2>&1 || true
  # AndroidJUnitRunner's final line is "INSTRUMENTATION_CODE: -1" (its
  # finish() always reports Activity.RESULT_OK as the process code), so
  # the JUnit4 summary is the gate: success prints "OK (N test[s])",
  # a failure prints "FAILURES" + the failing methods.
  if grep -q "FAILURES" "$log" || ! grep -qE "^OK \([1-9]" "$log"; then
    echo "leg '$1' FAILED - tail of $log:" >&2
    tail -n 40 "$log" >&2
    return 1
  fi
  grep "^OK (" "$log" | head -n 2
}

fail() {
  echo "UI lane failed at: $1" >&2
  echo "--- logcat tail (last 4000 lines)" >&2
  adb -s "$SERIAL" logcat -d -v time -t 4000 >&2 || true
}

# Clean app data plus the app language $1: the state every plain-suite
# pass starts from (an earlier pass leaves its import profile behind).
fresh_app() {
  adb -s "$SERIAL" shell am force-stop "$PKG"
  adb -s "$SERIAL" shell pm clear "$PKG" >/dev/null
  adb -s "$SERIAL" shell cmd locale set-app-locales "$PKG" --locales "$1"
}

# 0: build both APKs once, start from a clean install.
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon
adb -s "$SERIAL" uninstall "$PKG" >/dev/null 2>&1 || true
adb -s "$SERIAL" uninstall "$TEST_PKG" >/dev/null 2>&1 || true
adb -s "$SERIAL" install "$APP_APK"
adb -s "$SERIAL" install "$TEST_APK"

# 1: the plain suite (the persistence legs must never run as part of it -
#    the lane orchestrates their kills). The UI tests run in both app
#    languages: longer German texts move rows and wrap differently.
#    German last: the legs after it and the installed app stay in it.
#    The pages without data come first, in a process that has read no file.
for lang in en de; do
  fresh_app "$lang"
  instrument "plain-empty-$lang" "$PKG.EmptyModelUiTest" "$lang" || { fail "plain suite (EmptyModelUiTest, $lang)"; exit 1; }
  fresh_app "$lang"
  instrument "plain-compose-$lang" "$PKG.ComposeUiTest" "$lang" || { fail "plain suite (ComposeUiTest, $lang)"; exit 1; }
done
instrument plain-context "$PKG.AppContextCheck" || { fail "plain suite (AppContextCheck)"; exit 1; }
instrument plain-cipher "$PKG.KeystoreCipherCheck" || { fail "plain suite (KeystoreCipherCheck)"; exit 1; }
instrument plain-xml "$PKG.RowXmlParityCheck" || { fail "plain suite (RowXmlParityCheck)"; exit 1; }
instrument plain-pdf "$PKG.PdfSeamsCheck" || { fail "plain suite (PdfSeamsCheck)"; exit 1; }

# 2: persistence across a full process restart.
#    Leg 1: the imported model (the C++ state blob + fast-start marker) survives.
adb -s "$SERIAL" shell am force-stop "$PKG"
instrument persist-setup-model "$PKG.PersistenceRestartSetupTest#importFixtureAndArmFastStart" || { fail "persistence setup (model)"; exit 1; }
adb -s "$SERIAL" shell am force-stop "$PKG"
instrument persist-assert-model "$PKG.PersistenceRestartAssertTest#importedModelSurvivesProcessRestart" || { fail "persistence assertion (model)"; exit 1; }
#    Leg 2: the settings store (DataStore) survives.
adb -s "$SERIAL" shell am force-stop "$PKG"
instrument persist-setup-settings "$PKG.PersistenceRestartSetupTest#flipFastStartToggles" || { fail "persistence setup (settings)"; exit 1; }
adb -s "$SERIAL" shell am force-stop "$PKG"
instrument persist-assert-settings "$PKG.PersistenceRestartAssertTest#fastStartTogglesSurviveProcessRestart" || { fail "persistence assertion (settings)"; exit 1; }

#    Leg 3: the balance sheet survives an import after a restart with fast start off.
adb -s "$SERIAL" shell am force-stop "$PKG"
instrument persist-setup-sheet "$PKG.PersistenceRestartSetupTest#importFixtureAndAddLiability" || { fail "persistence setup (sheet)"; exit 1; }
adb -s "$SERIAL" shell am force-stop "$PKG"
instrument persist-assert-sheet "$PKG.PersistenceRestartAssertTest#liabilitySurvivesAnImportAfterRestart" || { fail "persistence assertion (sheet)"; exit 1; }

echo "UI lane green: plain suite (UI tests in English and German) + persistence across a full process restart (three legs)"
