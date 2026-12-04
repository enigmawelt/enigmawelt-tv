#!/bin/zsh
# Baut die App. Alle Caches und Ausgaben liegen unter ~/Library/Caches/, nicht im Sync-Ordner.
# Benutzen: ./build.sh                  -> Debug-APK bauen (App „Enigmawelt Debug“, de.enigmawelt.tv.debug)
#           ./build.sh install          -> Debug bauen und auf die Shield installieren
#           ./build.sh release          -> signierte Release-APK bauen (Schlüssel: schluessel-anlegen.sh)
#           ./build.sh release install  -> Release bauen und auf die Shield installieren
cd "${0:A:h}"
source ../env-mac.sh
CACHE="$HOME/Library/Caches/enigmawelt-tv-build"
mkdir -p "$CACHE"
echo "sdk.dir=$ANDROID_HOME" > local.properties
SHIELD="${SHIELD:-10.3.2.75:5555}"

gradle() {
  ./gradlew --project-cache-dir "$CACHE/gradle-project" \
    -Pkotlin.project.persistent.dir="$CACHE/kotlin" "$@"
}

install_on_shield() {   # $1 = APK, $2 = Paketname
  adb connect "$SHIELD" >/dev/null
  adb -s "$SHIELD" install -r "$1" && \
  adb -s "$SHIELD" shell am start -n "$2/de.enigmawelt.tv.MainActivity"
}

if [[ "$1" == "release" ]]; then
  export ENIGMAWELT_KEYSTORE="$HOME/.config/enigmawelt-tv/release.p12"
  [[ -f "$ENIGMAWELT_KEYSTORE" ]] || { echo "Kein Schlüssel: erst ./schluessel-anlegen.sh"; exit 1; }
  export ENIGMAWELT_KEYSTORE_PASSWORD="$(security find-generic-password -a "$USER" -s enigmawelt-tv-keystore -w)" || exit 1
  gradle assembleRelease || exit 1
  unset ENIGMAWELT_KEYSTORE_PASSWORD
  VERSION=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
  mkdir -p "$CACHE/release"
  APK="$CACHE/release/enigmawelt-tv-$VERSION.apk"
  cp "$CACHE/app/outputs/apk/release/app-release.apk" "$APK"
  "$ANDROID_HOME/build-tools/37.0.0/apksigner" verify --print-certs "$APK" | grep -E "certificate (DN|SHA-256)" || exit 1
  ls -lh "$APK"
  [[ "$2" == "install" ]] && install_on_shield "$APK" de.enigmawelt.tv
  exit 0
fi

gradle assembleDebug || exit 1
APK="$CACHE/app/outputs/apk/debug/app-debug.apk"
ls -lh "$APK"
[[ "$1" == "install" ]] && install_on_shield "$APK" de.enigmawelt.tv.debug
exit 0
