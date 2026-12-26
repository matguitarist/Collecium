#!/bin/zsh
# Lists the Mac app's on-screen strings with no French. Exit code 0 when none is missing. Run ./build.sh first.
set -eu
here=${0:A:h:h}
tmp=$(mktemp -d)
data=(~/Library/Developer/Collecium/dd/Build/Intermediates.noindex/Collecium.build/Debug/Collecium.build/Objects-normal/*/*.stringsdata(N))
(( ${#data} )) || { print "L10N FAIL no strings: run ./build.sh"; exit 1; }
print '{"sourceLanguage":"en","strings":{},"version":"1.0"}' > $tmp/Localizable.xcstrings
xcrun xcstringstool sync $tmp/Localizable.xcstrings --stringsdata $data
python3 -I - $tmp/Localizable.xcstrings $here/App/Mac/Localizable.xcstrings <<'PY'
import json, os, sys
found = set(json.load(open(sys.argv[1]))["strings"])
have = json.load(open(sys.argv[2]))["strings"] if os.path.exists(sys.argv[2]) else {}
missing = sorted(k for k in found if "fr" not in have.get(k, {}).get("localizations", {}) and have.get(k, {}).get("shouldTranslate", True))
for key in missing: print("MISSING", repr(key))
for key in sorted(set(have) - found): print("UNUSED", repr(key))
print("L10N PASS" if not missing else f"L10N FAIL {len(missing)} missing")
sys.exit(1 if missing else 0)
PY
