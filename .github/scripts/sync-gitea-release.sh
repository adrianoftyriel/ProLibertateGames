#!/usr/bin/env bash
# Mirrors a build's packages into a Gitea Release, so Gitea carries every
# package GitHub Actions built.
#
# Usage: sync-gitea-release.sh <dev|prod> <version-tag> <commit-sha> <file>...
#
# Env: GITEA_TOKEN (required; unset -> skip with a message, exit 0)
#      GITEA_URL   (default https://git.wallacenet.ca)
#      GITEA_REPO  (default devadmin/ProLibertateGames)
#
# Creates or updates the release for <version-tag> (prerelease for dev, a normal
# release for prod) and uploads every file as an asset, deleting any asset of the
# same name first so a re-run is clean. The token is passed in a private curl
# config file, never on the command line, and is never printed.
set -euo pipefail

if [ "$#" -lt 4 ]; then
  echo "usage: $0 <dev|prod> <version-tag> <commit-sha> <file>..." >&2
  exit 2
fi
channel="$1"; tag="$2"; sha="$3"; shift 3

case "$channel" in
  dev) prerelease=true ;;
  prod) prerelease=false ;;
  *) echo "Bad channel: $channel (expected dev or prod)" >&2; exit 2 ;;
esac

if [ -z "${GITEA_TOKEN:-}" ]; then
  echo "GITEA_TOKEN is not set; skipping the Gitea release sync."
  echo "Add a Gitea access token (write:repository) as the GITEA_TOKEN secret on GitHub to enable it."
  exit 0
fi

gitea="${GITEA_URL:-https://git.wallacenet.ca}"
gitea="${gitea%/}"
repo="${GITEA_REPO:-devadmin/ProLibertateGames}"
api="$gitea/api/v1/repos/$repo"

for f in "$@"; do
  [ -f "$f" ] || { echo "Package not found: $f" >&2; exit 1; }
done

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
umask 077
printf 'header = "Authorization: token %s"\n' "$GITEA_TOKEN" > "$work/curl.cfg"
body="$work/body.json"

urlenc() { jq -rn --arg v "$1" '$v | @uri'; }

# call <method> <url> [curl args...]: response body in $body, prints the status.
call() {
  local method="$1" url="$2"; shift 2
  curl -sS -K "$work/curl.cfg" -X "$method" -o "$body" -w '%{http_code}' "$url" "$@"
}

expect() { # expect <what> <actual> <allowed...>
  local what="$1" got="$2"; shift 2
  local ok
  for ok in "$@"; do [ "$got" = "$ok" ] && return 0; done
  echo "$what failed: HTTP $got" >&2
  head -c 500 "$body" >&2 || true
  echo >&2
  exit 1
}

short="${sha:0:7}"
payload="$(jq -n \
  --arg tag "$tag" --arg sha "$sha" --arg name "$tag" \
  --arg notes "Build $tag from ${short}, built by GitHub Actions." \
  --argjson pre "$prerelease" \
  '{tag_name: $tag, target_commitish: $sha, name: $name, body: $notes, prerelease: $pre, draft: false}')"

code="$(call GET "$api/releases/tags/$(urlenc "$tag")")"
if [ "$code" = 200 ]; then
  id="$(jq -r '.id' "$body")"
  echo "Updating existing Gitea release $tag (id $id)."
  edit="$(jq -n --arg name "$tag" --arg notes "Build $tag from ${short}, built by GitHub Actions." \
    --argjson pre "$prerelease" '{name: $name, body: $notes, prerelease: $pre, draft: false}')"
  code="$(call PATCH "$api/releases/$id" -H 'Content-Type: application/json' -d "$edit")"
  expect "Updating release" "$code" 200
elif [ "$code" = 404 ]; then
  echo "Creating Gitea release $tag."
  code="$(call POST "$api/releases" -H 'Content-Type: application/json' -d "$payload")"
  expect "Creating release" "$code" 201
  id="$(jq -r '.id' "$body")"
else
  expect "Looking up release $tag" "$code" 200 404
fi

# Existing assets by name -> id, fetched fresh after the release exists.
code="$(call GET "$api/releases/$id/assets")"
expect "Listing assets" "$code" 200
assets="$(cat "$body")"

for f in "$@"; do
  name="$(basename "$f")"
  jq -r --arg n "$name" '.[] | select(.name == $n) | .id' <<<"$assets" | while read -r aid; do
    [ -n "$aid" ] || continue
    echo "Deleting existing asset $name (id $aid)."
    code="$(call DELETE "$api/releases/$id/assets/$aid")"
    expect "Deleting asset $name" "$code" 204
  done
  echo "Uploading $name ($(du -h "$f" | cut -f1))."
  code="$(call POST "$api/releases/$id/assets?name=$(urlenc "$name")" -F "attachment=@$f")"
  expect "Uploading $name" "$code" 201
done

echo "Gitea release $tag synced: $gitea/$repo/releases/tag/$(urlenc "$tag")"
