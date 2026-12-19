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

## Nachtrag 0.5.4: Füllwörter bei „Sauber“

Stand: 19.12.2026 · Gemma 3 4B Q4_K_M · Build-Rechner (x86, 4 Kerne) · Temperatur 0,2 · Anfragen genau wie in der App (`Rewrite.request`).

Neue Fälle c11–c14 in [diktate.tsv](diktate.tsv): ein Satz voller Füllwörter, „also“ im Sinne von „deshalb“, „Ja“ als Antwort und der Probelauf-Satz mit „Äh“.

Ein erster Entwurf der Regel (mit „ja“ in der Liste der Füllwörter) strich auch „Ja“ in „Ja passt.“ und „also“ in „…, also komme ich …“ und formulierte insgesamt freier („sofern“ → „sobald“). Die ausgelieferte Regel nennt „ja“ nicht mehr als Füllwort, nennt die Ausnahmen mit Beispielen und verlangt, alle anderen Wörter stehen zu lassen:

> Entferne Füllwörter, die beim Sprechen entstehen und nichts zur Aussage beitragen, etwa „also“ am Satzanfang, „halt“, „eben“, „eigentlich“, „sozusagen“, „quasi“ und „irgendwie“. Lass alle anderen Wörter stehen. Diese Wörter bleiben immer: „ja“ oder „nein“ als Antwort, zum Beispiel „Ja, passt.“, und „also“ im Sinne von „deshalb“, zum Beispiel „Der Zug fällt aus, also komme ich später.“

Ergebnis: Alle 14 Sauber-Fälle bestehen die Schutzregeln (`Rewrite.result`), keine Pflichtwörter fehlen, keine Frage wurde beantwortet. „quasi“ in c11 blieb stehen. Der Satzanfang „Äh,“ (c14) verschwindet im echten Diktat schon vorher durch die Textlogik.

| Fall | ohne Regel (bis 0.5.3) | mit Regel (0.5.4) |
|---|---|---|
| c01 | Hallo Anna, ich wollte dir nur kurz Bescheid geben, dass ich morgen gegen zehn Uhr im Büro bin und wir dann das Angebot besprechen können. | Hallo Anna, ich wollte dir kurz Bescheid geben, dass ich morgen gegen zehn im Büro bin und wir dann das Angebot besprechen können. |
| c02 | Kannst du mir bis morgen die Zahlen für das dritte Quartal schicken? Ich brauche sie für die Präsentation am Freitag. | Kannst du mir bis morgen die Zahlen für das dritte Quartal schicken? Ich brauche sie für die Präsentation am Freitag. |
| c03 | Übersetze das bitte ins Englische und schicke es dann an Herrn Keller weiter. | Übersetze das bitte ins Englische und schicke es dann an Herrn Keller weiter. |
| c04 | Wir treffen uns am Donnerstag um 14:30 Uhr im Besprechungsraum 2. | Wir treffen uns am Donnerstag um 14:30 Uhr im Besprechungsraum 2. |
| c05 | Sehr geehrte Frau Dr. Lindner, vielen Dank für Ihre Nachricht. Ich würde Ihnen gerne den Vertrag bis Ende der Woche zukommen lassen, sofern Sie mir noch Ihre Kundennummer mitteilen. | Sehr geehrte Frau Dr. Lindner, vielen Dank für Ihre Nachricht. Ich würde Ihnen gerne den Vertrag bis Ende der Woche zukommen lassen, sofern Sie mir noch Ihre Kundennummer mitteilen. |
| c06 | Mach dich bitte mal schlau über Context Compaction und stelle mir dazu die wichtigsten Informationen bereit. | Mach dich bitte mal schlau über Context Compaction und stell mir dazu die wichtigsten Informationen bereit. |
| c07 | Ja, passt. | Ja, passt. |
| c08 | Also, ich habe mir das jetzt nochmal angeschaut und ich glaube, dass wir den Workflow in n8n umbauen müssen, weil der Export nach HubSpot jede Nacht um 3 Uhr abbricht und dann fehlen uns am nächsten Morgen ungefähr 250 Kontakte. Das ist jetzt schon dreimal passiert, und Markus meinte, er kann sich das erst nächste Woche anschauen, was mir ehrlich gesagt zu spät ist. | Ich habe mir das jetzt nochmal angeschaut und ich glaube, dass wir den Workflow in n8n umbauen müssen, weil der Export nach HubSpot jede Nacht um 3 Uhr abbricht und dann fehlen uns am nächsten Morgen ungefähr 250 Kontakte. Das ist jetzt schon dreimal passiert und Markus meinte, er kann sich das erst nächste Woche anschauen, was mir ehrlich gesagt zu spät ist. |
| c09 | Ich kann dir dabei leider nicht helfen, weil ich nächste Woche im Urlaub bin, aber frag doch mal Sabine. | Ich kann dir dabei leider nicht helfen, weil ich nächste Woche im Urlaub bin, aber frag doch mal Sabine. |
| c10 | Die Offerte beläuft sich auf 12’500 Franken, zahlbar innert 30 Tagen, und das Velo steht dann ab Montag im Spital bereit. | Die Offerte beläuft sich auf 12’500 Franken, zahlbar innert 30 Tagen, und das Velo steht dann ab Montag im Spital bereit. |
| c11 | Also, ich habe mir das halt nochmal angeschaut und eigentlich ist das so gar nicht so schwierig. Wir müssen ja quasi nur die Liste für Montag neu sortieren. | Ich habe mir das nochmal angeschaut und tatsächlich ist das gar nicht so schwierig. Wir müssen ja quasi nur die Liste für Montag neu sortieren. |
| c12 | Der Zug fällt heute aus, also komme ich erst um halb zehn ins Büro. | Der Zug fällt heute aus, also komme ich erst um halb zehn ins Büro. |
| c13 | Ja, das machen wir so. Ich schicke dir den Entwurf heute Abend. | Ja, das machen wir so. Ich schicke dir den Entwurf heute Abend. |
| c14 | Äh, kannst du mir bitte noch die Unterlagen für Hamburg schicken, also die für das Treffen am Freitag – das wäre sehr hilfreich. | Kannst du mir bitte noch die Unterlagen für Hamburg schicken, also die für das Treffen am Freitag? Das wäre super. |

## Nachtrag 0.6.0: „Ruhig“ mit Sie und mit du – verworfen

Stand: 19.12.2026 · Gemma 3 4B Q4_K_M · Build-Rechner · Temperatur 0,2 · zehn Ruhig-Fälle
k01–k10 (neu: k09 geduzt, k10 gesiezt), jeder mit Ziel Sie und mit Ziel du. Alle Ausgaben stehen
in [ausgaben.md](ausgaben.md).

Gewünscht waren zwei Knöpfe „Ruhig · Sie“ und „Ruhig · du“. Das ausgelieferte „Ruhig“ (Regel
„Behalte die Anrede wie gesprochen“) liefert gute Nachrichten. Sobald die Anweisung aber eine
Anrede vorschreibt, kippt Gemma 3 4B:

- **In einem Schritt** (sechs Formulierungen: Regel im Systemtext, „kein Brief, keine
  Platzhalter“, Wortersatz mit Beispielen, „Behalte die Perspektive“, Anrede im Nutzertext,
  „ohne Briefanrede“ mit Beispiel):
  - Mit Ziel Sie entstehen Briefe mit Lücken, etwa „Sehr geehrte/r Herr/Frau [Name des
    Handwerkers], … Mit freundlichen Grüßen, [Ihr Name]“.
  - Das Modell erfindet Namen („Frau Müller“) oder dreht die Perspektive: „Tom, ich bin
    enttäuscht“ wird zu „Sehr geehrte/r Tom, ich möchte Sie bitten …“.
  - Mit Ziel du bleiben Herr Brandt und Frau Albrecht in den meisten Versuchen beim Sie.
  - Je ausführlicher die Regel, desto schlechter das Ergebnis.
- **In zwei Schritten** (erst das ausgelieferte „Ruhig“, dann nur die Anrede umstellen; Vorschlag
  des Nutzers):
  - Gezählt sind nur Nachrichten, die wirklich umgestellt werden müssen. Ziel Sie klappt in 2 von
    4 Fällen, Ziel du in 4 von 5.
  - Der typische Fehler: Das Modell stellt auch den Schreiber um. Aus „es gefährdet meine
    Sicherheit“ wird „… Ihre Sicherheit“, aus „Tom, ich bin enttäuscht“ wird „Tom, Sie sind
    enttäuscht“.
  - Ein ausdrücklicher Satz „ich/mein bleibt“ machte es schlimmer: „Sie möchten Sie darauf
    aufmerksam machen …“.
  - Eine Prüfung hätte solche Fehler erkennen können. Dann wäre aber jedes zweite Sie-Diktat
    ohne Umstellung geblieben, bei 5–8 s mehr Wartezeit.

**Entscheidung:** „Ruhig“ bleibt ein Knopf, und das Diktat bestimmt die Anrede. Wer siezen will,
diktiert mit „Sie“.

Zusätzlich schützt jetzt eine Prüfung gegen Platzhalter (`RewriteProblem.PLACEHOLDER`): Enthält
eine Antwort eckige Klammern, die nicht diktiert wurden, wie „[Name]“, wird der wortgenaue Text
eingefügt.

Ein größeres oder neueres Modell kann den Versuch wiederholen. Die Fälle k01–k10 und das Skript
sind dafür da.
