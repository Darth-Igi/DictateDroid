# Lange Diktate in Abschnitten

Stand: 20.12.2026 · Build-Rechner (x86) · Prüfprogramm `asr_host` aus `app/src/hosttest`

Seit 0.7.0 darf ein Diktat bis zu 5 Minuten lang sein. Länger als 28 Sekunden wird es in Abschnitte
geteilt (`SpeechSections` in der Textlogik):
- Jeder Abschnitt dauert 20–28 Sekunden.
- Geschnitten wird in der Mitte der leisesten 300 ms, also in einer Sprechpause.
- Die meisten Abschnitte werden schon erkannt, während noch gesprochen wird. Nach dem Loslassen
  bleibt nur der Rest.

## Warum nicht alles auf einmal?

Parakeet rechnet über die ganze Aufnahme. Sein Speicherbedarf wächst mit der Länge:

| Aufnahme | Speicher (höchster Stand) | Erkennung |
|---|---|---|
| 28 s am Stück | 0,9 GB | 2,3 s |
| 60 s am Stück | 1,1 GB | 5,4 s |
| 151 s am Stück | 1,7 GB | 19,3 s |
| 151 s in 7 Abschnitten | 0,9 GB | 10,2 s (zusammen) |

Fünf Minuten am Stück würden auf dem Handy weit über 2 GB brauchen. In Abschnitten bleibt der
Bedarf so hoch wie bei einem 30-Sekunden-Diktat bisher, und die Erkennung ist sogar schneller.
Whisper liest ohnehin nur Fenster von 30 Sekunden.

## Schneidet das Wörter durch?

Testaufnahme: die JFK-Aufnahme aus whisper.cpp, 13-mal hintereinander mit Pausen von 0,3–1,0 s,
zusammen 151 s.
- Die Schnitte liegen bei 22,9 · 46,1 · 69,5 · 92,8 · 116,3 · 139,3 s, alle in einer Pause.
- Parakeet (q8_0) erkennt alle 13 Wiederholungen vollständig, Whisper small (q5_1) ebenso.
  Whisper braucht dafür 32 s Rechenzeit, Parakeet 10 s.

Spricht jemand 28 Sekunden ohne jede Pause, wird an der leisesten Stelle geschnitten. Ein Wort
kann dann geteilt werden; das ist bei normalem Sprechen sehr selten.

## Schreibmodi

Schreibmodi laufen bis 2 Minuten Diktat. Gemessen mit Gemma 3 4B an 324 gesprochenen Wörtern
(etwa 2 Minuten, „Sauber“):
- Die Anfrage hat 945 Tokens, die Antwort 458 Tokens. Das passt in den Kontext von 2048 Tokens.
- Auf dem Build-Rechner dauerte das 66 s. Auf einem Handy mit etwa 8 Tokens pro Sekunde rechnet
  man mit gut einer Minute.

Längere Diktate werden wortgenau eingefügt, mit einem Hinweis.
