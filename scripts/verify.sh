#!/usr/bin/env bash
# The verify loop: assemble, JVM tests, lint - and with --device an
# emulator install, cold start and a uiautomator dump.
#
# Generated from dev-tooling (scripts/verify-android.sh) by its install
# script: edit the source there, not this copy. Repo-neutral on purpose:
# the package comes from app/build.gradle, the launch activity from the
# installed package's launcher entry. A Kotlin Multiplatform `shared/`
# module, when present, runs its Android host tests too and its count
# joins the total; so do the tests of its desktop target and of a
# `desktopApp/` module. Screenshot previews (app/src/screenshotTest) are
# compiled too.
#
# Test results are cleared first: stale result XMLs accumulate across
# runs and once doubled the reported count. The count may rise, never
# fall (a drop means deleted tests): the last count is kept in the git
# dir and a drop fails the run - VERIFY_ACCEPT_DROP=1 accepts a planned
# removal once.
# Screen protection (FLAG_SECURE) blanks screencap, so the device leg
# proves function through the view-hierarchy dump (text + bounds).
#
#   scripts/verify.sh            build + test + lint
#   scripts/verify.sh --device   ... + install, launch, dump
set -uo pipefail

cd "$(dirname "$0")/.."

PKG=$(grep -Eo "applicationId[[:space:]=]+['\"][^'\"]+" app/build.gradle | head -1 | grep -Eo "[^'\"]+$")
[ -n "$PKG" ] || { echo "no applicationId in app/build.gradle" >&2; exit 1; }
ADB="$HOME/Android/Sdk/platform-tools/adb"
DUMP="/tmp/${PKG##*.}-ui.xml"
RESULTS=(app/build/test-results/testDebugUnitTest)
TASKS=(:app:assembleDebug :app:testDebugUnitTest :app:lintDebug)
# Screenshot previews compile only in their own source set: a previewed
# composable's changed signature otherwise first fails in CI.
[ -d app/src/screenshotTest ] && TASKS+=(:app:compileDebugScreenshotTestKotlin)
# The device tests need no device to compile: a hidden or renamed symbol
# otherwise first fails in the UI lane.
[ -d app/src/androidTest ] && TASKS+=(:app:compileDebugAndroidTestKotlin)
if [ -f shared/build.gradle.kts ] || [ -f shared/build.gradle ]; then
  RESULTS+=(shared/build/test-results/testAndroidHostTest)
  TASKS+=(:shared:testAndroidHostTest)
fi
# The PC app shares its code with the phone: a change made for one can break
# the other. Asked by task name, a module may have only some of them.
OPTIONS=()
if [ -d desktopApp ] && [ -d shared/src/desktopTest ]; then
  RESULTS+=(shared/build/test-results/desktopTest desktopApp/build/test-results/test)
  TASKS+=(:shared:desktopTest :desktopApp:test)
  if grep -q 'desktopAppTest' shared/build.gradle.kts 2>/dev/null; then
    RESULTS+=(shared/build/test-results/desktopAppTest)
    TASKS+=(:shared:desktopAppTest)
  fi
  # The native core is built with the SDK's cmake: none is on the PATH here.
  cmake=$(ls -d "$HOME"/Android/Sdk/cmake/*/bin/cmake 2>/dev/null | sort -V | tail -1)
  [ -n "$cmake" ] && OPTIONS+=("-Pcmake=$cmake")
fi
COUNT_FILE="$(git rev-parse --git-dir)/verify-test-count"
export JAVA_HOME="${JAVA_HOME:-$HOME/.jdks/jbr-17.0.14}"

# Install tasks hit every attached device; the physical phone is never a
# target, so a non-emulator serial is a hard stop.
export ANDROID_SERIAL="${ANDROID_SERIAL:-emulator-5554}"
case "$ANDROID_SERIAL" in
  emulator-*) ;;
  *) echo "refusing: ANDROID_SERIAL=$ANDROID_SERIAL is not an emulator" >&2; exit 1 ;;
esac

rm -rf "${RESULTS[@]}"

# --continue: a test failure must not hide the lint result (and vice versa).
./gradlew "${TASKS[@]}" "${OPTIONS[@]}" --parallel --continue --no-daemon -q
status=$?

sum() {
  local d
  for d in "${RESULTS[@]}"; do cat "$d"/*.xml 2>/dev/null; done | grep -o "<testsuite [^>]*" | grep -o " $1=\"[0-9]*\"" \
    | grep -o '[0-9]*' | awk '{s+=$1} END {print s+0}'
}
tests=$(sum tests)
failures=$(( $(sum failures) + $(sum errors) ))
echo "JVM tests: $tests run, $failures failed"

lint_txt=app/build/reports/lint-results-debug.txt
lint_xml=app/build/reports/lint-results-debug.xml
if [ -f "$lint_txt" ]; then
  echo "lint: $(tail -1 "$lint_txt")"
elif [ -f "$lint_xml" ]; then
  echo "lint: $(grep -c 'severity="Error"\|severity="Fatal"' "$lint_xml") errors," \
    "$(grep -c 'severity="Warning"' "$lint_xml") warnings"
fi

if [ "$status" -ne 0 ]; then
  echo "gradle failed (exit $status)" >&2
  exit "$status"
fi

last=$(cat "$COUNT_FILE" 2>/dev/null || echo 0)
if [ "$tests" -lt "$last" ] && [ "${VERIFY_ACCEPT_DROP:-0}" != 1 ]; then
  echo "test count dropped: $last -> $tests (deleted tests?); VERIFY_ACCEPT_DROP=1 accepts it" >&2
  exit 1
fi
echo "$tests" > "$COUNT_FILE"

[ "${1:-}" = "--device" ] || exit 0

"$ADB" get-state >/dev/null 2>&1 || { echo "emulator $ANDROID_SERIAL not attached" >&2; exit 1; }
./gradlew :app:installDebug --no-daemon -q || exit 1
ACTIVITY=$("$ADB" shell cmd package resolve-activity --brief \
  -a android.intent.action.MAIN -c android.intent.category.LAUNCHER "$PKG" | tail -1 | tr -d '\r')
case "$ACTIVITY" in
  */*) ;;
  *) echo "no launcher activity for $PKG: $ACTIVITY" >&2; exit 1 ;;
esac
"$ADB" logcat -c
"$ADB" shell am force-stop "$PKG"
# `am start -W`, not monkey: monkey echoes its args and broke under set -e.
# The old dump goes first, or a failed one would pass as this run's.
rm -f "$DUMP"
"$ADB" shell rm -f /sdcard/ui.xml
"$ADB" shell am start -W -n "$ACTIVITY" >/dev/null || exit 1
sleep 3
# Attribute crashes by package: the emulator's crash buffer carries vendor noise.
# Read whole first: grep -q on the pipe closes it at the first match, and
# pipefail then turns the found crash into "none".
crash=$("$ADB" logcat -d -b crash) || { echo "crash buffer unreadable" >&2; exit 1; }
if grep -qF "$PKG" <<<"$crash"; then
  echo "CRASH in $PKG:" >&2
  grep -F -A20 "$PKG" <<<"$crash" >&2
  exit 1
fi
echo "no $PKG crash"
resumed=$("$ADB" shell dumpsys activity activities)
resumed=$(grep -m1 ResumedActivity <<<"$resumed" | xargs)
echo "foreground: $resumed"
case "$resumed" in
  *"$PKG/"*) ;;
  *) echo "$PKG is not in front" >&2; exit 1 ;;
esac
"$ADB" shell uiautomator dump /sdcard/ui.xml >/dev/null
"$ADB" pull -q /sdcard/ui.xml "$DUMP" || { echo "no ui dump" >&2; exit 1; }
echo "ui dump: $DUMP ($(grep -o 'text="[^"]\+"' "$DUMP" | wc -l) text nodes)"
