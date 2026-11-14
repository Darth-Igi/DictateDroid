# Herkunft und Lizenzen

DictateDroid ist ein eigenständiges Projekt unter der MIT-Lizenz (siehe `LICENSE`).
Es baut auf fremdem, ebenfalls MIT-lizenziertem Code auf:

| Bestandteil | Quelle | Lizenz | Lizenztext |
|---|---|---|---|
| Voxscribe (Fork-Basis, Stand v1.0.4) | https://codeberg.org/y20k/voxscribe | MIT, © 2026 Y20K.org | `licenses/VOXSCRIBE-LICENSE.md` |
| Blitztext (Textlogik, Schreibmodus-Prompts; nach Kotlin portiert) | https://github.com/cmagnussen/blitztext-app | MIT, © 2026 Blitztext contributors | `licenses/BLITZTEXT-LICENSE` |
| whisper.cpp (Submodul `external/whisper.cpp`) | https://github.com/ggml-org/whisper.cpp | MIT, © The ggml authors | `licenses/WHISPER.CPP-LICENSE` |
| llama.cpp (Submodul `external/llama.cpp`, Stand b12367; nur die Kernbibliothek, ohne Netzwerkteile) | https://github.com/ggml-org/llama.cpp | MIT, © The ggml authors | `licenses/LLAMA.CPP-LICENSE` |

Die Git-Historie von Voxscribe ist in diesem Repository vollständig enthalten. Dateien, die
aus Voxscribe stammen, tragen weiterhin dessen Urheberhinweis im Dateikopf.

## Namen und Marken

„Voxscribe“ und „Blitztext“ sind die Namen der jeweiligen Ursprungsprojekte. DictateDroid
verwendet weder deren Namen noch deren Logos, Icons oder sonstige Gestaltung und steht in
keiner Verbindung zu diesen Projekten oder ihren Autoren. Das App-Icon von DictateDroid ist
neu gezeichnet.
