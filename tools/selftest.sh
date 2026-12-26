#!/bin/zsh
# The Mac app's own checks, on made-up data. Exit code 0 when all of them pass. Run ./build.sh first.
# --selftest stays last: what follows it would be taken for a file to open, and no window would show.
set -u
store=/tmp/Collecium-self.db
rm -rf ~/Library/Saved\ Application\ State/io.github.matguitarist.collecium.debug.savedState $store ${store:r} /tmp/Collecium-sync
APP_SEED=1 APP_STORE=$store APP_BACKUP=${0:A:h:h}/shared/library/backup.json \
  ~/Library/Developer/Collecium/dd/Build/Products/Debug/Collecium.app/Contents/MacOS/Collecium -ApplePersistenceIgnoreState YES --selftest
