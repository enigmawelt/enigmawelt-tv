# Enigmawelt TV

Android-TV-App für [enigmawelt.de](https://enigmawelt.de) – alle Videos von Enigmawelt (Enigma2, OpenATV, Plugins, Workshops) auf dem Fernseher, auch die vielen, die es nicht auf YouTube gibt.

*Android TV app for enigmawelt.de – all Enigmawelt videos on your TV (German content).*

## Funktionen

- Startseite mit „Weiterschauen“, „Neue Folgen“, Reihen je Kategorie und „Alle Folgen“
- Suche über Titel, Stichwörter, Kategorien und Beschreibung
- Weiterschauen an der letzten Stelle, Markierung „Gesehen“
- Kapitel (Detailseite und Player), sofern der Beitrag welche hat
- Android-TV-Startbildschirm: Reihe „Enigmawelt: Neue Folgen“ und Einträge in „Als Nächstes“
- Offline: zuletzt geladene Liste bleibt verfügbar
- Update-Hinweis, wenn eine neue Version erschienen ist
- Deutsch und Englisch

Getestet auf NVIDIA Shield TV Pro (2019, Android 11). Läuft ab Android 8 (Android TV / Google TV).

## Installieren (Shield, Google TV, Fire TV …)

1. Im Play Store die App **Downloader** (AFTVnews) installieren.
2. Einstellungen → Apps → Sicherheit → **Unbekannte Apps installieren** → Downloader erlauben.
3. In Downloader diese Adresse eingeben:
   `https://github.com/enigmawelt/enigmawelt-tv/releases/latest/download/enigmawelt-tv.apk`
4. Installieren, danach die heruntergeladene APK in Downloader löschen.

Updates meldet die App selbst (Knopf „Update“ oben rechts). Beim ersten Update fragt Android einmal nach der Erlaubnis „Unbekannte Apps installieren“ für Enigmawelt.

Alternativ per ADB: `adb install enigmawelt-tv.apk`

## Bauen

Nur Kommandozeile (JDK 21, Android SDK mit `platforms;android-37.2` und `build-tools;37.0.0`):

```
./build.sh                  # Debug-APK („Enigmawelt Debug“, de.enigmawelt.tv.debug)
./build.sh install          # … und per ADB auf das Gerät (SHIELD=ip:5555)
./build.sh release          # signierte Release-APK
./release.sh "Was ist neu"  # GitHub-Release mit APK und version.json
```

`build.sh` erwartet die Umgebung aus `../env-mac.sh` (Pfade zu JDK und SDK). Der Release-Signierschlüssel liegt nicht im Repository (`schluessel-anlegen.sh` legt ihn unter `~/.config/enigmawelt-tv/` an).

Technik: Kotlin, Jetpack Compose for TV, Media3/ExoPlayer (HLS von Bunny Stream), OkHttp, kotlinx.serialization, Coil, androidx.tvprovider. Datenquelle ist der JSON-Feed `https://enigmawelt.de/feed/json`.
