# DictateDroid – Offline-Diktiertastatur für Android

DictateDroid ist eine Sprach-Tastatur (Eingabemethode) für Android: Mikrofonknopf halten,
sprechen, loslassen – der Text erscheint im aktiven Textfeld. Die Spracherkennung läuft
vollständig auf dem Gerät mit [whisper.cpp](https://github.com/ggml-org/whisper.cpp) (Parakeet
oder Whisper) und einer Modelldatei, die du selbst auswählst.

**Stand:** früher Entwurf. Das Diktat funktioniert, einschließlich der Textlogik nach dem
Vorbild von Blitztext. Die vier Schreibmodi sind als Knöpfe in der Tastatur, siehe
[Fahrplan](#fahrplan).

## Die Stimme verlässt nie das Gerät

Das ist die eine Anforderung, der sich alles andere unterordnet:

- Die App hat **keine Netzwerk-Berechtigung** (kein `INTERNET`, kein
  `ACCESS_NETWORK_STATE`). Sie kann technisch keine Verbindung öffnen. Die einzige
  Berechtigung ist `RECORD_AUDIO`.
- Keine Cloud-APIs, keine Telemetrie, keine Google-Dienste, kein Update-Check.
- Modelle kommen ausschließlich per Dateiauswahl in die App.
- Aufnahmen liegen nur im Arbeitsspeicher und werden nie auf die Platte geschrieben.
- Android-Backup und Geräteübertragung sind abgeschaltet (`allowBackup="false"`), damit
  auch darüber nichts in eine Cloud gelangt.
- Diktierter Text wird nicht ins Systemprotokoll (logcat) geschrieben.

**Das wird erzwungen, nicht nur versprochen.** Der Gradle-Task
`verify<Variante>ManifestPolicy` (in `app/build.gradle.kts`) liest das *gemergte* Manifest
jeder Build-Variante – also einschließlich allem, was Abhängigkeiten beisteuern – und bricht
den Build ab, sobald eine Berechtigung auftaucht, die nicht auf der Erlaubnisliste steht, oder
`allowBackup` nicht `false` ist. Er läuft bei `check` und vor jedem `assemble`. Die CI prüft
zusätzlich die fertigen APKs mit `aapt2` (`tools/check-apk-permissions.sh`).

## Einrichtung

1. Ein Spracherkennungsmodell besorgen und aufs Gerät kopieren. Empfohlen ist **Parakeet TDT
   0.6B v3**, Datei `ggml-parakeet-tdt-0.6b-v3-q8_0.bin` (670 MB) aus dem
   Hugging-Face-Repository `ggml-org/parakeet-GGUF`, für Telefone mit 6 GB Arbeitsspeicher
   oder weniger `…-q4_k.bin` (416 MB). Parakeet ist in unserer
   [Messung](docs/spracherkennung/messung.md) auf ARM 8,5-mal schneller als Whisper small, macht
   weniger Fehler und erkennt die Sprache selbst (25 europäische Sprachen). Whisper-Modelle
   (`ggml-small-q5_1.bin` usw. aus `ggerganov/whisper.cpp`, keine `.en`-Variante) gehen weiterhin;
   die App erkennt am Dateikopf, welche Art Modell es ist.
2. DictateDroid öffnen, **Modelldatei** antippen und die Datei auswählen.
3. Unter **Einrichtung** die Tastatur aktivieren und die Mikrofonberechtigung erteilen.
4. In einem Textfeld zu DictateDroid wechseln, Mikrofonknopf halten, sprechen, loslassen.
   Für lange Diktate (bis 5 Minuten) beim Halten nach oben wischen: Die Aufnahme läuft dann
   ohne Finger weiter, ein Tipp auf **Beenden** schließt sie ab.

## Sprachmodell für die Schreibmodi

Die Schreibmodi (sauberer Schrifttext, ruhige Nachricht, Emojis) brauchen ein lokales
Sprachmodell im GGUF-Format. Empfohlen nach unserem
[Vergleich auf Deutsch](docs/modelltest/ergebnis.md): **Gemma 3 4B**, Datei
`gemma-3-4b-it-Q4_K_M.gguf` (2,5 GB, Hugging Face `ggml-org/gemma-3-4b-it-GGUF`). Datei aufs
Gerät laden, unter Einstellungen → Schreibmodi auswählen und den **Probelauf** starten. Die
App prüft die Datei beim Auswählen anhand ihrer Prüfsumme; ein beschädigter Download schreibt
sonst Zeichensalat. Der Probelauf misst, wie lange das Gerät für ein erstes und ein zweites
Diktat braucht.

Ist ein Sprachmodell ausgewählt, zeigt die Tastatur die Modi in zwei Reihen: oben **Wortgenau**,
darunter **Sauber · Ruhig · Emoji**. Der gewählte Modus ist gefüllt, antippbare Modi sind farbig,
während eines Diktats sind alle grau. Der umformulierte Text wird direkt eingefügt; **Wortgenau**
direkt danach angetippt tauscht ihn gegen das Gesagte. Schlägt der Schreibschritt fehl, wird
immer der wortgenaue Text eingefügt. Bei „Ruhig“ bestimmt das Diktat, ob geduzt oder gesiezt wird.

## Aus dem Quelltext bauen

```
git clone --recurse-submodules https://github.com/Darth-Igi/DictateDroid.git
cd DictateDroid
./gradlew check :app:assembleDebug
```

Benötigt JDK 21 sowie Android-SDK (Plattform 37.1), NDK und CMake 3.22.1; Android Studio
bzw. das Android-Gradle-Plugin installieren die fehlenden Teile beim ersten Build. Ohne
Submodul schlägt der native Build mit fehlender `external/whisper.cpp/CMakeLists.txt` fehl
(`git submodule update --init` holt es nach). Es entstehen getrennte APKs für `arm64-v8a`
und `x86_64`.

Alle Builds sind mit einem öffentlichen **Test-Schlüssel** signiert, der im Repository liegt
(`keystore/`). So lassen sich Teststände überspielen; für eine echte Veröffentlichung ist er
nicht gedacht, siehe [`keystore/README.md`](keystore/README.md).

## Fahrplan

1. ✅ Fork aufsetzen, umbenennen, Manifest-Wächter in der CI
2. ✅ Textlogik aus Blitztext nach Kotlin (Modul `textlogic`): Halluzinationsfilter, Uhrzeiten, E-Mail-Adressen,
   Schweizer Schreibweise, Wörterbuch mit festen Ersetzungen, Einpassen am Cursor
3. ✅ Lokales Sprachmodell (llama.cpp, GGUF per Dateiauswahl), Probelauf in den Einstellungen;
   Modellvergleich auf Deutsch: [docs/modelltest/ergebnis.md](docs/modelltest/ergebnis.md)
4. ✅ Vier Modi in der Tastatur: wortgenau · sauberer Schrifttext · ruhige Nachricht · Emojis
5. ✅ Parakeet als zweite Spracherkennung (aus whisper.cpp, sherpa-onnx ist nicht nötig);
   schnelle Rechenbefehle je nach Prozessor: [Messung](docs/spracherkennung/messung.md)
6. ✅ Schreibmodi schneller: die gelesene Anweisung bleibt als Datei im Cache der App:
   [Messung](docs/modelltest/tempo.md)
7. ✅ Modi in zwei Reihen, „Wortgenau“ setzt ein Umschreiben zurück. „Ruhig“ mit wählbarem
   Sie/du wurde geprüft und verworfen: [Messung](docs/modelltest/ergebnis.md)
8. ✅ Diktate bis 5 Minuten: Erkennung in Abschnitten an Sprechpausen, großteils schon während
   der Aufnahme; nach oben wischen stellt die Aufnahme fest:
   [Messung](docs/spracherkennung/abschnitte.md)
9. Später: verschlüsselter Verlauf, eigene Modi, Audiodateien

## Herkunft und Lizenz

MIT-Lizenz, siehe `LICENSE`. DictateDroid ist ein Fork von
[Voxscribe](https://codeberg.org/y20k/voxscribe) (MIT) und übernimmt Textlogik aus
[Blitztext](https://github.com/cmagnussen/blitztext-app) (MIT). Es verwendet weder Namen
noch Logos dieser Projekte und steht in keiner Verbindung zu ihnen. Einzelheiten und
Lizenztexte: [`NOTICE.md`](NOTICE.md) und `licenses/`.
