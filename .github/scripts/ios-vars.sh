#!/usr/bin/env bash
# Works out the iOS version stamp for a build and exports it for later steps.
#
# Usage: ios-vars.sh <dev|prod|pr>
#
# Reads plgVersionSeries / plgVersionRunOffset from gradle.properties and
# GITHUB_RUN_NUMBER, so the version is identical to the Android and desktop
# builds of the same workflow run (build number = run number + offset).
# Writes step outputs to $GITHUB_OUTPUT and PLG_CHANNEL to $GITHUB_ENV.
set -euo pipefail

channel="${1:?usage: ios-vars.sh <dev|prod|pr>}"
prod_series="$(sed -n 's/^plgVersionSeries=//p' gradle.properties)"
test -n "$prod_series"
dev_series="$(sed -n 's/^plgDevVersionSeries=//p' gradle.properties)"
dev_series="${dev_series:-$prod_series}"
if [ "$channel" = "prod" ]; then
  series="$prod_series"
else
  series="$dev_series"
fi
offset="$(sed -n 's/^plgVersionRunOffset=//p' gradle.properties)"
test -n "$offset"
build=$(( ${GITHUB_RUN_NUMBER:?GITHUB_RUN_NUMBER is not set} + offset ))

case "$channel" in
  prod)
    version="v${series}.${build}"
    plg_channel="production"
    bundle_suffix=""
    display_name="Pro Libertate Games"
    url_scheme="plg"
    icon="AppIcon"
    short_version="${series}.${build}"
    ;;
  dev)
    version="v${series}.${build}-dev"
    plg_channel="dev"
    bundle_suffix=".dev"
    display_name="PLG DEV"
    url_scheme="plg-dev"
    icon="AppIconDev"
    short_version="${series}.${build}"
    ;;
  pr)
    version="v${series}.0-pr"
    plg_channel=""
    bundle_suffix=".dev"
    display_name="PLG DEV"
    url_scheme="plg-dev"
    icon="AppIconDev"
    short_version="${series}.0"
    ;;
  *) echo "bad channel: $channel" >&2; exit 2 ;;
esac

# The shared module stamps PlgBuildInfo from this, as for Android and desktop.
echo "PLG_CHANNEL=$plg_channel" >> "$GITHUB_ENV"

{
  echo "version=$version"
  echo "channel=$channel"
  echo "short_version=$short_version"
  echo "build_number=$build"
  echo "bundle_suffix=$bundle_suffix"
  echo "display_name=$display_name"
  echo "url_scheme=$url_scheme"
  echo "icon=$icon"
} >> "$GITHUB_OUTPUT"
