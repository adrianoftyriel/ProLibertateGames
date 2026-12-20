#!/usr/bin/env bash
# Refreshes the rolling GitHub release (ios-dev or ios-prod) with a new .ipa.
#
# Usage: publish-ios-release.sh <ios-dev|ios-prod> <version> <ios-out-dir>
#
# Needs GH_TOKEN, GITHUB_SHA and a checkout with an `origin` remote (GitHub).
set -euo pipefail

tag="$1"
version="$2"
out="$3"

# The tag follows the commit that was built.
git tag -f "$tag" "$GITHUB_SHA"
git push -f origin "refs/tags/$tag"

if [ "$tag" = "ios-prod" ]; then
  title="iOS production ($version)"
  prerelease=false
else
  title="iOS dev ($version)"
  prerelease=true
fi
notes="Unsigned iOS build $version from ${GITHUB_SHA::7}. Install it with SideStore, AltStore or Sideloadly."

if gh release view "$tag" >/dev/null 2>&1; then
  gh release edit "$tag" --title "$title" --notes "$notes" --prerelease="$prerelease"
else
  gh release create "$tag" --title "$title" --notes "$notes" --prerelease="$prerelease" --verify-tag
fi

# New files first, so the fixed-name .ipa and ios-latest.json are never
# missing; then drop the older versioned builds.
current="ProLibertateGames-${version}-ios-unsigned.ipa"
gh release upload "$tag" \
  "$out/$current" \
  "$out/ProLibertateGames-ios-unsigned.ipa" \
  "$out/ios-latest.json" \
  --clobber
gh release view "$tag" --json assets --jq '.assets[].name' | while read -r name; do
  [ -n "$name" ] || continue
  case "$name" in
    "$current" | ProLibertateGames-ios-unsigned.ipa) ;;
    ProLibertateGames-*-ios-unsigned.ipa) gh release delete-asset "$tag" "$name" --yes ;;
  esac
done
