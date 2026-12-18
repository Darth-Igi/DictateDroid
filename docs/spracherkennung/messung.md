# Spracherkennung: Messung vor Version 0.4.0

Anlass: Mit 0.3.0 dauerte schon das Transkribieren mit Whisper small auf dem Pixel 8 Pro so
lange, dass die Tastatur nicht sinnvoll nutzbar war. Gemessen wurde, bevor etwas umgebaut
wurde.

## Aufbau

- **Programme:** `whisper-cli` und `parakeet-cli` aus dem Submodul `external/whisper.cpp`
  (1.9.3), aufgerufen von [`tools/asr-measure.py`](../../tools/asr-measure.py). Whisper läuft wie
  in der App mit gierigem Decoding (`-bs 1 -bo 1`), Sprache Deutsch.
- **ARM-Messung:** Workflow [`asr-measure.yml`](../../.github/workflows/asr-measure.yml) auf dem
  GitHub-Runner `ubuntu-24.04-arm`. Der Prozessor ist ein Neoverse N2 (ARMv9 mit SVE2, i8mm,
  dotprod, fp16), 2 Kerne, 2 Threads, gebaut mit clang wie die App.
- **Testaudio:** 8 Sätze von 10 bis 18 Sekunden (109 s insgesamt) aus dem deutschen Testteil
  von Multilingual LibriSpeech (`facebook/multilingual_librispeech`, Pratap et al. 2020,
  Lizenz CC BY 4.0). Es sind je zwei Sätze von vier Sprecherinnen und Sprechern, die Dateien
  `144_698_000`, `6067_5154_000`, `1844_1599_000` und `4739_2620_000`, jeweils die ersten
  zwei. Der Runner lädt die Sätze herunter, sie liegen nicht im Repository.
- **Wortfehler:** Wortfehlerrate gegen die Referenztexte, nach Kleinschreibung und ohne
  Satzzeichen; „ß“ zählt wie „ss“. Zahlen in Ziffern („800“ statt „achthundert“) zählen als
  Fehler, bei allen Varianten gleich.
- **Varianten der Rechenbefehle:**

  | Kürzel | Bedeutung |
  |---|---|
  | v80 | ARMv8.0-Grundbefehlssatz, wie die App bis 0.3.0 |
  | v82 | ARMv8.2 mit Skalarprodukt (dotprod) und fp16 |
  | i8mm | wie v82, dazu Int8-Matrixbefehle; entspricht der Android-Variante `android_armv8.6_1` |
  | dl | alle Varianten, ggml wählt zur Laufzeit; hier wählt es `armv8.6_2` mit SVE und SVE2 |
  | dlnosve | wie dl, aber ohne die SVE-Varianten; ggml nimmt `armv8.2_2` |

## Ergebnis auf ARM

„Erkennung“ ist die Zeit pro Satz ohne Laden des Modells, gemittelt über die 8 Sätze.

| Variante | Laden | Erkennung pro Satz | Echtzeitfaktor | Wortfehler |
|---|---|---|---|---|
| Whisper small q5_1, v80 (bis 0.3.0) | 0,11 s | 13,05 s | 0,96 | 11,6 % |
| Whisper small q5_1, v82 | 0,11 s | 9,81 s | 0,72 | 12,0 % |
| Whisper small q5_1, i8mm | 0,11 s | 9,83 s | 0,72 | 12,0 % |
| Whisper small q5_1, dl (SVE2) | 0,11 s | 19,44 s | 1,42 | 12,0 % |
| Whisper small q5_1, dlnosve | 0,11 s | 9,78 s | 0,72 | 12,0 % |
| Parakeet q8_0, v80 | 0,23 s | 4,77 s | 0,35 | 9,2 % |
| Parakeet q4_k, v80 | 0,15 s | 5,26 s | 0,39 | 10,4 % |
| **Parakeet q8_0, i8mm** | 0,41 s | **1,53 s** | **0,11** | **9,2 %** |
| Parakeet q4_k, i8mm | 0,25 s | 1,93 s | 0,14 | 10,0 % |
| Parakeet q8_0, dl (SVE2) | 0,40 s | 1,66 s | 0,12 | 9,2 % |
| Parakeet q4_k, dl (SVE2) | 0,25 s | 2,11 s | 0,15 | 10,8 % |
| Parakeet q8_0, dlnosve | 0,55 s | 1,73 s | 0,13 | 9,2 % |
| Parakeet q4_k, dlnosve | 0,31 s | 2,02 s | 0,15 | 10,0 % |

Ein erster Lauf mit 4 Threads auf den 2 Kernen ergab dieselben Verhältnisse.

## Ergebnis auf dem Build-Rechner (x86, 4 Kerne)

Hier wurde zusätzlich das verkürzte Audiofenster von Whisper geprüft (`audio_ctx`: Länge des
Satzes plus 1,3 Sekunden statt immer 30 Sekunden).

| Variante | Erkennung pro Satz | Wortfehler |
|---|---|---|
| Whisper small q5_1, volles Fenster | 4,37 s | 11,6 % |
| Whisper small q5_1, verkürztes Fenster | 2,61 s | 13,7 % |
| Parakeet q8_0 | 0,95 s | 9,2 % |
| Parakeet q4_k | 0,85 s | 9,6 % |

Mit verkürztem Fenster erfand Whisper am Anfang und am Ende des ersten Satzes je ein
„Wollte ich?“.

## Entscheidungen

1. **Parakeet wird zweite Spracherkennung und Empfehlung:** auf ARM 8,5-mal schneller als
   Whisper small bis 0.3.0, bei weniger Wortfehlern. Den Ausschlag gibt die Architektur:
   Parakeet rechnet das Audio in einem Durchgang und schreibt nicht Wort für Wort wie
   Whisper. Empfohlen ist q8_0; q4_k ist hier nicht schneller, nur kleiner (416 statt 670 MB),
   und damit die Wahl für Telefone mit wenig Speicher.
2. **Varianten zur Laufzeit, aber ohne SVE:** Die Variante mit SVE2, die ggml selbst wählen
   würde, machte Whisper doppelt so langsam wie die NEON-Varianten. Die App lädt deshalb die
   beste Variante ohne SVE, die der Prozessor kann: ARMv8.6 mit i8mm, sonst ARMv8.2 mit
   dotprod und fp16, sonst ARMv8.2 mit dotprod, sonst ARMv8.0. Die ARMv9-Varianten liegen
   nicht im APK. Ältere Telefone bleiben unterstützt. Whisper wird dadurch etwa 25 % schneller,
   Parakeet dreimal.
3. **Das 30-Sekunden-Fenster von Whisper bleibt:** Das verkürzte Fenster sparte 40 %, erfand
   aber Text.

## Grenzen

- Der Runner ist kein Telefon. Die Messung zeigt die Verhältnisse, nicht die Sekunden auf dem
  Pixel 8 Pro. Die App zeigt deshalb unter Einstellungen → Über die Zahlen der letzten fünf
  Diktate.
- Die Sätze sind vorgelesene Literatur, nicht frei gesprochene Alltagssprache. Der erste Satz
  (Büchner, „Woyzeck“, mit alten Wortformen) war für beide Verfahren schwer; Parakeet wechselte
  darin stellenweise ins Englische.
