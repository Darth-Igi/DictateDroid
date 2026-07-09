# Work Log

## Current state

P1.2 done — Phase P1 complete (repo scaffolding + app foundation). Next: P2.1 —
replace MainActivity with the settings screen (androidx.preference lands here).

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
- **AGP vs compileSdk minor mismatch (harmless warning):** `app/build.gradle.kts`
  sets compileSdk 37.1 (`release(37) { minorApiLevel = 1 }`) but AGP 9.2.1 was
  tested only up to 37.0. Silence by dropping `minorApiLevel = 1` (→ 37.0) or
  bumping AGP when a tested version exists.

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

### 2026-07-09 — Phase P1 complete
- Outcome: done
- Summary: repo under git on `main` (MIT `LICENSE.md`, `README.md`, `.gitignore`); app foundation wired and verified (`Voxscribe` Application → `initPreferences()`, `Keys`, `PreferencesHelper`).
- Open issues carried forward: AGP-vs-compileSdk-37.1 build warning (harmless); `PROJECT_BRIEF` SDK levels corrected in Step 4.2.

### 2026-07-09 — P1.2 — App foundation: Application subclass, Keys, PreferencesHelper
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/Keys.kt` (new; `object Keys`, `PREFERENCES_FILE_NAME_SUFFIX`)
    - `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt` (new; `object`, `Context.initPreferences()`)
    - `app/src/main/java/org/y20k/voxscribe/Voxscribe.kt` (new; `Application`, log + `initPreferences()`)
    - `app/src/main/AndroidManifest.xml` (`android:name=".Voxscribe"`)
- Notes:
    - `strings.xml` already had `app_name` = "Voxscribe" (template) — no edit.
    - Prefs store built manually as `getSharedPreferences("${packageName}_preferences", MODE_PRIVATE)` — same file `PreferenceManager.getDefaultSharedPreferences` uses, so P2.1's settings screen shares it without pulling `androidx.preference` in early.
    - Conventions set: per-class log tag via `X::class.java.simpleName`; header tagline `VOXSCRIBE - Offline Voice-Input Keyboard for Android`.
    - Verified: compiles, launches unchanged, `Voxscribe application started.` in logcat.

### 2026-07-09 — P1.1 — Initialize repository and hygiene files
- Outcome: done
- Files changed:
    - `.gitignore` (consolidated `/.idea/*` → `/.idea/`; added `.kotlin/`, `.claude/`)
    - `LICENSE.md` (new; MIT, `Copyright (c) 2026 - Y20K.org`, mirrors Stay Put)
    - `README.md` (new; name, WIP status, one-paragraph description + MIT line)
- Notes:
    - `git init -b main`; first commit `a71a450 "Initial commit"`, author y20k <mail@y20k.org>; 44 files tracked.
    - `.ai/` committed in full (incl. `PLANNING_PROMPT.md`) per user decision — project versions its history in-repo.
    - Deviations from plan wording: filename is `LICENSE.md` not `LICENSE`; `.gitignore` `.idea/*` lines consolidated (not purely appended) — both to match Stay Put convention.
