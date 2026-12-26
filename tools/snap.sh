#!/bin/zsh
# Snapshots of the Mac app in light and dark, on made-up data. Debug builds only: run ./build.sh first.
# Usage: tools/snap.sh
#        APP_LANG=fr APP_SNAPSHOT_PAGES=collection,settings tools/snap.sh
#        APP_SEED=0 SHOTS=/tmp/Collecium-empty tools/snap.sh    with nothing in it
set -u
app=~/Library/Developer/Collecium/dd/Build/Products/Debug/Collecium.app/Contents/MacOS/Collecium
shots=${SHOTS:-/tmp/Collecium-shots}
store=/tmp/Collecium-test.db
rm -rf ~/Library/Saved\ Application\ State/io.github.matguitarist.collecium.debug.savedState $shots
rm -rf $store ${store:r}
APP_SEED=${APP_SEED:-1} APP_STORE=$store APP_SNAPSHOT=$shots $app -ApplePersistenceIgnoreState YES -AppleLanguages "(${APP_LANG:-en})" -AppleLocale ${APP_LANG:-en}_CA
