#!/usr/bin/env bash
# Uploads versioned and permanent desktop release artifacts (Linux AppImage and
# Windows portable ZIP) to Cloudflare R2.
#
# Usage: upload-r2.sh <prod|dev> <linux-file> <windows-file>
set -euo pipefail

channel="$1"
linux_file="$2"
windows_file="$3"

case "$channel" in
  prod|dev) ;;
  *) echo "Bad channel: $channel (expected prod or dev)" >&2; exit 2 ;;
esac

if [ -z "${PLG_R2_PUBLIC_URL:-}" ]; then
  echo "PLG_R2_PUBLIC_URL is not set. Enable Cloudflare R2, create the bucket, and configure PLG_R2_PUBLIC_URL in Gitea Actions secrets/variables." >&2
  exit 1
fi

for f in "$linux_file" "$windows_file"; do
  if [ ! -f "$f" ]; then
    echo "Desktop artifact not found: $f" >&2
    exit 1
  fi
done

bucket="${PLG_R2_BUCKET:-plg-downloads}"
linux_name="$(basename "$linux_file")"
windows_name="$(basename "$windows_file")"

upload_object() {
  local key="$1"
  local file="$2"
  local content_type="$3"
  echo "Uploading $file -> r2://$bucket/$key"
  npx --yes wrangler@3 r2 object put "${bucket}/${key}" \
    --file "$file" \
    --content-type "$content_type" \
    --remote
}

upload_object "${channel}/${linux_name}" "$linux_file" "application/octet-stream"
upload_object "${channel}/ProLibertateGames-linux-x86_64.AppImage" "$linux_file" "application/octet-stream"
upload_object "${channel}/${windows_name}" "$windows_file" "application/zip"
upload_object "${channel}/ProLibertateGames-windows-x64.zip" "$windows_file" "application/zip"
