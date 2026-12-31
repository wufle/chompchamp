#!/bin/bash
# Build the iOS app for the simulator and bundle the planner page.
# Usage: ios/build.sh [Debug|Release]
set -euo pipefail
cd "$(dirname "$0")/.."
MODE="${1:-Debug}"
DERIVED="${IOS_DERIVED_DATA:-ios/build}"

python3 web/build.py

xcodebuild -project ios/ChompChamp.xcodeproj -scheme ChompChamp -configuration "$MODE" \
  -sdk iphonesimulator -destination 'generic/platform=iOS Simulator' -derivedDataPath "$DERIVED" build

echo "Built $DERIVED/Build/Products/$MODE-iphonesimulator/ChompChamp.app"
