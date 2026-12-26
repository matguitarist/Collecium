#!/bin/zsh
# Builds the Mac app with XcodeGen and xcodebuild. Products stay outside the repo. Android has its own in android/.
# Usage: ./build.sh            Debug, "Collecium Debug", with its own library
#        ./build.sh --release  Release (sandboxed)
#        ./build.sh --open     also open it
set -euo pipefail
cd "${0:A:h}"
xcodegen -q
dd=~/Library/Developer/Collecium/dd
config=Debug
[[ " $* " == *" --release "* ]] && config=Release
xcodebuild -project Collecium.xcodeproj -scheme Collecium -configuration $config -destination 'platform=macOS' \
  -derivedDataPath $dd build 2>&1 | grep -E 'error:|warning: .*\.swift|\.swift.*warning:|BUILD (SUCCEEDED|FAILED)' | sort -u || true
app=$dd/Build/Products/$config/Collecium.app
[[ -d $app ]] || { echo "build failed"; exit 1; }
if [[ " $* " == *" --open "* ]]; then open "$app"; fi
