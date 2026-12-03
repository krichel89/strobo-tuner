# StroboTuner 0.1.1

Chromatischer Stroboskop-Tuner für Android (ab 8.0), Kotlin ohne Zusatzbibliotheken.

## APK bauen

- GitHub: Ordnerinhalt in ein Repository pushen, unter *Actions* das Artefakt
  `StroboTuner-debug` laden.
- Lokal: Ordner in Android Studio öffnen, oder `./gradlew assembleDebug`.

## Bedienung

- Innerer Ring = Grundton, nach außen 2., 4. und 8. Teilton.
- Ein Ring leuchtet nur, wenn sein Teilton vorhanden ist (reiner Sinus: nur innen).
- Dreht im Uhrzeigersinn = zu hoch, gegen den Uhrzeigersinn = zu tief.
- ◀ ▶ legt die Note fest, *Fest* tippen schaltet zurück auf *Auto*.
- A −/+ : tippen 1 Hz, lang drücken 0,1 Hz.
- Historische Stimmungen: Grundlage C, der Kammerton A bleibt exakt.
- Während des Referenztons ist das Mikrofon aus.

## Grenzen

Die absolute Genauigkeit hängt vom Abtasttakt des Geräts ab und ist nicht gegen
eine Referenz gemessen.
