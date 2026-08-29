# Work Log

## Current state

_Task F (Voxscribe V1) complete_ — all phases P1–P7 done (last: P7.4, styling pass + README + Plain Voice
cleanup, 2026-07-12). No active coding task. Remaining before release are manual checks only (see Open
issues): physical-device mic-button handoff (GrapheneOS/OpenBoard), SAF-grant reboot persistence, and a
re-check of the model download names/hosts.

## Open issues

- **Physical-device test (manual):** mic-button handoff and round trip on
  GrapheneOS with OpenBoard (P4.4) — emulator verification uses HeliBoard;
  OpenBoard is unmaintained, behavior may differ.
- **Android 14 switch-back quirk:** `switchToPreviousInputMethod()` from a
  voice IME can fail depending on how the calling keyboard switched to it
  (florisboard#2684). Verify during P4.3/P4.4; fallback is tuning subtype
  flags, not custom switching logic.
- **Input-view layout polish:** `input_view.xml` margins/placement are rough;
  user will hand-tune directly in Android Studio (part of the P7.4 styling pass).
- **Model recommendation may age:** download guidance (P2.3) names
  `ggerganov/whisper.cpp` on Hugging Face and specific q5_1 files — re-check
  before release that these are still the canonical hosts/names.
- **Reboot persistence of the SAF grant** (P3.1): one manual reboot check.
- **AGP vs compileSdk minor mismatch (harmless warning):** `app/build.gradle.kts`
  sets compileSdk 37.1 (`release(37) { minorApiLevel = 1 }`) but AGP 9.2.1 was
  tested only up to 37.0. Silence by dropping `minorApiLevel = 1` (→ 37.0) or
  bumping AGP when a tested version exists.
- **`androidx.preference` frozen at 1.2.1 (maintenance mode):** only critical fixes
  promised; if a future Android release breaks it, options are limited (hand-rolled
  Views settings, or Compose). Low risk for a static screen.
- **Empty "test" model loads then returns null silently (P7.3 crash guard):** after the
  `whisper_full` try/catch, a magic-valid but tensor-less model (whisper's "empty model
  for testing" path) loads OK and returns null on every utterance — no crash, but also no
  feedback (null ≠ the empty-transcript hint). Proper reject-at-load is fragile (whisper
  doesn't expose "no tensors") → consider a warning on repeated null, or leave as-is.

## Decisions

- 2026-07-12 — **Panel model-warning tap stays `openSettings()` — no scroll-to-preference (Won't fix).**
  The settings screen already shows its own pinned model-warning banner, so the user lands on the problem
  regardless of scroll position; a true scroll/focus-to-preference isn't worth the extra
  `SettingsFragment`/`MainActivity` wiring. Closes the long-deferred P7.2/P7.3 item.
- 2026-07-10 — **ABI splits, no versionCode offset; F-Droid builds universal.**
  `splits.abi` (arm64-v8a + x86_64), `isUniversalApk = false` → two per-ABI APKs for
  direct releases. F-Droid overrides splits via an fdroiddata `prebuild` sed to build a
  single universal APK, so no per-ABI versionCode offset is needed (that's a Play-only
  requirement). Mirrors Trackbook.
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

_None yet._
