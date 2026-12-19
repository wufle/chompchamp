#!/bin/bash
# Build the iOS app for the simulator and bundle the planner page.
# Usage: ios/build.sh [Debug|Release]
# To include chart files for local testing: CHARTS="a.pmtiles b.pmtiles" ios/build.sh
set -euo pipefail
cd "$(dirname "$0")/.."
MODE="${1:-Debug}"
DERIVED="${IOS_DERIVED_DATA:-ios/build}"

python3 web/build.py

SETTINGS=()
if [ -n "${CHARTS:-}" ]; then
  abs=()
  for f in $CHARTS; do
    abs+=("$(cd "$(dirname "$f")" && pwd)/$(basename "$f")")
  done
  SETTINGS+=("CHARTS=${abs[*]}")
fi

xcodebuild -project ios/ChompChamp.xcodeproj -scheme ChompChamp -configuration "$MODE" \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath "$DERIVED" \
  "${SETTINGS[@]}" build

echo "Built $DERIVED/Build/Products/$MODE-iphonesimulator/ChompChamp.app"
