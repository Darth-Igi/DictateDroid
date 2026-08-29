# Work Log

## Current state

_No active coding task._ Voxscribe V1 is released — published on F-Droid since 2026-08-08
(versionCode 2 / versionName 1.0.1). Everything since has been quick fixes without a work plan:
the launcher-icon recolour, the `method.xml` subtype fix that made keyboards' mic keys find
Voxscribe, and a space key on the input panel. Those last two are committed but unreleased and
still owe a changelog entry (see Open issues).

## Open issues

- **Changelog owed at the next release:** two user-visible changes are committed but unreleased —
  the space key on the input panel (`06623e8`) and the mic-key fix (`115511b`). Next file is
  `metadata/en-US/changelogs/3.txt` (plain text, max 500 chars; `1.txt` and `2.txt` exist, current
  versionCode is 2).
- **Input-panel keys are not constrained to the parent:** in `input_view.xml`, `space_bar_button`
  and `backspace_button` hang off `record_button` only — which is `wrap_content` around the
  "Hold to talk" label. A longer translated label or a narrow screen pushes both keys outward with
  nothing to stop them clipping.
- **Ten dead launcher webps:** `mipmap-{m,h,x,xx,xxx}dpi/ic_launcher{,_round}.webp` are unreachable
  at `minSdk 29` (the manifest always resolves to `mipmap-anydpi-v26`) and still carry the old red.
  `res/mipmap-anydpi/` is an empty leftover directory.
- **Dangling comment:** `app/build.gradle.kts:39` points at "androidComponents below for the per-ABI
  versionCode" — no such block exists. The per-ABI versionCodes really are absent; they would be
  needed for F-Droid per-ABI split binaries.
- **Android 14 switch-back quirk:** `switchToPreviousInputMethod()` from a voice IME can fail
  depending on how the calling keyboard switched to it (florisboard#2684). Not observed in use;
  the fallback is tuning subtype flags, not custom switching logic.
- **Model recommendation may age:** the download guidance (P2.3) names `ggerganov/whisper.cpp` on
  Hugging Face and specific q5_1 files — worth re-checking periodically that these are still the
  canonical hosts and names.
- **AGP vs compileSdk minor mismatch (harmless warning):** `app/build.gradle.kts` sets compileSdk
  37.1 (`release(37) { minorApiLevel = 1 }`) but AGP 9.2.1 was tested only up to 37.0. Silence by
  dropping `minorApiLevel = 1` (→ 37.0) or bumping AGP when a tested version exists.
- **`androidx.preference` frozen at 1.2.1 (maintenance mode):** only critical fixes promised; if a
  future Android release breaks it, options are limited (hand-rolled Views settings, or Compose).
  Low risk for a static screen.
- **Empty "test" model loads then returns null silently (P7.3 crash guard):** after the
  `whisper_full` try/catch, a magic-valid but tensor-less model (whisper's "empty model
  for testing" path) loads OK and returns null on every utterance — no crash, but also no
  feedback (null ≠ the empty-transcript hint). Proper reject-at-load is fragile (whisper
  doesn't expose "no tensors") → consider a warning on repeated null, or leave as-is.

## Decisions

- 2026-08-29 — **Closed tasks are deleted from `.ai/WORK_PLAN.md` and `.ai/WORK_LOG.md`, not kept
  in them.** Why: git history holds them in full (`git show 6cb39f0:.ai/WORK_PLAN.md` and
  `…:.ai/WORK_LOG.md` for the V1 task), while these files are read at the start of every planning
  session — 999 lines of closed-task detail is context cost with no reader. Live state (Current
  state, Open issues, Decisions) always stays; only History and the plan Archive are emptied.
- 2026-08-29 — **The 30-second recording cap is a product choice, and the comment explaining it at
  `Keys.kt:52` is factually wrong — deliberately left unchanged.** whisper.cpp already chunks
  internally (`whisper_full_with_state` slides a 30 s window across the full mel buffer), so
  "longer input would need chunking" is false. The real limits are push-to-talk ergonomics, the
  indeterminate "Transcribing…" spinner, and buffering ~320 KB/s of audio in an IME process.
  Don't "fix" the comment on sight.
- 2026-08-29 — **The space key sends `KEYCODE_SPACE` via `sendDownUpKeyEvents`, not
  `commitText(" ", 1)`.** Why: a key event passes through the editor's own key handling, so a space
  accepts an autocomplete suggestion in a URL bar or commits a recipient chip in a mail field
  exactly as a hardware space bar does; it also mirrors the backspace key beside it. `commitText`
  would always insert a literal space and bypass all of that.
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
