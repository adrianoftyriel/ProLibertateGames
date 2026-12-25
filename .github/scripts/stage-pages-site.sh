#!/usr/bin/env bash
# Assembles the Cloudflare Pages site for apps.saskvalleytech.com/plg into ./pages-out.
#
# Usage: stage-pages-site.sh <prod|dev> <tag> <apk-path> [linux-path] [windows-path]
#
# A Pages deploy replaces the whole site, and both channels live in one site,
# so this stages the channel being published and then re-fetches the *other*
# channel's current files from the live site so the deploy does not erase them.
set -euo pipefail

channel="$1"
tag="$2"
apk="$3"
linux_file="${4:-}"
windows_file="${5:-}"
base="${PAGES_BASE_URL:-https://apps.saskvalleytech.com/plg}"
r2_base="${PLG_R2_PUBLIC_URL:-}"
r2_base="${r2_base%/}"
out="pages-out"
limit=$((25 * 1024 * 1024)) # Cloudflare Pages: 25 MiB per file

case "$channel" in prod) other=dev ;; dev) other=prod ;; *) echo "bad channel: $channel" >&2; exit 2 ;; esac

rm -rf "$out"
mkdir -p "$out/$channel" "$out/$other" "$out/join"
cp site/index.html site/404.html site/_headers "$out/"
cp site/join/index.html "$out/join/"

name="$(basename "$apk")"
cp "$apk" "$out/$channel/$name"
cp "$apk" "$out/$channel/ProLibertateGames.apk"

linux_name=""
linux_sha=""
if [ -n "$linux_file" ] && [ -f "$linux_file" ]; then
  linux_name="$(basename "$linux_file")"
  linux_sha="$(sha256sum "$linux_file" | awk '{print $1}')"
fi

windows_name=""
windows_sha=""
if [ -n "$windows_file" ] && [ -f "$windows_file" ]; then
  windows_name="$(basename "$windows_file")"
  windows_sha="$(sha256sum "$windows_file" | awk '{print $1}')"
fi

# node rather than jq: node is always present on the runner and keeps this script portable.
node -e '
const [tag, apkName, apkUrl, channel, r2Base, linuxName, linuxSha, winName, winSha] = process.argv.slice(1);
const manifest = { tag, apkName, apkUrl, channel };
if (r2Base && (linuxName || winName)) {
  manifest.desktop = {};
  if (linuxName) {
    manifest.desktop.linux = {
      name: linuxName,
      url: `${r2Base}/${channel}/${linuxName}`,
      permalink: `${r2Base}/${channel}/ProLibertateGames-linux-x86_64.AppImage`,
      sha256: linuxSha,
    };
  }
  if (winName) {
    manifest.desktop.windows = {
      name: winName,
      url: `${r2Base}/${channel}/${winName}`,
      permalink: `${r2Base}/${channel}/ProLibertateGames-windows-x64.zip`,
      sha256: winSha,
    };
  }
}
console.log(JSON.stringify(manifest, null, 2));
' "$tag" "$name" "$base/$channel/$name" "$channel" "$r2_base" \
  "$linux_name" "$linux_sha" "$windows_name" "$windows_sha" > "$out/$channel/latest.json"

# PLG_SKIP_OTHER=1 is for the very first deploy, when the site does not exist
# yet and the domain answers 403 (Cloudflare error 1014) instead of 404.
if [ -n "${PLG_SKIP_OTHER:-}" ]; then
  echo "PLG_SKIP_OTHER set; not carrying over $other."
  rm -rf "$out/$other"
  find "$out" -type f | sort
  exit 0
fi

# Carry the other channel over. 404 means it was never published; any other
# failure must stop the deploy rather than silently dropping that channel.
code="$(curl -sS -o "$out/$other/latest.json" -w '%{http_code}' "$base/$other/latest.json" || true)"
: "${code:=000}"
# Cloudflare error 1014 (403 + "error code: 1014") means the domain's CNAME
# points at a Pages project that does not exist yet, so there is nothing to
# preserve — the same as a 404, and what a push-triggered first deploy sees.
if [ "$code" = 403 ] && grep -q 'error code: 1014' "$out/$other/latest.json" 2>/dev/null; then
  code=404
fi
if [ "$code" = 404 ]; then
  echo "No $other channel published yet; skipping."
  rm -rf "$out/$other"
elif [ "$code" = 200 ] && ! other_name="$(node -p 'const j = JSON.parse(require("fs").readFileSync(process.argv[1], "utf8")); if (!j.apkName) process.exit(1); j.apkName' "$out/$other/latest.json" 2>/dev/null)"; then
  # A 200 that is not our JSON: Pages without a 404.html answers unknown paths
  # with index.html. Nothing is published on that channel.
  echo "No $other channel published yet (200 but no latest.json); skipping."
  rm -rf "$out/$other"
elif [ "$code" = 200 ]; then
  curl -fsS -o "$out/$other/$other_name" "$base/$other/$other_name"
  cp "$out/$other/$other_name" "$out/$other/ProLibertateGames.apk"
else
  echo "Fetching $other/latest.json returned HTTP $code; refusing to deploy." >&2
  exit 1
fi

find "$out" -name '*.apk' -size +"${limit}c" -print | grep . >&2 && {
  echo "APK exceeds Cloudflare Pages' 25 MiB per-file limit." >&2; exit 1; } || true
find "$out" -type f | sort
