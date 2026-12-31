#!/usr/bin/env bash
# Packages self-contained Linux (.AppImage) and Windows (.zip) desktop bundles
# on a Linux host/runner using jlink + appimagetool + mingw-w64.
#
# Usage: package-desktop.sh <version> <prod|dev> <output-dir>
set -euo pipefail

version="$1"
channel="$2"
out_dir="$3"

case "$channel" in
  prod)
    app_name="Pro Libertate Games"
    wm_class="org-prolibertate-games-desktop-MainKt"
    desktop_id="org.prolibertate.games"
    exe_name="ProLibertateGames.exe"
    ;;
  dev)
    app_name="Pro Libertate Games DEV"
    wm_class="org-prolibertate-games-desktop-MainKt"
    desktop_id="org.prolibertate.games.dev"
    exe_name="ProLibertateGames-DEV.exe"
    ;;
  *)
    echo "Unknown channel: $channel (expected prod or dev)" >&2
    exit 2
    ;;
esac

if [ -z "${JAVA_HOME:-}" ]; then
  JAVA_HOME="$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")"
fi
jlink_bin="$JAVA_HOME/bin/jlink"
if [ ! -x "$jlink_bin" ]; then
  echo "jlink not found at $jlink_bin" >&2
  exit 1
fi

linux_libs="desktop/build/staged/linux-x64/app"
windows_libs="desktop/build/staged/windows-x64/app"
if [ ! -d "$linux_libs" ] || [ ! -d "$windows_libs" ]; then
  echo "Missing staged desktop libs. Run :desktop:stageLinuxLibs :desktop:stageWindowsLibs first." >&2
  exit 1
fi

cache_dir="${PLG_PACKAGING_CACHE:-$HOME/.cache/plg-packaging}"
work_dir="$(mktemp -d)"
trap 'rm -rf "$work_dir"' EXIT
mkdir -p "$out_dir" "$cache_dir"

modules="java.base,java.desktop,java.logging,java.management,java.naming,jdk.unsupported,jdk.crypto.ec"

# Generate channel-matched PNG (256x256) and ICO (16/32/48/256) icons.
icon_png="$work_dir/app.png"
icon_ico="$work_dir/app.ico"
"$JAVA_HOME/bin/java" -Djava.awt.headless=true -cp "$linux_libs/*" \
  org.prolibertate.games.desktop.DesktopIconRendererKt "$channel" "$icon_png" "$icon_ico"

# ---------------------------------------------------------------------------
# 1. Linux x86_64 AppImage
# ---------------------------------------------------------------------------
appdir="$work_dir/AppDir"
mkdir -p "$appdir/app"
cp "$linux_libs"/*.jar "$appdir/app/"
cp "$icon_png" "$appdir/$desktop_id.png"
cp "$icon_png" "$appdir/.DirIcon"

"$jlink_bin" \
  --add-modules "$modules" \
  --strip-debug \
  --no-man-pages \
  --no-header-files \
  --compress=2 \
  --output "$appdir/runtime"

cat > "$appdir/AppRun" <<'EOF'
#!/usr/bin/env bash
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
exec "$HERE/runtime/bin/java" -Xmx512m -cp "$HERE/app/*" org.prolibertate.games.desktop.MainKt "$@"
EOF
chmod +x "$appdir/AppRun"

cat > "$appdir/$desktop_id.desktop" <<EOF
[Desktop Entry]
Type=Application
Name=$app_name
Comment=Classic card, dice, puzzle & board games
Exec=AppRun
Icon=$desktop_id
Categories=Game;BoardGame;CardGame;
StartupWMClass=$wm_class
Terminal=false
EOF

# Verify the bundled jlink runtime + classpath boots cleanly without X11.
"$appdir/AppRun" --smoke-test

appimagetool_version="1.9.1"
appimagetool_url="https://github.com/AppImage/appimagetool/releases/download/${appimagetool_version}/appimagetool-x86_64.AppImage"
appimagetool_sha256="ed4ce84f0d9caff66f50bcca6ff6f35aae54ce8135408b3fa33abfc3cb384eb0"
appimagetool="$cache_dir/appimagetool-${appimagetool_version}-x86_64.AppImage"
if [ ! -x "$appimagetool" ] || ! echo "${appimagetool_sha256}  ${appimagetool}" | sha256sum -c - >/dev/null 2>&1; then
  rm -f "$appimagetool"
  curl -fsSL -o "$appimagetool" "$appimagetool_url"
  echo "${appimagetool_sha256}  ${appimagetool}" | sha256sum -c -
  chmod +x "$appimagetool"
fi

linux_out="$out_dir/ProLibertateGames-${version}-linux-x86_64.AppImage"
APPIMAGE_EXTRACT_AND_RUN=1 ARCH=x86_64 "$appimagetool" --no-appstream "$appdir" "$linux_out"
chmod +x "$linux_out"

# ---------------------------------------------------------------------------
# 2. Windows x64 portable ZIP (cross-built on Linux)
# ---------------------------------------------------------------------------
win_jdk_url="https://github.com/adoptium/temurin17-binaries/releases/download/jdk-17.0.21.1%2B2/OpenJDK17U-jdk_x64_windows_hotspot_17.0.21.1_2.zip"
win_jdk_sha256="eafba0944f777abdc74d5aad16049c9b5a1275b6ce99e2939ba9f7f3e6f08c87"
win_jdk_zip="$cache_dir/temurin-17.0.21.1+2-windows-x64.zip"
if [ ! -s "$win_jdk_zip" ] || ! echo "${win_jdk_sha256}  ${win_jdk_zip}" | sha256sum -c - >/dev/null 2>&1; then
  rm -f "$win_jdk_zip"
  curl -fsSL -o "$win_jdk_zip" "$win_jdk_url"
  echo "${win_jdk_sha256}  ${win_jdk_zip}" | sha256sum -c -
fi

win_jdk_dir="$work_dir/win-jdk"
mkdir -p "$win_jdk_dir"
unzip -q "$win_jdk_zip" -d "$win_jdk_dir"
win_jmods="$(find "$win_jdk_dir" -maxdepth 2 -type d -name jmods | head -n 1)"
if [ -z "$win_jmods" ]; then
  echo "Failed to locate jmods inside Windows JDK archive" >&2
  exit 1
fi

win_bundle_name="ProLibertateGames-${version}"
win_bundle="$work_dir/$win_bundle_name"
mkdir -p "$win_bundle/app"
cp "$windows_libs"/*.jar "$win_bundle/app/"

"$jlink_bin" \
  --module-path "$win_jmods" \
  --add-modules "$modules" \
  --strip-debug \
  --no-man-pages \
  --no-header-files \
  --compress=2 \
  --output "$win_bundle/runtime"

win_build="$work_dir/win-launcher"
mkdir -p "$win_build"
cp desktop/packaging/launcher.c desktop/packaging/launcher.rc "$win_build/"
cp "$icon_ico" "$win_build/app.ico"
x86_64-w64-mingw32-windres "$win_build/launcher.rc" -O coff -o "$win_build/launcher.res"
x86_64-w64-mingw32-gcc -O2 -Wall -Wextra -mwindows -municode \
  "$win_build/launcher.c" "$win_build/launcher.res" -o "$win_bundle/$exe_name"

cat > "$win_bundle/README.txt" <<EOF
$app_name ($version)

Extract this entire folder anywhere, then double-click $exe_name to play.
Keep the 'app' and 'runtime' folders next to $exe_name.
EOF

win_out="$out_dir/ProLibertateGames-${version}-windows-x64.zip"
(cd "$work_dir" && zip -qr - "$win_bundle_name") > "$win_out"

# Verify Windows archive contents and native Skiko isolation.
zip_listing="$(unzip -l "$win_out")"
echo "$zip_listing" | grep -q "$win_bundle_name/runtime/bin/javaw.exe" || {
  echo "Missing runtime/bin/javaw.exe in $win_out" >&2; exit 1; }
echo "$zip_listing" | grep -q "$win_bundle_name/$exe_name" || {
  echo "Missing $exe_name in $win_out" >&2; exit 1; }
echo "$zip_listing" | grep -q "skiko-awt-runtime-windows-x64-" || {
  echo "Missing Windows Skiko runtime in $win_out" >&2; exit 1; }
if echo "$zip_listing" | grep -q "skiko-awt-runtime-linux-"; then
  echo "Linux Skiko runtime leaked into Windows archive $win_out" >&2
  exit 1
fi

echo "Packaged:"
ls -lh "$linux_out" "$win_out"
