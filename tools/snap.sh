#!/bin/zsh
# Snapshots of the Mac app in light and dark, on made-up data. Debug builds only: run ./build.sh first.
# Usage: tools/snap.sh
#        APP_LANG=fr APP_SNAPSHOT_PAGES=games,settings tools/snap.sh
#        APP_SYNC=on APP_SNAPSHOT_PAGES=settings-sync tools/snap.sh    with sync on, in a folder of /tmp
#        APP_SEED=0 SHOTS=/tmp/Collecium-empty tools/snap.sh    with nothing in it
set -u
app=~/Library/Developer/Collecium/dd/Build/Products/Debug/Collecium.app/Contents/MacOS/Collecium
shots=${SHOTS:-/tmp/Collecium-shots}
store=/tmp/Collecium-test.db
rm -rf ~/Library/Saved\ Application\ State/io.github.matguitarist.collecium.debug.savedState $shots
rm -rf $store ${store:r} /tmp/Collecium-sync
APP_SEED=${APP_SEED:-1} APP_STORE=$store APP_SNAPSHOT=$shots $app -ApplePersistenceIgnoreState YES -AppleLanguages "(${APP_LANG:-en})" -AppleLocale ${APP_LANG:-en}_CA
