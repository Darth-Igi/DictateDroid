# Work Log

## Current state

Planning complete; no iterations implemented yet. Start with P1.1.

## Open issues

- **Physical-device test (manual):** mic-button handoff and round trip on
  GrapheneOS with OpenBoard (P4.4) — emulator verification uses HeliBoard;
  OpenBoard is unmaintained, behavior may differ.
- **Android 14 switch-back quirk:** `switchToPreviousInputMethod()` from a
  voice IME can fail depending on how the calling keyboard switched to it
  (florisboard#2684). Verify during P4.3/P4.4; fallback is tuning subtype
  flags, not custom switching logic.
- **Model recommendation may age:** download guidance (P2.3) names
  `ggerganov/whisper.cpp` on Hugging Face and specific q5_1 files — re-check
  before release that these are still the canonical hosts/names.
- **Reboot persistence of the SAF grant** (P3.1): one manual reboot check.

## Decisions

- 2026-07-09 — **Whisper backend: vendored whisper.cpp (git submodule) +
  CMake/NDK + custom thin JNI bridge.** Confirmed against alternatives:
  official repo ships a maintained Kotlin/JNI Android example; FUTO Voice
  Input (closest existing product) uses whisper.cpp via JNI as an IME; TFLite
  route (woheller69/whisperIME) adds a heavy ML framework for no gain. Custom
  JNI needed because the stock example wrapper exposes no `language` parameter.
- 2026-07-09 — **ABIs: arm64-v8a + x86_64.** whisper.cpp CPU backend builds
  both; preserves the author's emulator test loop. Native part must build
  Release even for debug APKs (speed).
- 2026-07-09 — **Model access: SAF persistable URI + `ParcelFileDescriptor` →
  `/proc/self/fd` path.** No copy of a 60–500 MB file into app storage;
  matches the "point the app at the file" mental model. Fallback if the fd
  path fails with whisper.cpp's loader: buffer-based init
  (`whisper_init_from_buffer_with_params`).
- 2026-07-09 — **Recording cap: 30 s, hence countdown indicator required.**
  Whisper natively processes 30-second windows; longer input would need
  chunking logic — out of scope for push-to-talk. Bounds memory and latency.
- 2026-07-09 — **Language modes map directly onto whisper.cpp:** favourite
  languages pass an ISO code; auto-detect passes "auto"/null
  (`whisper_full_params.language`) — auto-detection is a first-class engine
  feature, no extra logic. `.en` models break both modes → info screen says
  multilingual only.
- 2026-07-09 — **No Navigation component:** one settings screen, hosted
  directly; smallest dependency surface. Coroutines + androidx.preference are
  the only dependency additions besides the vendored whisper.cpp.

## History

<!--
Newest first.

### YYYY-MM-DD — <ID> — <short goal>
- Outcome: done / partial / blocked
- Files changed:
    - `path/to/file`
- Notes: decisions, issues, things to watch next time.
-->
