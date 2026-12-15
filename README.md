# Adrian Licht

Android-App: Handy schütteln → Taschenlampe an/aus.

- Zuverlässige Schüttel-Erkennung (Richtung egal, Alltagsbewegungen lösen nicht aus)
- Vibration (Stärke einstellbar) und Furz-Sound (an/aus, Lautstärke einstellbar)
- Auto-Aus-Timer, Taschen-Schutz (Annäherungssensor), Akku-Schutz (< 15 %)
- Schüttel-Zähler mit Erfolgen, Chill-Ecke mit Video

Der Furz-Sound wird mit `tools/fart_sound.py` per Code erzeugt (`python3 tools/fart_sound.py res/raw`,
danach mit ffmpeg nach OGG umwandeln).

## Updates

Jeder Push auf `main` baut automatisch eine neue APK und veröffentlicht sie unter **Releases**.
Die App sucht beim Öffnen (und im Hintergrund alle 12 Stunden) nach einer neuen Version
und bietet sie mit einem Tipp zur Installation an.

Der Signatur-Schlüssel liegt verschlüsselt als `release.keystore.enc` im Repository.
Benötigtes Repository-Secret (Settings → Secrets and variables → Actions):

- `KEYSTORE_PASSPHRASE` – Passwort zum Entschlüsseln von `release.keystore.enc`

**Wichtig:** Der Schlüssel darf sich nie ändern, sonst lassen sich Updates nicht über die
installierte App installieren.

## Lokal bauen

```bash
ANDROID_HOME=/pfad/zum/sdk ./build.sh
```
