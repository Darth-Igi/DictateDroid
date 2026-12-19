# Tempo der Schreibmodi (0.5.0)

Gemessen mit `.github/workflows/llm-measure.yml` (Lauf 50412870935, Dezember 2026) auf dem
ARM-Runner von GitHub (Neoverse N2, 2 Kerne, 2 Threads). Modell: Gemma 3 4B Q4_K_M, dasselbe wie
in der App empfohlen. Der Host-Test `llm/src/hosttest/llm_host.cpp` (Modus `restore`) nutzt
denselben Code wie die App (`llm_core.cpp`):

1. Er liest eine Anweisung von 576 Tokens, so lang wie die längste Anweisung eines Schreibmodus mit
   Wörterbuch, und speichert sie in eine Datei.
2. Er gibt das Modell frei, lädt es neu und lädt die Datei.
3. Er stellt die Kontrollfrage („Schreibe einen kurzen Satz über Berlin.“).

Jede Variante lief zweimal.

| Bibliothek | Anweisung lesen | Speichern | Laden aus Datei | Rest nach dem Laden | 8 Tokens schreiben | Antwort |
|---|---|---|---|---|---|---|
| ARMv8.2 + dotprod + fp16 (wie bisher) | 21,7 s / 21,5 s | 22–379 ms | 13 / 16 ms | 0,73 s | 1,0 s | „Berlin ist eine pulsierende Metropole.“ |
| dazu i8mm | 20,9 s / 20,4 s | 236–376 ms | 13 ms | 0,74 s | 1,2 s | gleich |

Die Datei ist 78 MB groß (die gelesene Anweisung im Speicher des Modells). Bei Gemma 3 1B mit
45 Tokens Anweisung sind es 1,2 MB.

## Entscheidungen

- **i8mm: nicht eingebaut.** Das Lesen wird nur um etwa 4 % schneller, das Schreiben gar nicht.
  Eine zweite Bibliothek würde die App um mehrere MB vergrößern. Auch bei der Spracherkennung
  war i8mm gegenüber dotprod kaum schneller (`docs/spracherkennung/messung.md`).
- **Gelesene Anweisung als Datei: eingebaut.** Ohne die Datei muss das Modell nach jeder Freigabe
  (60 s nach dem letzten Diktat) die ganze Anweisung neu lesen. Mit der Datei werden aus 21 s
  Lesen etwa 15 ms Laden plus der Rest der Anfrage. Die Antwort bleibt dieselbe.

## Wo die Datei liegt und was sie enthält

- Sie liegt im privaten Cache der App, im Ordner `cache/llm-instructions/`.
- Der Dateiname setzt sich aus der Prüfsumme des Modells und einem Hash der Anweisung zusammen.
- Gespeichert wird nur direkt nach dem Vorlesen ohne Diktat. `save_prefix` prüft das Token für
  Token und lehnt alles andere ab. Die Datei enthält also nie Diktattext, wohl aber die eigenen
  Wörterbuch-Begriffe aus der Anweisung.
- Es bleiben höchstens 4 Dateien (eine je Schreibmodus, zusammen bis etwa 300 MB bei Gemma 3 4B). Dateien eines anderen Modells werden gelöscht, ebenso alle
  Dateien, sobald ein neues Modell gewählt wird.
- Eine beschädigte Datei wird gelöscht. Danach liest das Modell die Anweisung normal; es geht kein
  Diktat verloren.

## Was der Runner nicht zeigt

Die Sekunden auf dem Handy. Dort hat das Lesen der Anweisung in 0.2.3 gut 11 s gedauert
(Pixel 8 Pro). Wie viel davon übrig bleibt, zeigen der Probelauf in den Einstellungen (drittes
Diktat „nach Freigabe des Modells“) und „Letzte Diktate“ (Anweisung: gelesen, fortgesetzt oder
aus Datei).

## Nachtrag 0.5.1: Moduswechsel

Die Alltagszahlen auf dem Pixel 8 Pro zeigten: In 0.5.0 nutzte die App die Datei nur nach dem
Laden des Modells. Wechselte der Modus bei geladenem Modell, las es die neue Anweisung ganz (etwa
10 s), gleichzeitig mit der Spracherkennung. Die Erkennung brauchte deshalb 6,9 statt ~1 s, und das
Umschreiben wartete. Seit 0.5.1 merkt sich `LlmBridge`, welche Anweisung im Modell steht, und lädt
bei jeder anderen deren Datei.
