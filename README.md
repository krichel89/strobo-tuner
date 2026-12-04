# Tunika

Chromatisches Stimmgerät mit Retro-Zeiger für Android (ab 8.0), Kotlin ohne Zusatzbibliotheken.

## APK bauen

- GitHub: Ordnerinhalt in ein Repository pushen, unter *Actions* das Artefakt
  `Tunika-debug` laden.
- Lokal: Ordner in Android Studio öffnen, oder `./gradlew assembleDebug`.

## Schrift

C059 Bold von (URW)++, Lizenz siehe `app/src/main/assets/fonts/LICENSE.txt`.

## Versionen und Signatur

Die Version (`1.0.<Build-Nummer>`) zählt in GitHub Actions automatisch hoch und
steht unten in der App. Alle Builds sind mit `app/debug.keystore` signiert und
lassen sich übereinander installieren. Der Schlüssel ist öffentlich: nur für
private Testversionen, nicht zur Verteilung.

## Bedienung

- Zeiger auf 170°-Skala, -50 bis +50 Cent; grüne Zone = ±1 Cent.
- Ohne Signal liegt der Zeiger blass am linken Anschlag.
- ◀ ▶ legt die Note fest, *Fest* tippen schaltet zurück auf *Auto*.
- A −/+ : tippen 1 Hz, lang drücken 0,1 Hz.
- Historische Stimmungen: Grundlage C, der Kammerton A bleibt exakt.
- Instrumente: Chromatisch, Gitarre, Bass, Violine, Viola, Cello, Ukulele. Bei Instrumenten zielt die Automatik auf die nächste Leersaite, ◀ ▶ wechseln die Saite.
- Sprunghafte Fehlmessungen werden erst angezeigt, wenn sie sich bestätigen (Obertonsprünge nach 0,4 s, sonst nach 0,2 s).
- Anzeige wahlweise als Zeiger oder als Stroboskop aus gestreiften Scheiben (Taste „Stroboskop“ bzw. „Zeiger“).
- Während des Referenztons ist das Mikrofon aus.

## Grenzen

Die absolute Genauigkeit hängt vom Abtasttakt des Geräts ab und ist nicht gegen
eine Referenz gemessen.
