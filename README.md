# Fotorahmen

Schlanke Diashow-App für alte Android-Tablets (minSdk 23, keine Google-Dienste, keine Bibliotheken, ~40 KB).

- Gleicht alle `syncMinutes` (Standard 10) einen WebDAV-Ordner ab, Fotos in Originalgröße
- Überblendung, Pinch-/Doppeltipp-Zoom, Wischen, Uhr, Nachtruhe
- Startet beim Booten, aktualisiert sich selbst über GitHub Pages (`docs/version.json`, mit Root still)

## Fernsteuerung über den WebDAV-Ordner

- `settings.json` im Fotoordner überschreibt die Anzeige-Einstellungen am Gerät (siehe `settings.example.json`). Wird beim nächsten Abgleich übernommen.
- `status.json` schreibt der Rahmen nach jedem Abgleich zurück (Version, Fotoanzahl, Akku, freier Speicher, Fehler).

## Bauen

Android SDK (`platforms;android-23`, `build-tools;35.0.0`) und JDK, kein Gradle:

```sh
./build.sh      # build/fotorahmen.apk
./release.sh    # nach versionCode-Erhöhung: APK + version.json nach docs/
```

Signaturschlüssel: `~/.android/fotorahmen.jks` (Passwort in `~/.android/fotorahmen.pass`), nicht im Repo.
