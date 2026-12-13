#!/usr/bin/env sh
# Copies the fixture library to the phone and asks the media scanner to index each file
# (files pushed over adb otherwise stay "pending" and invisible to apps).
# Usage: tools/push_fixtures.sh "<dir containing Refrain Test Files>"
set -e
# Git Bash on Windows would otherwise rewrite /sdcard paths into Windows paths.
export MSYS_NO_PATHCONV=1
ADB="${ADB:-adb}"
cd "$1/Refrain Test Files"
find . -type f > /tmp/refrain_fixtures.txt 2>/dev/null || find . -type f > ./.list
LIST=$( [ -f ./.list ] && echo ./.list || echo /tmp/refrain_fixtures.txt )
count=0
while IFS= read -r f; do
  [ "$f" = "./.list" ] && continue
  rel="${f#./}"
  dest="/sdcard/Refrain Test Files/$rel"
  "$ADB" shell mkdir -p "'$(dirname "$dest")'" < /dev/null
  "$ADB" push "$f" "$dest" < /dev/null > /dev/null
  "$ADB" shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "'file://$dest'" < /dev/null > /dev/null
  count=$((count + 1))
done < "$LIST"
rm -f ./.list
echo "Pushed and indexed $count files. Turn on 'Refrain Test Files' in Settings > Music folders."
