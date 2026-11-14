# Modellvergleich für die Schreibmodi (Deutsch)

Stand: 14.11.2026 · llama.cpp `b12367` · alle Modelle als `Q4_K_M` · gemessen auf dem
Build-Rechner (4 Kerne, x86, nur CPU), **nicht auf einem Handy**.

## Ergebnis in Kürze

| Modell | Datei | Urteil |
|---|---|---|
| **Gemma 3 4B** | `gemma-3-4b-it-Q4_K_M.gguf`, 2,5 GB | **Empfehlung.** Einziges Modell, bei dem alle drei Modi brauchbar sind. Die ruhige Nachricht erfindet aber gelegentlich Details. |
| Qwen3 4B | `Qwen3-4B-Q4_K_M.gguf`, 2,5 GB | Sehr texttreu, sauberer Schrifttext und Emojis gut. **Die ruhige Nachricht funktioniert nicht:** 6 von 8 Diktaten kamen unverändert zurück. |
| Qwen3 1.7B | `Qwen3-1.7B-Q4_K_M.gguf`, 1,1 GB | Nicht empfohlen. Verdreht die Perspektive („Der Zug hat Verspätung“ → „Du hast Verspätung“), macht aus Fragen Aussagen. |
| Gemma 3 1B | `gemma-3-1b-it-Q4_K_M.gguf`, 0,8 GB | Nicht empfohlen. Übersetzt ungefragt ins Englische, erfindet Fristen, verliert Beträge. |
| Gemma 3n E2B / E4B | `…-Q4_K_M.gguf`, 3,0 / 4,5 GB | **Nicht bewertbar:** liefern mit dieser llama.cpp-Version nur leere Antworten oder `[multimodal]`, auch bei einer einfachen Frage ohne unsere Prompts. |

**Für 12-GB-Geräte:** Gemma 3 4B.
**Für 6-GB-Geräte:** Kein kleines Modell hat überzeugt. Ob Gemma 3 4B dort in den Speicher
passt, zeigt erst der Probelauf auf dem Gerät. Wenn nicht, bleiben die Schreibmodi dort
abgeschaltet – das ist ehrlicher als ein Modell, das Texte verfälscht.

## So wurde getestet

- 24 deutsche Diktate ([diktate.tsv](diktate.tsv)): 10 für sauberen Schrifttext, 8 für die
  ruhige Nachricht, 6 für Emojis. Darunter gezielt Fallen: eine diktierte Frage, eine
  diktierte Anweisung („Übersetz das …“), eine Selbstkorrektur, Sie- und du-Form,
  Eigennamen und Zahlen, ein Zwei-Wort-Diktat, ein Schweizer Fall.
- Jede Anfrage ist genau die, die die App schickt: die Blitztext-Prompts mit Rahmung
  (`Rewrite.request` im Modul `textlogic`). Temperatur 0,2.
- Alle Ausgaben stehen unbearbeitet in [ausgaben.md](ausgaben.md).
- Die Bewertung der Textqualität ist meine Durchsicht dieser 144 Ausgaben, kein
  Messverfahren. Die Zahlen unten sind einfache Zählungen.

## Zahlen

| Modell | Eigennamen/Zahlen erhalten (von 24) | ruhige Nachricht unverändert (von 8) | englische Wörter in der Antwort | Schreiben (Tokens/s) | Speicher belegt |
|---|---|---|---|---|---|
| Gemma 3 1B | 21 | 0 | 2 Diktate | 20,5 | 1,5 GB |
| Qwen3 1.7B | 23 | 2 | 0 | 14,0 | 2,9 GB |
| Gemma 3 4B | 21 | 0 | 0 | 7,6 | 5,6 GB |
| Qwen3 4B | 23 | 6 | 0 | 7,6 | 5,7 GB |

Der Schutz gegen Verweigerungen (`RewriteGuard`) hat bei keinem der vier Modelle
angeschlagen: Keine diktierte Frage wurde beantwortet, keine Bitte abgelehnt.

Zu den Zahlen: „Erhalten“ prüft nur, ob vorgegebene Wörter wörtlich vorkommen; in der
ruhigen Nachricht ist Umformulieren gewollt, deshalb liegt Gemma 3 4B dort nicht bei 24.
Tempo und Speicher gelten für diesen Rechner mit 4096 Tokens Kontext und sind nur zum
Vergleich der Modelle untereinander gedacht. Auf dem Handy nutzt die App 2048 Tokens Kontext.

## Was auffiel

**Gemma 3 4B**
- Sauberer Schrifttext: zurückhaltend und richtig. Setzt Kommas, glättet („stell“ →
  „stelle“), löst die Selbstkorrektur korrekt auf („Mittwoch, nein, Donnerstag“ →
  „Donnerstag“), lässt Schweizer Wörter stehen. Einmal eine Bedeutungsverschiebung:
  „sofern Sie mir … mitteilen“ → „sobald Sie mir … mitteilen“.
- Ruhige Nachricht: als einziges Modell durchgehend brauchbar, z. B.
  „Herr Brandt, ich bin sehr verärgert über die doppelte Abbuchung von 480 Euro und den
  fehlenden Kontakt seit zwei Wochen. Ich bitte Sie, die Rückzahlung des Betrags umgehend zu
  veranlassen.“
  **Aber es erfindet Details:** „in den letzten Wochen“ (gesagt war „das dritte Mal“),
  „bis spätestens morgen Vormittag einen Fortschrittsbericht“ (nie gesagt), „es gefährdet
  meine Sicherheit“ (gesagt war „es nervt“). Wer diesen Modus nutzt, muss das Ergebnis lesen.
- Emojis: passend und sparsam; hängt einmal ein „Bitte!“ an.

**Qwen3 4B**
- Gibt den Text fast wortgleich zurück. Gut für sauberen Schrifttext und Emojis, aber die
  ruhige Nachricht bleibt der Ärger im Original („ich hab echt keinen Bock mehr auf den
  Saftladen“ kommt unverändert zurück). Ein Ausrutscher: „um sieben“ → „um sieb'“.

**Qwen3 1.7B**
- Ruhige Nachricht: spricht plötzlich den Sprecher an („Du hast bereits drei Mal eine
  Lieferung zu spät erhalten“). Emojis: „Der Zug hat … Verspätung“ → „Du hast … Verspätung“,
  aus „Kannst du … mitbringen?“ wird „Du kannst … mitbringen.“

**Gemma 3 1B**
- „Übersetz das bitte ins Englische …“ kam als englischer Satz zurück. Im Emoji-Modus
  wechselte es mitten im Text ins Englische. Ruhige Nachricht: erfindet „innerhalb von
  7 Tagen“, verliert „480 Euro“ und verdreht, wer wem Geld schuldet.

## Grenzen dieses Vergleichs

- Nur 24 Diktate, ein Durchlauf je Modell, eine Quantisierung.
- Gemma 3n ist nicht „schlecht“, sondern lief hier nicht. Ob eine andere GGUF-Datei oder
  llama.cpp-Version hilft, habe ich nicht untersucht.
- Die Diktate sind sauber getippt; echtes Whisper-Diktat enthält Hörfehler.
- Der Rechner hat einen x86-Prozessor mit schnellen Kernen; ein Handy rechnet anders. Die
  echten Werte liefert der Probelauf in den Einstellungen der App.
