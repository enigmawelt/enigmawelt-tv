#!/bin/zsh
# Veröffentlicht die aktuelle Version als GitHub-Release (enigmawelt/enigmawelt-tv).
# Vorher in app/build.gradle.kts versionCode erhöhen und versionName setzen.
# Benutzen: ./release.sh "Was ist neu (eine oder mehrere Zeilen)"
#
# Lädt zwei Dateien hoch:
#   enigmawelt-tv.apk  – feste Download-Adresse für Downloader:
#                        https://github.com/enigmawelt/enigmawelt-tv/releases/latest/download/enigmawelt-tv.apk
#   version.json       – liest die App beim Start (Update-Hinweis)
set -e
cd "${0:A:h}"
REPO="enigmawelt/enigmawelt-tv"
NOTES="${1:?Bitte Release-Notiz angeben: ./release.sh \"Was ist neu\"}"

./build.sh release
CODE=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
OUT="$HOME/Library/Caches/enigmawelt-tv-build/release/v$VERSION"
mkdir -p "$OUT"
cp "$HOME/Library/Caches/enigmawelt-tv-build/release/enigmawelt-tv-$VERSION.apk" "$OUT/enigmawelt-tv.apk"

python3 - "$CODE" "$VERSION" "$REPO" "$NOTES" > "$OUT/version.json" <<'EOF'
import json, sys
code, version, repo, notes = sys.argv[1:]
print(json.dumps({
    "versionCode": int(code),
    "versionName": version,
    "apk": f"https://github.com/{repo}/releases/download/v{version}/enigmawelt-tv.apk",
    "notes": notes,
}, ensure_ascii=False, indent=2))
EOF
cat "$OUT/version.json"

if gh release view "v$VERSION" --repo "$REPO" >/dev/null 2>&1; then
  echo "Release v$VERSION gibt es schon – versionName erhöhen."; exit 1
fi
gh release create "v$VERSION" "$OUT/enigmawelt-tv.apk" "$OUT/version.json" \
  --repo "$REPO" --title "Enigmawelt TV $VERSION" --notes "$NOTES"
echo "Fertig: https://github.com/$REPO/releases/tag/v$VERSION"
