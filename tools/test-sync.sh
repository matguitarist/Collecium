#!/bin/zsh
# The Mac's sync and Android's through a real bucket: MinIO on this Mac, on a port only it can reach, with a throwaway
# folder. Made-up collections. No phone, no account. Needs `brew install minio`.
set -euo pipefail
cd ${0:A:h}/..
data=$(mktemp -d /tmp/collecium-minio.XXXXXX)
port=9127
export MINIO_ROOT_USER=colleciumtest MINIO_ROOT_PASSWORD=colleciumtest-secret
minio server $data/files --address 127.0.0.1:$port --console-address 127.0.0.1:$((port + 1)) >$data/minio.log 2>&1 &
pid=$!
trap 'kill $pid 2>/dev/null; rm -rf $data' EXIT
for _ in {1..50}; do curl -sf http://127.0.0.1:$port/minio/health/live >/dev/null && break; sleep 0.2; done
curl -sf -X PUT --aws-sigv4 aws:amz:us-east-1:s3 --user $MINIO_ROOT_USER:$MINIO_ROOT_PASSWORD http://127.0.0.1:$port/collecium
json='{"accessKey":"'$MINIO_ROOT_USER'","bucket":"collecium","endpoint":"http://127.0.0.1:'$port'","prefix":"shelf","region":"us-east-1","secret":"'$MINIO_ROOT_PASSWORD'"}'
export SYNC_BUCKET="sync-bucket:1:$(print -rn -- $json | base64 | tr '+/' '-_' | tr -d '=\n')" SYNC_PHONE=$data/phone
export JAVA_HOME=/opt/homebrew/opt/openjdk@21

mac() {
  print "Mac: $1"
  SYNC_STEP=$1 swift test --package-path Packages/ColleciumKit --scratch-path ~/Library/Developer/Collecium/kit --filter LiveSyncTests > $data/mac.log 2>&1 \
    || { grep -E "error:|✘" $data/mac.log; print "FAIL Mac $1"; exit 1; }
  grep -E "^(SYNCED|DELETED)" $data/mac.log || true
}
phone() {
  print "Android"
  (cd android && ./gradlew -q :app:testDebugUnitTest --tests '*LibrarySyncTest.meetsTheMac' --rerun) > $data/phone.log 2>&1 || { head -40 $data/phone.log; print "FAIL Android"; exit 1; }
  [[ -f $SYNC_PHONE/phone.json ]] || { print "FAIL Android wrote nothing"; exit 1; }
}
mac start; phone; mac check; phone; mac end
print "PASS sync between the Mac and Android"
