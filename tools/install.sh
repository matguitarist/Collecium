#!/bin/zsh
# Builds the Release app, signs it with the Developer ID, and installs it in /Applications. It publishes nothing.
# Usage: tools/install.sh           build, sign, install
#        tools/install.sh --check   build and sign only
set -euo pipefail
cd ${0:A:h}/..
identity=$(security find-identity -v -p codesigning | grep -o '"Developer ID Application: [^"]*"' | head -1 | tr -d '"')
[[ -n $identity ]] || { print "No Developer ID Application certificate." >&2; exit 1 }
./build.sh --release
built=~/Library/Developer/Collecium/dd/Build/Products/Release/Collecium.app
out=~/Library/Developer/Collecium/install; app=$out/Collecium.app
/bin/rm -rf $out; mkdir -p $out
ditto --noextattr --norsrc $built $app
# What the build granted, without the debugger's key.
granted=$out/granted.plist
codesign -d --entitlements - --xml $built > $granted 2>/dev/null
/usr/libexec/PlistBuddy -c 'Delete :com.apple.security.get-task-allow' $granted >/dev/null 2>&1 || true
codesign --force --timestamp --options runtime --sign $identity --entitlements $granted $app
codesign --verify --deep --strict $app
version=$(/usr/libexec/PlistBuddy -c 'Print CFBundleShortVersionString' $app/Contents/Info.plist)
[[ " $* " == *" --check "* ]] && { print "SIGNED $version $app"; exit 0 }
installed=/Applications/Collecium.app
running() { pgrep -f "^$installed/Contents/MacOS/Collecium( |$)" >/dev/null }
wasopen=0
# Quit it normally, and wait for it to be gone before replacing it.
if running; then
  wasopen=1
  osascript -e 'tell application id "io.github.matguitarist.collecium" to quit'
  for i in {1..30}; do running || break; sleep 0.5; done
  running && { print "Collecium is still open; quit it and run this again." >&2; exit 1 }
fi
/bin/rm -rf $installed
ditto $app $installed
(( wasopen )) && open $installed
print "INSTALLED $version"
