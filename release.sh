#!/usr/bin/env bash
# Publishes a new version that phones can install from Settings > App updates.
#   ./release.sh 6 "What changed, in a line or two"
# Needs: gh (signed in) and signing/ with the original key.
set -euo pipefail
cd "$(dirname "$0")"
NEW="${1:?Give the new version number, like 6}"; NOTES="${2:?Say what changed}"
[[ "$NEW" =~ ^[0-9]+$ ]] || { echo "The version must be a whole number."; exit 1; }
[ -f signing/key.jks ] || { echo "signing/key.jks is missing. Phones would refuse an update signed with another key."; exit 1; }
git fetch -q --tags
if git rev-parse -q --verify "refs/tags/v$NEW" >/dev/null; then echo "Version $NEW is already published."; exit 1; fi
echo "$NEW" > VERSION
./build.sh
NEW="$NEW" NOTES="$NOTES" python3 -c 'import json,os; json.dump({"version": int(os.environ["NEW"]), "notes": os.environ["NOTES"]}, open("latest.json", "w"))'
git add -A; git diff --cached --quiet || git commit -qm "Version 1.$NEW: $NOTES"
git push -q origin HEAD
gh release create "v$NEW" vision-board.apk latest.json --target "$(git rev-parse HEAD)" --title "Version 1.$NEW" --notes "$NOTES"
rm -f latest.json
