#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
python3 Tools/check.py
swift test -j 3
swiftc -frontend -parse -target arm64-apple-ios17.4 -D SESLE_APP App/*.swift Shared/*.swift
swiftc -frontend -parse -target arm64-apple-ios17.4 Keyboard/*.swift Shared/VoiceBridge.swift
swiftc -frontend -parse -target arm64-apple-ios17.4 Live/*.swift Shared/RecordingIntents.swift
swiftc -frontend -parse -target arm64-apple-ios17.4 UITests/*.swift
bash -n Tools/ui-test.sh
plutil -lint -- Sesle.xcodeproj/project.pbxproj App/*.plist Keyboard/*.plist Live/*.plist \
    App/*.entitlements Keyboard/*.entitlements App/*.lproj/*.strings Keyboard/*.lproj/*.strings \
    App/*.xcprivacy Keyboard/*.xcprivacy Live/*.xcprivacy
if [[ "$(uname -s)" == Darwin ]]; then
    command -v xcodebuild >/dev/null
    xcodebuild -project Sesle.xcodeproj -scheme Sesle -configuration Debug \
        -destination 'generic/platform=iOS Simulator' \
        -derivedDataPath "$PWD/DerivedData" CODE_SIGNING_ALLOWED=NO build
else
    echo 'Apple SDK unavailable. Swift parsing passed. The iOS app and extensions still require Xcode.'
fi
