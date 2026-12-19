#!/usr/bin/env bash
# Packages the unsigned iOS .app into an .ipa plus ios-latest.json.
#
# Usage: package-ios.sh <version> <dev|prod|pr> <github-repo> <app-path> <out-dir>
#
# Produces in <out-dir>: ProLibertateGames-<version>-ios-unsigned.ipa,
# ProLibertateGames-ios-unsigned.ipa (fixed name) and ios-latest.json. Download
# URLs point at the rolling GitHub release ios-<channel>, which site/index.html
# reads. Prints "versioned=<name>" to $GITHUB_OUTPUT when set.
set -euo pipefail

version="$1"
channel="$2"
repo="$3"
app="$4"
out="$5"

test -d "$app"
rm -rf "$out"
mkdir -p "$out/work/Payload"
cp -R "$app" "$out/work/Payload/"
versioned="ProLibertateGames-${version}-ios-unsigned.ipa"
fixed="ProLibertateGames-ios-unsigned.ipa"
(cd "$out/work" && zip -qry "../$versioned" Payload)
cp "$out/$versioned" "$out/$fixed"
rm -rf "$out/work"

base="https://github.com/${repo}/releases/download/ios-${channel}"
sha="$(shasum -a 256 "$out/$versioned" | cut -d' ' -f1)"
manifest_channel="$channel"
[ "$channel" = "prod" ] && manifest_channel="production"
jq -n \
  --arg tag "$version" \
  --arg channel "$manifest_channel" \
  --arg name "$versioned" \
  --arg url "$base/$versioned" \
  --arg permalink "$base/$fixed" \
  --arg sha256 "$sha" \
  '{tag: $tag, channel: $channel, name: $name, url: $url, permalink: $permalink, sha256: $sha256}' \
  > "$out/ios-latest.json"
cat "$out/ios-latest.json"
[ -z "${GITHUB_OUTPUT:-}" ] || echo "versioned=$versioned" >> "$GITHUB_OUTPUT"
