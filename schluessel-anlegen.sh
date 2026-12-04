#!/bin/bash
# Legt den Signierschlüssel für Release-Builds an (einmalig, nur auf dem Rechner, der Releases baut).
#   Schlüssel:  ~/.config/enigmawelt-tv/release.p12   (NIE in den OpenCloud-Ordner!)
#   Passwort:   macOS-Schlüsselbund, Eintrag „enigmawelt-tv-keystore“ (build.sh release liest es dort)
# Schlüsseldatei und Passwort zusätzlich sichern (z. B. Passwortmanager) – ohne sie keine Updates mehr.
set -euo pipefail
cd "$(dirname "$0")"
source ../env-mac.sh

DIR="$HOME/.config/enigmawelt-tv"
KS="$DIR/release.p12"
SERVICE="enigmawelt-tv-keystore"

if [ -e "$KS" ]; then
    echo "Schlüssel gibt es schon: $KS – nichts geändert."
    exit 1
fi

read -r -s -p "Neues Passwort für den Schlüssel (mind. 6 Zeichen): " PW1; echo
read -r -s -p "Passwort wiederholen: " PW2; echo
[ "$PW1" = "$PW2" ] || { echo "Passwörter verschieden – abgebrochen."; exit 1; }
[ ${#PW1} -ge 6 ] || { echo "Zu kurz – abgebrochen."; exit 1; }

mkdir -p "$DIR"
chmod 700 "$DIR"
export KS_PW="$PW1"
keytool -genkeypair -v \
    -storetype PKCS12 -keystore "$KS" -storepass:env KS_PW -keypass:env KS_PW \
    -alias enigmawelt-tv -keyalg RSA -keysize 4096 -validity 36500 \
    -dname "CN=Enigmawelt, O=enigmawelt.de, C=DE"
chmod 600 "$KS"

# Passwort in den Schlüsselbund (ersetzt einen alten Eintrag)
security add-generic-password -U -a "$USER" -s "$SERVICE" -w "$PW1"
unset PW1 PW2 KS_PW

echo
echo "Fertig: $KS"
echo "Passwort liegt im Schlüsselbund unter „${SERVICE}“."
echo "Bitte Schlüsseldatei und Passwort sichern (z. B. Passwortmanager)."
keytool -list -v -keystore "$KS" -storepass "$(security find-generic-password -a "$USER" -s "$SERVICE" -w)" | grep -E "SHA256:|Gültig|Valid" | head -3
