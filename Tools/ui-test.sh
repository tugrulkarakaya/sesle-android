#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ "$(uname -s)" != Darwin ]]; then
    echo 'These tests require Xcode and an iOS simulator.' >&2
    exit 1
fi
device_type="${1:-com.apple.CoreSimulator.SimDeviceType.iPhone-16}"
runtime="${2:-}"
# Use a new simulator so user data, accounts and permissions remain untouched.
args=("Sesle UI $$" "$device_type")
if [[ -n "$runtime" ]]; then args+=("$runtime"); fi
device=$(xcrun simctl create "${args[@]}")
clean_simulator() {
    xcrun simctl shutdown "$device" 2>/dev/null || true
    xcrun simctl delete "$device"
}
trap clean_simulator EXIT
xcodebuild -project Sesle.xcodeproj -scheme Sesle -configuration Debug \
    -destination "platform=iOS Simulator,id=$device" \
    -derivedDataPath "$PWD/DerivedData" -parallel-testing-enabled NO \
    -only-testing:SesleUITests test
