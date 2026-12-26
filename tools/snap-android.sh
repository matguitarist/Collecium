#!/bin/zsh
# Screens of Collecium's test copy on a connected phone, with the status bar cut off. The phone must be unlocked.
# The release and debug copies aren't touched.
# Usage: tools/snap-android.sh [pages]   setup, setup1, setup2, home, building, catalog, import, preview, item, scan, add, wishlist, review, settings, new, sync, backup
# SYNC=on, stopped or off shows the sync page as it would be, with Google Drive offered. Nothing is signed in to.
# scan never opens the camera. CODES=<barcodes, comma separated> looks real ones up (100 a day for the whole network).
# Shows only made-up copies from shared/import/, in a store of its own. Never starts a download of the catalog.
# INSTALL=yes puts the last build on the phone first. Ask its owner before: installs over the app while it was on
# screen have left the phone on a black screen until a restart. It is closed first, and the phone's log is kept.
# LANG_TAG=fr or en, NIGHT=yes or no: for the test copy alone, whatever the phone is set to.
set -u
export ANDROID_SERIAL=${ANDROID_SERIAL:-$(adb devices -l | awk '/model:Pixel_7/ {s=$1} /model:Pixel/ && !p {p=$1} END {print s ? s : p}')}
[[ -n $ANDROID_SERIAL ]] || { print "FAIL connect a Pixel, or set ANDROID_SERIAL"; exit 1; }
shots=${SHOTS:-/tmp/Collecium-android}
pkg=io.github.matguitarist.collecium.test
main=$pkg/io.github.matguitarist.collecium.MainActivity
pages=(${(s:,:)${1:-setup,setup1,setup2,home,building,preview}})
adb shell dumpsys window | grep -q 'mDreamingLockscreen=true' && { print "FAIL unlock the phone"; exit 1; }
# Someone may be using it: only the home screen, the ambient display or Collecium itself may be in front.
front=$(adb shell dumpsys window | grep -m1 mCurrentFocus)
home=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1 | cut -d/ -f1)
[[ $front == *($home|dreams|$pkg)* ]] || { print "FAIL the phone is in use: $front"; exit 1; }
mkdir -p $shots
if [[ ${INSTALL:-} == yes ]]; then
  adb shell am force-stop $pkg
  sleep 2
  since=$(adb shell "date +'%m-%d %H:%M:%S.000'")
  adb install --user 0 -r ${0:A:h}/../android/app/build/outputs/apk/debug/app-debug.apk >/dev/null || exit 1
  sleep 3
  adb logcat -d -T "$since" > $shots/install.log
  adb shell dumpsys window | grep -m1 mCurrentFocus | grep -q '=null' && { print "FAIL the phone shows nothing after the install: see $shots/install.log"; exit 1; }
fi
[[ -n ${LANG_TAG:-} ]] && adb shell cmd locale set-app-locales $pkg --locales $LANG_TAG >/dev/null
adb push -q ${0:A:h}/../shared/import/gameye.csv /data/local/tmp/collecium.csv && adb shell "chmod 644 /data/local/tmp/collecium.csv; run-as $pkg mkdir -p files; run-as $pkg cp /data/local/tmp/collecium.csv files/snap.csv; rm /data/local/tmp/collecium.csv"
for page in $pages; do
  extras=(--es store ${STORE:-snap.db} --es page $page)
  [[ $page == home || $page == building || $page == wishlist || $page == review ]] && [[ -z ${STORE:-} ]] && extras+=(--es open snap.csv --es import yes)
  [[ $page == preview ]] && extras=(--es store ${STORE:-snap.db} --es page import --es open snap.csv)
  [[ $page == item ]] && extras+=(--es title "'${TITLE:-The Lantern Keeper: Gold Edition}'")
  [[ $page == scan && -n ${CODES:-} ]] && extras+=(--es codes $CODES)
  [[ $page == sync && -n ${SYNC:-} ]] && extras+=(--es sync $SYNC)
  [[ -n ${NIGHT:-} ]] && extras+=(--es night $NIGHT)
  adb shell am force-stop $pkg
  adb shell am start -W -n $main $extras >/dev/null
  sleep ${WAIT:-3}
  adb exec-out screencap -p > $shots/raw.png
  # Checked after the shot: if anything else was in front, it's thrown away unseen.
  if ! adb shell dumpsys window | grep -m1 mCurrentFocus | grep -q $pkg; then
    rm -f $shots/raw.png
    print "SKIP $page: Collecium wasn't in front"
    continue
  fi
  swift ${0:A:h}/crop-top.swift $shots/raw.png $shots/$page.png 140
  print "SHOT $shots/$page.png"
done
rm -f $shots/raw.png
adb shell am force-stop $pkg
