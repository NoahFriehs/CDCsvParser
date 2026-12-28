#!/usr/bin/env bash
# Puts the Windows app together on Linux: build/windows/CDCsvParser (a folder that runs as it is), CDCsvParser-windows.zip and CDCsvParser-setup.exe.
#   WIN_JDK=<an unpacked Windows x64 JDK 17>  package.sh
# The core and the launcher are cross-built with MinGW, the installer is made by NSIS; IN_MINGW is put before those commands where MinGW lives in a container
# (it must see the project and WIN_JDK under their own paths). The local jlink builds the Windows runtime out of WIN_JDK's modules.
set -euo pipefail
cd "$(dirname "$0")/../.."
root=$PWD; out=$root/desktopApp/build/windows; app=$out/CDCsvParser
: "${WIN_JDK:?an unpacked Windows x64 JDK 17}"; : "${JAVA_HOME:?a JDK 17}"
[ -f "$WIN_JDK/include/win32/jni_md.h" ] || { echo "$WIN_JDK is no Windows JDK" >&2; exit 1; }

./gradlew :desktopApp:appJars :desktopApp:copyBuildName ${GRADLE_ARGS:-}
${IN_MINGW:-} mingw64-cmake -G Ninja -S "$root/desktopApp/windows" -B "$out/native" -DCMAKE_BUILD_TYPE=Release -DJNI_HOME="$WIN_JDK"
${IN_MINGW:-} ninja -j "${JOBS:-4}" -C "$out/native"

rm -rf "$app"; mkdir -p "$app/app/resources"
cp "$root"/desktopApp/build/appJars/*.jar "$app/app/"
cp "$out/native/cdcsvparser.dll" "$app/app/resources/"
cp "$root/desktopApp/build/coreFiles/common/build.properties" "$app/app/resources/"
cp "$out/native/CDCsvParser.exe" "$app/"
# The modules of the Linux package (desktopApp/build.gradle.kts) and Windows' certificate store.
"$JAVA_HOME/bin/jlink" --module-path "$WIN_JDK/jmods" --output "$app/runtime" --strip-debug --no-header-files --no-man-pages --compress=1 \
  --add-modules java.base,java.desktop,java.logging,java.naming,java.prefs,java.sql,jdk.crypto.ec,jdk.crypto.mscapi,jdk.localedata,jdk.unsupported
( cd "$out" && "$JAVA_HOME/bin/jar" --create --no-manifest --file CDCsvParser-windows.zip CDCsvParser )
name=$(sed -n 's/^name=//p' "$app/app/resources/build.properties")
${IN_MINGW:-} makensis -V2 -DSOURCE="$app" -DOUT="$out/CDCsvParser-setup.exe" -DNAME="$name" "$root/desktopApp/windows/installer.nsi"
du -sh "$app" "$out/CDCsvParser-windows.zip" "$out/CDCsvParser-setup.exe"
