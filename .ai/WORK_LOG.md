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

### 2026-07-12 — Task "Voxscribe V1" (F) closed
- Outcome: done
- Summary: offline voice-input IME complete end to end — settings screen; SAF model selection + shared
  validity check; IME shell + keyboard mic-button handoff; RECORD_AUDIO trampoline + push-to-talk capture;
  vendored whisper.cpp via JNI with on-device transcription committed through the `TranscriptProcessor` seam;
  favourite-languages / auto-detect modes; and the P7 polish (theming, full-width warning banner, IME nav-bar
  tint, record-FAB feedback, README).
- Residual issues: manual pre-release checks only (physical-device handoff, SAF-grant reboot persistence,
  model name/host re-check); plus latent Open-issues notes (empty-test-model null-silent, AGP/compileSdk-37.1
  warning, androidx.preference maintenance mode).

### 2026-07-12 — Phase P7 complete
- Outcome: done
- Summary: language modes & polish — P7.1 language selector wiring, P7.2 invalid-model warning on the panel,
  P7.3 edge-state sweep, P7.4 styling pass + README. Off-plan theming (theme selection + dynamic colors +
  About, commit `433e4c7`) reconciled here.
- Open issues carried forward: input-view margin hand-tuning (author, in Android Studio); the manual
  pre-release checks above.

### 2026-07-12 — P7.4 — Styling pass and README update
- Outcome: done
- Files changed:
    - `app/src/main/res/layout/input_view.xml` (status_* rename + Group double-ref fix; full-width tappable warning banner replacing the zero-size Group)
    - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt` (status_* vars; `modelWarningView` → `LinearLayout`; dropped unused `modelWarningIcon` + imports)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (status_* refs; single-listener banner click; record-FAB pressed/ripple; `applyNavigationBarAppearance()` for the IME nav-bar icon tint)
    - `app/src/main/java/org/y20k/voxscribe/helpers/AppThemeHelper.kt` (extracted `resolveNightMode`, reused by the nav-bar tint)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` (new Setup "Microphone permission" preference; honest model-file summary on unreadable/invalid)
    - `app/src/main/res/values/strings.xml` (microphone-permission strings; `pref_model_file_summary_invalid`; Plain Voice em-dash cleanup)
    - `README.md` (full setup/features/privacy rewrite; no-INTERNET note; Plain Voice pass)
    - `.ai/PROJECT_BRIEF.md` (AppThemeHelper + Theming section + widened SettingsFragment role)
- Notes:
    - **Scope grew (user-approved) beyond the plan's allowed files.** Added a Setup **Microphone permission**
      preference → App info › Permissions via `ACTION_APPLICATION_DETAILS_SETTINGS` (matches `PermissionActivity`).
      Fixed **white IME nav-bar icons on the light theme**: the system-drawn dismiss chevron + IME-switcher globe
      followed the IME window's default (light) nav-bar appearance → invisible on the light panel; now
      `WindowCompat…isAppearanceLightNavigationBars` is set from `AppThemeHelper.resolveNightMode` on every
      `onWindowShown`.
    - **Control-on-surface contrast (old open issue) = resolved by the 2026-07-12 theming port**, not a real
      defect: icons resolve to `colorOnSurfaceVariant` on `colorSurface`, good contrast in both modes. The
      genuine white-icon problem was the IME nav icons (above).
    - **Scroll-to-preference on the panel banner = Won't fix** (user decision; see Decisions).
    - **Plain Voice pass** (expert) over README + strings: removed the em-dash flood + bold pseudo-header steps;
      **Title-Case settings titles kept** per the author's house style (reverted the sentence-case suggestion for
      `App Theme` / `Dynamic Colors` / `App Version`).
    - Verified (emulator, user): builds clean; status rename intact; banner full-width tappable; nav icons
      contrast in light theme; record-FAB ripple; mic-permission pref opens App info; stale model summary now
      honest; README/strings read cleanly.

### 2026-07-12 — P7.3 — Edge-state sweep
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (no-speech feedback; `abandonRecording()` + `transcriptionJob` cancel-on-leave; single mic gate `applyRecordButtonState()`; `setBannerClick` on real views)
    - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt` (`noSpeechText` + `modelWarningIcon` refs; `ImageView` import)
    - `app/src/main/res/layout/input_view.xml` (new centered `no_speech_text`; scope expansion)
    - `app/src/main/res/values/strings.xml` (`input_view_no_speech`)
    - `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt` (strip all `[...]` annotations + collapse whitespace; scope expansion)
    - `app/src/main/cpp/whisper_jni.cpp` (try/catch guard around `whisper_full`; scope expansion)
    - `app/src/main/AndroidManifest.xml` (`PermissionActivity` `taskAffinity=""`; scope expansion)
- Notes:
    - **Criterion 1 (empty/whitespace → feedback):** new **centered** `no_speech_text` view (user: `countdown_text` isn't centered, so a dedicated view). `commitTranscript` → `isBlank()` (was `isEmpty()`, missed a whitespace-only " " commit) + returns Boolean; `transcribe` shows the hint *after* `showBusyState(false)` clears the shared slot. `NO_SPEECH_FEEDBACK_MILLIS` file-local const (Keys.kt out of scope).
    - **Scope expansion — WhisperBridge `[...]` strip (user-directed):** P6.4's `[BLANK_AUDIO]`-only strip missed localized non-speech tags (`[Musik]`/`[MUSIK]`). Now `Regex("\\[[^\\]]*\\]")` + `\s+`→`" "` (also merges segment newlines) → a pure-annotation clip becomes `""` → the hint. Single source of truth for every caller.
    - **Criterion 2 (no stuck recording/busy):** `abandonRecording()` extracted; called in `onCreateInputView` (a recreation mid-hold — e.g. rotation — orphans the capture from its old view) and `onFinishInputView`; `transcriptionJob` cancelled on leave (no cross-field commit + the `finally` clears busy); transient hint dropped on leave. Rotation-*during-transcription* outcome is device-dependent (cancel vs. complete) — not a stuck state either way.
    - **Criterion 3 (mutually consistent states):** single mic gate `applyRecordButtonState() = permission && modelUsable && !transcribing`, replacing three methods that each stomped `recordButton.isEnabled` (the flagged `showBusyState(false)` unconditional re-enable). New `modelUsable`/`transcribing` fields; `showModelWarning()` extracted; the transcribe else-branch drops the gate + warns on a mid-transcription load failure. Single banner view ⇒ two overlapping warnings impossible; permission-first priority kept. Mic now starts disabled on show until the async model check confirms usability.
    - **Folded fix — banner tappable (user-approved):** the click listener sat on the zero-size `model_warning_view` Group (0dp×0dp, receives no touches) → broke P5.1's tap-to-retry and the fresh-install permission flow. Moved to the real icon + text views (`setBannerClick`). Full-width tap target deferred to P7.4.
    - **Folded fix — native crash guard (user-approved scope expansion, `whisper_jni.cpp`):** a magic-valid but tensor-less model hits whisper's "empty model for testing" path, *loads OK*, then `whisper_full` throws `std::out_of_range` → SIGABRT (a C++ exception across JNI aborts — uncatchable in Kotlin). Wrapped `whisper_full` + segment extraction in C++ try/catch (`std::exception` + `catch(...)`) → returns null; JNI cleanup (`ReleaseFloatArrayElements`/`ReleaseStringUTFChars`) now runs on the throw path too. Latent since P6.3. `WhisperBridge.kt` needed no change (already treats null as failure). **Residual:** an empty "test" model now loads-then-returns-null silently (no crash, no feedback) — see Open issues.
    - **Folded fix — PermissionActivity task affinity (user-approved scope expansion, `AndroidManifest.xml`):** `launchPermissionActivity`'s required `FLAG_ACTIVITY_NEW_TASK` + the activity's default (app package) task affinity made a banner-triggered permission request foreground the app's *existing* task — surfacing the last-opened activity (file picker / keyboard settings) behind the transparent trampoline. `taskAffinity=""` isolates it in its own task. Pre-existing P5.1 bug, surfaced by making the banner tappable.
    - **Fixture correction:** the `lmgg` fake model (4 bytes: magic only) was the wrong tool for the else-branch — it crashes inference rather than failing the load. The real else-branch test is "delete the model before first use" → `ModelHelper` `UNREADABLE` → warning + mic disabled (verified).
    - Verified (emulator, user): all three criteria + the four folded tests pass; logs confirm the crash guard (`whisper_full threw: map::at`) and the vanished-model warning (`ModelHelper … UNREADABLE`).

### 2026-07-12 — Off-plan — App theme selection + dynamic colors (not a plan iteration)
- Outcome: done — committed `433e4c7`
- Files changed:
    - `helpers/AppThemeHelper.kt` (new; ported from escapepod — `setTheme` via AppCompatDelegate, `setupDynamicColors`, and `createInputViewContext` for the IME panel)
    - `SettingsFragment.kt` (General category: theme picker + dynamic-colors toggle; About category: tap-to-copy app version)
    - `MainActivity.kt` (implements `OnSharedPreferenceChangeListener` → applies the theme when it changes)
    - `Voxscribe.kt` (apply theme + dynamic colors at startup)
    - `helpers/PreferencesHelper.kt` (register/unregister listener + theme / dynamic-color accessors)
    - `ui/InputViewLayoutHolder.kt` (inflate through the themed context)
    - `VoiceInputService.kt` (rebuild the cached input view when the theme signature changes)
    - `Keys.kt`, `res/values/strings.xml`, three theme drawables (`ic_smartphone`, `ic_color_palette`, `ic_dialog`)
- Notes:
    - **Origin:** user hand-transferred escapepod's theming; this session cleaned it to voxscribe style (comments/naming, swapped the KTX `edit{}` for the project's `.edit().apply()`, dropped unused imports) and did the new IME wiring.
    - **IME-theming gotcha:** `AppCompatDelegate.setDefaultNightMode` + `DynamicColors.applyToActivitiesIfAvailable` only touch Activities, never an `InputMethodService`. The panel inflates through `AppThemeHelper.createInputViewContext`: `createConfigurationContext` with the resolved `uiMode`, `ContextThemeWrapper(AppTheme)`, then `DynamicColors.wrapContextIfAvailable` (gated on the toggle).
    - **Cached input view:** a theme change while the IME is live → `onWindowShown` compares a `themeSelection|dynamicColors` signature and calls `setInputView(onCreateInputView())`.
    - **Ordering:** `saveDynamicColorsEnabled` runs before `setupDynamicColors` (the pref-change listener fires before the framework persists; `setupDynamicColors` reads the pref back).
    - **Scope = dark/light + dynamic colors** (user choice; matches HeliBoard/FlorisBoard, which both do both on the keyboard surface).
    - **Category order (user-set):** General → Speech recognition → Model → Setup → About.
    - Verified (emulator, user): builds clean; theme picker / dynamic-colors toggle / version-copy work; panel honors the theme on fresh open and rebuilds on change.
- Plan interaction: **P7.4 (styling pass)** must reconcile with theming (panel already honors theme + dynamic colors); P7.3 unaffected.

### 2026-07-11 — P7.2 — Invalid-model warning on the input view
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (`refreshModelState()` on window show; state-aware banner click; permission-before-model priority)
- Notes:
    - **Only 1 of 3 allowed files changed** — the `input_view_model_warning` string and the `modelWarningView`/`modelWarningText` refs already existed (P4.2/P5.1), so `strings.xml` and `InputViewLayoutHolder` were untouched.
    - **`refreshModelState()` runs on `onWindowShown` after `refreshPermissionState()`.** Early-returns unless mic permission is held (permission owns the banner — P7.3's one-warning rule); else runs the shared `ModelHelper.checkModel(this)` off-main (`withContext(Dispatchers.IO)`) → non-VALID: banner (`input_view_model_warning`) + mic disabled; VALID: banner cleared + mic enabled. Re-asserts the permission guard after the async check so a revoke during the check hands the banner back to permission handling.
    - **Banner click is now state-aware** — removed the static `onCreateInputView` listener; the permission branch sets `launchPermissionActivity()`, the model branch sets `openSettings()`. One shared banner, permission before model.
    - **Single source of truth (criterion 3):** same `ModelHelper.checkModel` the settings screen uses; no duplicated validity logic.
    - **"Scroll/focus on the model picker" (criterion 1 literal) deferred (user-approved):** tap opens plain `openSettings()` — settings already shows its own model-warning banner pinned at the top. True scroll-to-preference needs `SettingsFragment`/`MainActivity` (outside P7.2's allowed files) → P7.4 (see Open issues).
    - **Debugging detour:** first emulator test showed the no-model banner not appearing. Temporary diagnostic logs (added, then removed) proved the panel path is correct — `refreshModelState` runs, resolves `NOT_SELECTED`, reaches the show branch, and the banner renders. Root cause was a stale/incomplete first build; a clean rebuild works. A proposed child-view `Group`-toggle "fix" was **rejected** — the async ConstraintLayout `Group` GONE→VISIBLE renders fine (logs + visual confirm). Benign: `onWindowShown` fires twice per show (two idempotent banner-shows), same as `refreshPermissionState`.
    - Verified (emulator, user): permission denied → permission banner; grant → no-model banner + mic disabled + tap opens settings; valid model → normal panel, mic enabled, no IME restart.

### 2026-07-11 — P7.1 — Language selector wiring
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (switcher config + checked-listener; `activeLanguageCode` state; `configureLanguageSwitcher()` on window show; `resolveTranscriptionLanguage()`; trailing space on commit)
- Notes:
    - **Only 1 of 3 allowed files changed.** Switcher views + prefs accessors already existed (P4.2 layout, P2.2 prefs), so `InputViewLayoutHolder` and `PreferencesHelper` were untouched.
    - **Active-choice persistence = in-memory service field (`activeLanguageCode`), not a pref (deliberate).** The `InputMethodService` outlives the input view, so the choice survives IME show/hide per the criterion. Surviving a full IME teardown/reboot would need a new `Keys` pref key (out of P7.1's allowed files) — deferred unless wanted.
    - **`configureLanguageSwitcher()` runs on `onWindowShown`** (next to `refreshPermissionState`): re-reads mode + favourites each show so a settings change is reflected, without resetting a still-valid active choice. Auto mode → selector `GONE`; favourite mode → buttons relabelled with uppercased ISO codes, selector shown, active choice re-checked (falls back to favourite one when unset / no longer offered).
    - **Language flows to `WhisperBridge.transcribe` via `resolveTranscriptionLanguage()`:** null (auto → whisper auto-detect) else the active ISO code. Replaces the P6.3 hardcoded null.
    - **Trailing space on commit (user-reported during test):** consecutive dictations ran together; `commitTranscript` now commits `"$text "`. Trailing not leading (no stray leading space in an empty field); non-empty only (silence still commits nothing); no double space (WhisperBridge already trims). Kept out of `TranscriptProcessor` so that seam stays a clean V1 pass-through. Edge (→ P7.3): the space is always appended regardless of cursor position / surrounding text.
    - Verified (emulator, user): favourite mode shows both ISO codes and toggles the active one; choice persists across show/hide; auto mode hides the selector; `de`→German, `en`→English, auto handles both; two consecutive sentences separated by a single space.

### 2026-07-11 — Phase P6 complete
- Outcome: done
- Summary: Whisper engine wired end to end — native whisper.cpp build (P6.1), JNI bridge + SAF-fd
  model load (P6.2), off-main transcription logged (P6.3), commit through the `TranscriptProcessor`
  seam (P6.4), and model lifecycle: lazy load / reuse / reload-on-change / release (P6.5). Speaking
  into a focused field now commits an on-device transcript.
- Open issues carried forward: all existing Open-issues items stand; P6 added three targeting P7.4
  (control-on-surface contrast, neutral status-view naming, stale settings model-file summary).
  Nothing blocks P7.

### 2026-07-11 — P6.5 — Model lifecycle: lazy load, reuse, reload on change
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt` (`loadModel` → `ensureModelLoaded`: lazy/reuse/reload; `loadedModelUri` token; `engineScope` + `releaseAsync`; shared `releaseContext`)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (call site → `ensureModelLoaded`; `onDestroy` → `releaseAsync`)
- Notes:
    - **`loadModel` → `ensureModelLoaded`** (renamed — no longer unconditionally loads). Keys off a stored-URI token (`PreferencesHelper.loadModelUri()`): resident context + unchanged URI → reuse (skip the seconds-long native load); no context or changed URI → release + load fresh; empty URI / unopenable fd / failed init → false. All on `whisperDispatcher`.
    - **Teardown via `releaseAsync()`** on an engine-lifetime `CoroutineScope(SupervisorJob + whisperDispatcher)` — the service's `serviceScope` is cancelled in `onDestroy`, so the release rides its own scope and queues after any in-flight `nativeTranscribe`, never freeing a context mid-inference. Private `releaseContext()` shared by the reload path and `release()`.
    - **Reuse over re-validation (deliberate):** a resident model whose file is deleted behind our back keeps transcribing from memory — reuse is correct; the hot path does not re-check the file (that would defeat the reuse criterion). Graceful failure only triggers when a load is actually attempted (first use / reload).
    - **Invalid-model UX stays P7.2:** here a false from `ensureModelLoaded` just skips quietly (no commit, no crash); the panel warning + mic disable land in P7.2.
    - Verified (emulator, user): utterance 1 loads, utterance 2 reuses (log timing differs); picking a different model reloads; IME teardown logs "Model released."; deleting a not-yet-loaded / to-be-reloaded model fails gracefully, no crash. Found during test: settings model-file summary goes stale after deletion (→ new open issue, P7.4).

### 2026-07-11 — P6.4 — Commit transcript through the TranscriptProcessor seam
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/TranscriptProcessor.kt` (new; pass-through V2 seam)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (`commitTranscript` → process + `commitText`)
    - `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt` (strip `[BLANK_AUDIO]` — retry fix, scope expansion)
- Notes:
    - **`TranscriptProcessor` = `object`, `process(transcript) = transcript`** (pass-through), commented as the single V2 post-processing seam (punctuation/formatting/translation go here, nowhere else). Matches the `object` convention of the other helpers.
    - **Commit path:** `transcribe()` → `commitTranscript()` runs the text through `TranscriptProcessor.process(...)` then `currentInputConnection?.commitText(text, 1)` (insert at cursor). Empty result commits nothing (early return); null `currentInputConnection` (field gone mid-transcription) also commits nothing. Runs on Main (back on `serviceScope` after the bridge suspend resumes) — where `commitText` must run.
    - **Blank-audio fix (one retry, applied):** whisper emits the literal `[BLANK_AUDIO]` for silence/non-speech — non-empty, so it was being committed (criterion-2 fail). Fixed in `WhisperBridge` (scope expansion, user-approved) next to the existing leading-space trim: `.replace("[BLANK_AUDIO]", "").trim()`. Exact marker + strip-then-trim verified against whisper.cpp's own `examples/python/whisper_processor.py`. Single source of truth — every caller now gets clean output; a silence clip yields `""` and the empty-guard drops it.
    - **P7.3 forward:** the "nothing recognized" user feedback for the now-empty silence case still belongs to P7.3 — P6.4 just stays silent.
    - Verified (emulator, user): sentence commits at the cursor (1); silence commits nothing, no `[BLANK_AUDIO]` (2, after the fix); round trip works in a third-party field (3).

### 2026-07-11 — P6.3 — End-to-end transcription (log only)
- Outcome: done
- Files changed:
    - `app/src/main/res/values/strings.xml` (added `input_view_transcribing`)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (release → transcribe off-main + log transcript; `showBusyState`)
- Notes:
    - **Only 2 of 4 allowed files changed.** `WhisperBridge`'s API was already complete (P6.2); `InputViewLayoutHolder` untouched — reused the existing `recordButton` / `recordingIndicator` / `countdownText` refs, no layout change.
    - **Busy indicator (user choice — spinner + FAB word):** the recording-indicator slot sits in the cramped gap between the settings gear and the centred FAB — fine for a 2-digit countdown, too tight for a word. So the P5 spinner is reused in that slot with its countdown text blanked, and "Transcribing…" rides the `ExtendedFloatingActionButton` (relabelled + disabled), restored to "Hold to talk" after. No `input_view.xml` edit — layout is P7.4 + the user's uncommitted hand-tuning.
    - **Language = `null` (auto-detect)** — the favourite-language selector is P7.1. **Model load = fresh on every utterance** (`loadModel` replaces any prior model); lazy-load/reuse/reload is P6.5, no lifecycle logic added here.
    - **Empty-capture guard:** `samples.isNotEmpty()` skips the model load + inference on the P7.3 double-stop phantom (0 samples).
    - **Off-main + responsive:** `loadModel`/`transcribe` run on `WhisperBridge`'s single-thread IO dispatcher; busy state toggled in a `finally`. Transcript is logged only — field commit is P6.4.
    - **Deferred edges (→ P7.3):** `showBusyState(false)` re-enables the mic unconditionally (`refreshPermissionState` is the real authority on next window show — fine while permission is held); leaving the panel mid-transcription lets the coroutine finish and log against a detached view (harmless).
    - Verified (emulator, user): all three acceptance criteria met — transcript in logcat, busy state shows/clears, spoken sentence yields a recognizable transcript; nothing committed to the field.

### 2026-07-11 — Phase P5 complete
- Outcome: done
- Summary: mic permission + push-to-talk recording built — RECORD_AUDIO trampoline flow (P5.1),
  `RecorderHelper` capturing 16 kHz mono float via `AudioRecord` behind a push-to-talk mic FAB
  (P5.2), and a 30 s hard cap with live countdown (P5.3). Captured audio is logged, not yet
  transcribed (P6.3).
- Open issues carried forward: record FAB pressed/ripple state (→ P7.4); double-stop at the exact
  cap+release coincidence (→ P7.3); plus existing items (physical-device handoff, Android-14
  switch-back, input-view polish, model-name aging, SAF reboot persistence, AGP/compileSdk-37.1
  warning, androidx.preference maintenance mode).

### 2026-07-11 — P5.3 — 30-second cap with countdown
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/Keys.kt` (added `MAX_RECORDING_SECONDS = 30`)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (countdown coroutine + cap; cancel on release/leave)
- Notes:
    - **Cap enforced in the service, not `RecorderHelper`** (out of P5.3's allowed files): a `countdownJob` on `serviceScope` (Main) ticks `countdownText` 30→1 (one `delay(1000)` per second) and at the cap calls the **same `stopRecording()` path as a release**, so captured audio flows identically once P6.3 lands. `RecorderHelper` unchanged.
    - **Countdown display = bare number** (user choice over an externalized "30 s" string — `strings.xml` out of P5.3 scope); resets to 30 each hold, hidden with the indicator on stop.
    - **Cancel paths:** early release (`stopRecording`) and leaving the panel (`onFinishInputView`) both `cancelCountdown()`; the cap path clears `countdownJob` before stopping so its own cancel is a no-op (no self-cancel).
    - **`InputViewLayoutHolder` untouched** — `countdownText` ref already existed from P4.2; only 2 of 3 allowed files changed.
    - **Deferred edge (→ P7.3):** a release landing in the exact main-loop gap as the cap firing can run `stopRecording()` twice → one harmless extra `Captured 0 samples` log; no crash, nothing double-committed. Guard state left out by design.
    - Verified (emulator): 30 s hold → auto-stop with ~480 000 samples; countdown ticks 30→1 and resets; early release cancels with no phantom ticks; leave-mid-hold releases cleanly; no crash.

### 2026-07-11 — P5.2 — Push-to-talk audio capture
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/helpers/RecorderHelper.kt` (new; `AudioRecord` capture → `FloatArray`)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (mic FAB → push-to-talk touch listener; recording indicator; `onFinishInputView` cancel; removed P6.2 smoke-test hook)
- Notes:
    - **`RecorderHelper` is an `object`** (matches ModelHelper/WhisperBridge; one recording at a time). Captures 16 kHz mono PCM-16 via `AudioRecord`, source **`VOICE_RECOGNITION`** (ASR-appropriate — keeps AGC/noise-suppression off the signal, unlike `MIC`/`VOICE_COMMUNICATION`). Read loop on `Dispatchers.IO`; a `@Volatile` flag publishes the stop signal; the loop **owns the recorder lifecycle** (releases in a `finally` on stop/cancel/error). PCM shorts → float via ÷32768, concatenated once on stop (short-chunk list, no per-sample boxing).
    - **API:** `start(): Boolean` (false if init fails — never crashes), `suspend fun stop(): FloatArray`, `cancel()` (discards; view teardown), `isRecording`.
    - **Constants kept local to `RecorderHelper`**, not `Keys` (out of P5.2 scope; the 30 s cap constant lands there in P5.3).
    - **P6.2 temporary smoke-test hook removed** (was slated for P6.3, but P5.2 rewires the same FAB). `WhisperBridge` reconnects in P6.3; the service now logs the captured sample count.
    - **No build files touched** — coroutines were pulled forward in P6.2. `InputViewLayoutHolder` also untouched (the `recordingIndicator` ref already existed from P4.2), so only two of the four allowed files changed.
    - Touch listener consumes DOWN/UP/CANCEL; `performClick()` on release for accessibility + lint; permission re-checked on DOWN (mid-session revoke not caught by `onWindowShown`).
    - Verified (emulator): 5742 ms hold → 90 240 samples (~98 % of nominal 16 kHz, buffer-priming latency); indicator shows exactly while holding; leave-mid-hold releases cleanly; no crash.

### 2026-07-11 — P5.1 — RECORD_AUDIO permission flow with trampoline activity
- Outcome: done
- Files changed:
    - `app/src/main/res/values/strings.xml` (added `input_view_permission_denied`)
    - `app/src/main/AndroidManifest.xml` (RECORD_AUDIO uses-permission; registered transparent `.PermissionActivity`)
    - `app/src/main/java/org/y20k/voxscribe/PermissionActivity.kt` (new; transparent trampoline)
    - `app/src/main/res/layout/input_view.xml` (added `@+id/model_warning_text` — scope expansion)
    - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt` (added `modelWarningText` ref)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (permission gate, banner wiring, onWindowShown refresh, helpers)
- Notes:
    - **Trampoline, not MainActivity:** an `InputMethodService` is not an Activity and cannot request runtime permissions; MainActivity is full-screen, so reusing it would eject the user into settings mid-typing. `PermissionActivity` is a transparent `ComponentActivity` (NOT `AppCompatActivity` — that demands a `Theme.AppCompat` theme and would crash under the platform `Theme.Translucent.NoTitleBar`), launched with `FLAG_ACTIVITY_NEW_TASK` + `excludeFromRecents`. Requests RECORD_AUDIO then finishes; permanent denial (`denied && !shouldShowRequestPermissionRationale`) routes to the OS app-info page — no persisted "asked before" flag, so `Keys`/`PreferencesHelper` untouched.
    - **Denied state reuses `model_warning_view`** (user choice over a dedicated view or two stacked warnings): banner "Microphone access needed. Tap to grant.", mic FAB disabled, banner tap re-requests. **P7.2/P7.3 reconciliation (carried):** P7.2 adds the invalid-model warning to this same banner; P7.3 already requires "never two overlapping warnings" — agreed priority **permission before model** (permission is the proximate record-time blocker and the model issue is also shown in the settings banner, so the panel's single slot goes to permission). The banner `onClick` is permission-only today and must become state-aware in P7.2/P7.3.
    - **FAB disabled when no permission** (user choice; overrode criterion-1's literal "mic press launches"): the banner is the request trigger. Kept a defensive action-time `hasRecordAudioPermission()` check on the FAB — a mid-session revoke while the panel stays shown isn't caught by `onWindowShown`.
    - **Re-evaluation hook = `onWindowShown()`** (not `onStartInputView`): fires reliably when the IME window reappears after the trampoline/settings close — verified both grant-via-dialog and grant-via-system-settings clear the banner and re-enable the mic with no IME restart.
    - **Banner text got a real id:** replaced the initial `getChildAt(1)` with `@+id/model_warning_text` (user-directed scope expansion into `input_view.xml`).
    - Verified (emulator): all six manual cases pass — no-permission banner + disabled mic; banner tap → system dialog over the host app; grant → ready; plain deny → re-ask; permanent deny → OS app-info page; grant via settings → panel refreshes on return.

### 2026-07-10 — P6.2 — JNI bridge: model load from SAF + transcribe entry point
- Outcome: done
- Files changed:
    - `gradle/libs.versions.toml` + `app/build.gradle.kts` (added `kotlinx-coroutines-android` 1.11.0)
    - `app/src/main/cpp/whisper_jni.cpp` (new; JNI bridge)
    - `app/src/main/cpp/CMakeLists.txt` (`whisper_jni` target)
    - `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt` (new; Kotlin bridge)
    - `app/src/main/java/org/y20k/voxscribe/helpers/ModelHelper.kt` (added `openModelFileDescriptor()`)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (serviceScope + TEMPORARY verification hook)
- Notes:
    - **`/proc/self/fd` path failed on-device (one-retry fix): fd-loader callbacks instead.**
      MediaProvider's FUSE layer denies re-opening `/proc/self/fd/<fd>` with the app's own
      credentials for SAF-granted files, so `whisper_init_from_file_with_params` could not
      open the model. Fix = the plan's sanctioned fallback: `whisper_init_with_params` +
      `whisper_model_loader` (read/eof/close over the raw fd, `detachFd()` transfers
      ownership, whisper calls close on success *and* failure — verified in source). Side
      benefit: pipe-backed (cloud-provider) fds now work — the loader is strictly sequential.
    - **API:** `loadModel(context): Boolean` (fresh fd via `ModelHelper.openModelFileDescriptor`,
      logs load time), `transcribe(samples, language): String?` (null/"auto" → Whisper
      auto-detection, logs inference time, trims leading-space tokenizer artifact),
      `release()`. All serialized on `Dispatchers.IO.limitedParallelism(1)` (stable API
      since coroutines 1.9; verified in 1.11.0 bytecode) — never on main; `contextPtr`
      only touched on that dispatcher.
    - **Transcript crosses JNI as UTF-8 `ByteArray`, not `jstring`** — `NewStringUTF`
      expects modified UTF-8 and can abort ART on 4-byte sequences (the official example
      carries this latent bug); Kotlin decodes with `Charsets.UTF_8`.
    - **`JNI_OnLoad` routes whisper/ggml logs to logcat** via `whisper_log_set` (forwards
      to `ggml_log_set` — verified); without it native load errors go to stderr and vanish.
    - `n_threads` left at whisper's default `min(4, cores)` (set in
      `whisper_full_default_params` — verified). Coroutines dependency pulled forward from
      P5.2 (user-approved scope expansion) — P5.2 loses that sub-step.
    - **TEMPORARY hook (user-approved scope expansion): mic FAB → `loadModel` + transcribe
      2 s of silence, logs transcript — remove in P6.3** when the real push-to-talk wiring
      lands. The `serviceScope` (`SupervisorJob + Main`, cancelled in `onDestroy`) stays.
    - Verified (emulator): valid model loads (130 ms) and transcribes (1.1 s for 2 s
      silence); no-model, deleted file, stale-URI swap, and a crafted magic-valid/garbage-body
      fake all fail into the error state without crashing.

### 2026-07-10 — P6.1 — Vendor whisper.cpp and wire the native build
- Outcome: done
- Files changed:
    - `.gitmodules` + `external/whisper.cpp` (new submodule, pinned v1.9.1 = commit f049fff9)
    - `app/src/main/cpp/CMakeLists.txt` (new)
    - `app/build.gradle.kts` (externalNativeBuild + splits)
- Notes:
    - **whisper.cpp v1.9.1** (github.com/ggml-org/whisper.cpp) as git submodule at
      `external/whisper.cpp`; gitlink records the tag commit.
    - **CMakeLists** builds whisper.cpp via `add_subdirectory` with
      `BUILD_SHARED_LIBS ON` (so `libwhisper.so` + ggml `.so` land in the APK) and
      whisper tests/examples/server OFF. No JNI target yet — that's P6.2.
    - **Gradle:** `externalNativeBuild.cmake` path + `version = "3.22.1"`;
      `-DCMAKE_BUILD_TYPE=Release` argument forces a Release native build for every
      variant incl. debug (speed). ABI set = `splits.abi` include arm64-v8a + x86_64.
    - **abiFilters removed (one-retry fix):** initial `ndk.abiFilters` conflicted with
      `splits.abi` ("Conflicting configuration" error) — AGP forbids both. `splits.abi`
      include now solely governs which ABIs compile and package.
    - **ABI splits (user choice), `isUniversalApk = false` → two per-ABI APKs**, matching
      Trackbook. No versionCode offset: F-Droid and sideload accept per-ABI APKs sharing
      one versionCode (distinct codes are a *Google Play* rule, not F-Droid's — Trackbook
      proves it). Per-ABI APKs benefit direct Codeberg releases.
    - **F-Droid publishes universal, not split:** Trackbook's fdroiddata recipe patches
      build.gradle at build time (`sed … /enable true/d … universalApk false→true`), so
      F-Droid ships one universal APK. When Voxscribe hits fdroiddata, add the same
      `prebuild` sed. Universal APK will be larger (both `libwhisper.so` sets) — expected.
    - Verified (emulator): compiles + runs unchanged; `libwhisper.so` present in both
      per-ABI debug APKs (APK Analyzer).

### 2026-07-09 — Phase P4 complete
- Outcome: done
- Summary: IME shell built and verified — Voxscribe registered as a voice IME
  (`method.xml` voice subtype), full input panel via `InputViewLayoutHolder`
  (Extended FAB mic + corner icon buttons + `gone` controls + V2 seam), settings
  & return-to-keyboard buttons wired, mic-button handoff round trip verified on
  the emulator with HeliBoard. Settings gained a Setup category (enable keyboard
  + IME picker).
- Open issues carried forward: physical-device handoff (GrapheneOS + OpenBoard) +
  Android-14 switch-back quirk (manual, pre-release); input-view margins/placement
  rough (hand-tune in Android Studio, folds into P7.4); plus existing items
  (androidx.preference maintenance-mode, AGP/compileSdk-37.1 warning,
  model-recommendation names may age, SAF reboot-persistence check).

### 2026-07-09 — P4.5 — Settings shortcut: enable Voxscribe as a keyboard
- Outcome: done
- Files changed:
    - `app/src/main/res/values/strings.xml` (Setup category + two title/summary pairs)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` (Setup PreferenceCategory below Model; two actions)
- Notes:
    - **Setup category placed last, below Model** (user choice over top placement).
    - "Enable Voxscribe keyboard" → `startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))`, wrapped in `runCatching` (matches the existing ACTION_VIEW pattern).
    - "Switch to Voxscribe" → `InputMethodManager.showInputMethodPicker()` (the optional picker; included for a complete enable-then-switch flow). `getSystemService(InputMethodManager::class.java)`, null-safe.
    - Guidance lives in `strings.xml` summaries; to be kept consistent with the README setup steps in P7.4.
    - Verified (emulator): compiles; Setup category shows below Model; enable opens system keyboard settings; switch shows the IME picker.

### 2026-07-09 — P4.4 — Verify mic-button handoff from a real keyboard
- Outcome: done (emulator); physical-device check still open
- Files changed: none — the P4.1 baseline subtype flags already satisfy the round trip; no tuning needed.
- Notes:
    - **Handoff verified on the emulator with HeliBoard:** HeliBoard mic key → Voxscribe's input panel appears in place; Voxscribe's keyboard icon returns to HeliBoard. Full round trip.
    - **Final subtype flags (documented, unchanged from P4.1):** `method.xml` input-method `supportsSwitchingToNextInputMethod="true"`; subtype `imeSubtypeMode="voice"` + `isAuxiliary="true"`. These are the values that work — the P4.1 "may be tuned in P4.4" note is resolved: no change required.
    - HeliBoard uses the IME-switch handoff path (switch to a voice-subtype IME), not a system RecognitionService — so Voxscribe is reachable (Gboard, hardcoded to Google's service, will still never hand off).
    - **Still open (manual, not automatable):** same round trip on a physical GrapheneOS device with OpenBoard, plus the Android-14 switch-back quirk — carried in Open issues for the human to verify before release.

### 2026-07-09 — P4.3 — Wire settings and return-to-keyboard buttons
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (click listeners in onCreateInputView; `openSettings()` helper)
- Notes:
    - Settings icon → `openSettings()` launches `MainActivity` with `FLAG_ACTIVITY_NEW_TASK or FLAG_ACTIVITY_CLEAR_TOP` (NEW_TASK required — an IME service has no activity task of its own; CLEAR_TOP avoids stacking duplicate settings screens). IME stays functional after returning.
    - Keyboard icon → `switchToPreviousInputMethod()` (boolean result ignored); returns to the prior keyboard on the emulator round trip.
    - `InputViewLayoutHolder` unchanged — no helper needed; both actions use service/IME-only APIs, so the listeners live in the service.
    - Android-14 switch-back quirk still to be exercised on a real device in P4.4 (already in Open issues).
    - Verified (emulator): compiles; settings opens + IME still works after return; keyboard button returns to the previous keyboard.

### 2026-07-09 — P4.2 — Full input view layout + LayoutHolder
- Outcome: done
- Files changed:
    - `app/src/main/res/values/strings.xml` (added 6 input-view labels/content descriptions; removed unused `input_view_placeholder`)
    - `app/src/main/res/drawable/ic_mic_24.xml`, `ic_keyboard_24.xml`, `ic_settings_24.xml` (new; Material vector icons, theme-attr fillColor; reused existing `ic_warning_24`)
    - `app/src/main/res/layout/input_view.xml` (rewritten; full ConstraintLayout)
    - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt` (new; inflates + wires views via findViewById)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (uses the holder in onCreateInputView; inline themed-inflation moved into the holder)
- Notes:
    - **Component choices (user design input, researched against Material 1.14.0):** record = `ExtendedFloatingActionButton` (dominant, big/reachable); settings + keyboard-return = small `?attr/materialIconButtonStyle` icon buttons in the top corners (rarely used, not fat-fingered); language switcher = `MaterialButtonToggleGroup` (`singleSelection` + `selectionRequired`) — the Views implementation of a single-select "connected button group" (M3 renamed segmented buttons → connected groups; on Android the selection-tracking class is still MaterialButtonToggleGroup, which since 1.13 extends MaterialButtonGroup). No new dependency — all in the Material artifact already present.
    - **Themed inflation centralized:** the P4.1 `ContextThemeWrapper(Theme.Voxscribe)` inflation moved from the service into `InputViewLayoutHolder`; the service now returns `layoutHolder.rootView` and keeps the holder for P4.3 wiring.
    - **All controls present; several `gone`** (recording indicator + countdown → P5, language switcher → P7.1, model warning → P7.2); `tools:visibility="visible"` keeps them previewable. Empty reserved `v2_container` (`gone`) is the single V2 seam in the input view.
    - **Deferred to a later polish pass (user will hand-tune margins/placement in Android Studio):** placement is rough; panel height is a fixed 240dp, landscape tuning left to P7.4.
    - Icons follow the P3.3 convention (24dp, viewport 24, theme-attr `fillColor`); Material components also apply their own default `iconTint`.
    - Verified (emulator): compiles; panel renders on handoff — centered "Hold to talk" FAB + corner icon buttons; gone views hidden; no crash (all findViewById ids resolve).

### 2026-07-09 — P4.1 — InputMethodService skeleton with voice subtype
- Outcome: done
- Files changed:
    - `app/src/main/res/values/strings.xml` (added `ime_subtype_label`, `input_view_placeholder`)
    - `app/src/main/res/layout/input_view.xml` (new; P4.1 placeholder panel — 220dp LinearLayout + centered TextView, Material theme attrs)
    - `app/src/main/res/xml/method.xml` (new; `<input-method>` → one voice `<subtype>`; `settingsActivity` = MainActivity)
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (new; `InputMethodService`, `onCreateInputView` inflates the placeholder)
    - `app/src/main/AndroidManifest.xml` (registered `.VoiceInputService` with `BIND_INPUT_METHOD` + `android.view.InputMethod` filter + `android.view.im` meta-data)
- Notes:
    - **Theme-context fix (one retry, applied):** first handoff crashed with `InflateException` on the root LinearLayout — an IME inflates its input view against the service context (bare system theme), so the layout's Material attrs (`?attr/colorSurface`, `textAppearance*`) couldn't resolve. Fix: inflate through `ContextThemeWrapper(this, R.style.Theme_Voxscribe)`. Establishes the themed-inflation pattern P4.2's `InputViewLayoutHolder` will reuse.
    - **Subtype flags are a P4.4-tunable baseline:** `imeSubtypeMode="voice"`, `isAuxiliary="true"`, `supportsSwitchingToNextInputMethod="true"`. Auxiliary did NOT block direct selection — Voxscribe was enable-able, selectable via the IME picker, and showed the placeholder. Final values still tuned against the real round trip in P4.4.
    - **Direct Boot notice is expected:** enabling the keyboard shows the system "can't start until unlocked after reboot" note because the service isn't `directBootAware` — intentional (SAF grant, prefs, RECORD_AUDIO all unavailable pre-unlock). No change.
    - `settingsActivity` points at `.MainActivity` (neutral entry name per P2.1); service `android:label` reuses `@string/app_name`.
    - Verified (emulator): compiles; Voxscribe listed + enable-able under on-screen keyboards; switching to it on a text field shows the "Voxscribe voice input" placeholder; logcat `VoiceInputService: Creating input view.`

### 2026-07-09 — Phase P3 complete
- Outcome: done
- Summary: model selection & validation built — SAF picker with persisted URI, shared
  `ModelHelper` validity check (URI / readability / GGML magic), and an invalid-model
  banner in settings with pick-time rejection (bad picks are Toast-rejected, never saved).
- Open issues carried forward: reboot-persistence of the SAF grant (one manual check);
  model-recommendation names may age (P2.3); AGP-vs-compileSdk-37.1 harmless build warning;
  androidx.preference maintenance-mode risk.

### 2026-07-09 — P3.3 — Invalid-model warning in settings
- Outcome: done
- Files changed:
    - `app/src/main/res/layout/activity_main.xml` (new `model_warning_banner` wrapped with the fragment container under the app bar)
    - `app/src/main/res/drawable/ic_warning_24.xml` (new; Material warning vector, fillColor `?attr/colorOnErrorContainer`)
    - `app/src/main/res/values/strings.xml` (banner messages, choose-file button, `toast_model_invalid`)
    - `app/src/main/java/org/y20k/voxscribe/helpers/ModelHelper.kt` (added `checkModel(context, uri)` overload)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` (banner wiring; validate-then-Toast pick; removed temporary P3.2 onResume hook)
- Notes:
    - **Visual solution = custom Material banner (user choice over preference-row / Snackbar).** No stock Banner widget exists in Material Components for Android (issue #74 open, docs "yet to be completed", library in maintenance mode) — assembled from stock views (LinearLayout + `?attr/colorErrorContainer` + TextButton), so no custom-drawn widget. Hosted in `activity_main.xml` above the list; toolbar stays pinned above it.
    - **Scope expansion (user-approved):** `activity_main.xml`, `ModelHelper.kt`, new `ic_warning_24.xml` are outside P3.3's allowed files — taken to host the banner, keep validation single-sourced, and supply the icon (reused in P4.2/P7.2).
    - **Picker stays `*/*` — SAF can't filter by extension** and GGML `.bin` has no reliable MIME (a MIME filter risks hiding the real model). Instead a bad pick is rejected at pick time: `onModelPicked` validates the picked URI off-main via `ModelHelper.checkModel(context, uri)`; invalid → Toast + never saved (previous valid model kept), valid → `storeModel()`.
    - **Banner = single source of truth:** visible whenever the *stored* model isn't VALID, per-state message (missing / unreadable / invalid format); `onResume` re-check surfaces a behind-the-back deletion.
    - **Vector fillColor uses a theme attr** (`?attr/colorOnErrorContainer`), not hardcoded hex (user convention) — color lives in the drawable, no ImageView tint.
    - **Off-main still a raw `Thread`** (coroutines deferred to P5.2); result posted to `mainHandler`, guarded by `isAdded`; banner refs nulled in `onDestroyView`.
    - Verified: compiles; all four acceptance cases pass + pick-time Toast rejection keeps a previously-valid model.

### 2026-07-09 — P3.2 — Shared model validity check (ModelHelper)
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/helpers/ModelHelper.kt` (new; `object ModelHelper`, `ModelState` enum, `checkModel()`)
    - `app/src/main/java/org/y20k/voxscribe/Keys.kt` (added `GGML_MODEL_MAGIC = 0x67676d6c`)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` (grant-release in `onModelPicked`; temporary off-main `checkModel` log call in `onResume`)
- Notes:
    - **Threading:** `checkModel` is a plain blocking function documented "call off the main thread", not `suspend` — `kotlinx-coroutines-android` is scheduled for P5.2 and the build files are out of P3.2 scope; the acceptance criteria's "(or runs off the main thread)" allowance covers it. Becomes `suspend` when coroutines land.
    - **Magic check:** first 4 bytes read as little-endian int == `0x67676d6c` (whisper.cpp `GGML_FILE_MAGIC`, on-disk bytes `6c 6d 67 67`). Manual read-loop, not `InputStream.readNBytes` (API 33; minSdk 29). Only the classic ggml magic — whisper's own models aren't GGUF.
    - **States:** `NOT_SELECTED` (empty URI) / `UNREADABLE` (FileNotFoundException moved/deleted, SecurityException revoked grant) / `INVALID_FORMAT` (short or wrong magic) / `VALID`.
    - **Scope expansion (user-approved):** `SettingsFragment.kt` isn't in P3.2's allowed files — took it for the grant-release fix and the temporary verification hook.
    - **Grant-release:** `onModelPicked` releases the previous URI's persistable grant before taking the new one (skipped on same-URI re-pick) — closes the P3.1-deferred leak.
    - **Temporary verification hook:** `onResume` logs validity off-main via a raw `Thread`; **remove when P3.3 wires the real warning row.**
    - Verified: compiles; all four cases log correctly (VALID, NOT_SELECTED, UNREADABLE for deleted + renamed, INVALID_FORMAT for JPEG→`.bin`).

### 2026-07-09 — P3.1 — SAF model picker with persisted URI
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/Keys.kt` (added `PREF_MODEL_URI`, `PREF_MODEL_DISPLAY_NAME`)
    - `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt` (added `saveModel()`, `loadModelUri()`, `loadModelDisplayName()`)
    - `app/src/main/res/values/strings.xml` (`pref_model_file_title`, `pref_model_file_summary_none`)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` ("Model file" preference + SAF picker wiring)
- Notes:
    - **Scope expanded to `strings.xml`** (not in the plan's allowed files) to keep string externalization consistent — user-approved.
    - **Reintroduced explicit `save*` in `PreferencesHelper`:** SAF picking is imperative (Activity Result API), not routed through the preference framework, so P2.2's read-only pattern doesn't cover it.
    - **Picker MIME = `*/*`:** GGML `.bin` has no reliable MIME type; a narrower filter hides the file on some document providers. Real GGML-magic validation is P3.2.
    - **Display name** via `ContentResolver` + `OpenableColumns.DISPLAY_NAME` (no `androidx.documentfile` dependency); falls back to `lastPathSegment`.
    - `takePersistableUriPermission(FLAG_GRANT_READ_URI_PERMISSION)` wrapped in `runCatching`; launcher registered as a property per AndroidX guidance.
    - **Grant-release on re-pick deferred to P3.2** (see Open issues).
    - Verified: compiles; "No model selected" before pick; summary shows the display name after pick; persists across app restart.

### 2026-07-09 — Phase P2 complete
- Outcome: done
- Summary: settings screen built — "Speech recognition" category (mode switch + two favourite-language pickers, persisted) and "Model" category (download-guidance dialog with Hugging Face link).
- Open issues carried forward: none new; existing Open issues unchanged (androidx.preference maintenance-mode risk, AGP/compileSdk-37.1 warning).

### 2026-07-09 — P2.3 — Model info action with download guidance
- Outcome: done
- Files changed:
    - `app/src/main/res/values/strings.xml` (model category/action strings; dialog title + guidance body; HF URL; button labels)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` ("Model" category + info action; `showModelInfoDialog()` with MaterialAlertDialogBuilder + ACTION_VIEW button)
- Notes:
    - **New "Model" `PreferenceCategory`** created to host the info action; the model *picker* lands in the same category in P3.1.
    - Dialog = `MaterialAlertDialogBuilder`; positive "Open Hugging Face" → `ACTION_VIEW` on `huggingface.co/ggerganov/whisper.cpp/tree/main` (URL in strings), wrapped in `runCatching` (no crash on a browser-less device); negative "Close".
    - Guidance names base/small/tiny q5_1 files with sizes + the multilingual-only (`.en` breaks both modes) warning — all in `strings.xml`.
    - Verified: compiles; dialog shows guidance, button opens HF page, Close dismisses.

### 2026-07-09 — P2.2 — Speech-recognition mode section
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/Keys.kt` (prefs keys + defaults; editable `SUPPORTED_LANGUAGE_CODES` curated list)
    - `app/src/main/res/values/strings.xml` (category, switch title/summary, two picker titles)
    - `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt` (read accessors: auto-detect + two languages)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` (builds category programmatically; switch + two ListPreferences; enable/disable wiring; V2-room comment)
- Notes:
    - **Language list = curated ~20 (user choice), editable in `Keys.SUPPORTED_LANGUAGE_CODES`** (ISO 639-1). Display names derived at runtime via `Locale.forLanguageTag(code).displayLanguage` (auto-localizes to device language) → no language array in `strings.xml`.
    - **Mode control = `SwitchPreferenceCompat`** "Automatic language detection", default off = favourite-languages mode. Auto mode **disables** (not hides) both pickers — stable layout.
    - **Persistence via the preference framework**, writing to the same `${packageName}_preferences` file `PreferencesHelper` wraps (P1.2 choice) — no explicit `save*` methods (user-confirmed); `PreferencesHelper` gained read accessors only.
    - Pickers use `ListPreference.SimpleSummaryProvider` (summary shows current selection).
    - Programmatic build continued (no `res/xml/preferences.xml` — not in P2.2 allowed files).
    - Verified: compiles; category/switch/pickers present, defaults en/de, switch toggles enabled state, selections + mode persist across restart.

### 2026-07-09 — P2.1 — Replace the placeholder with the settings screen
- Outcome: done
- Files changed:
    - `gradle/libs.versions.toml` + `app/build.gradle.kts` (added `androidx.preference` `preference-ktx` 1.2.1)
    - `app/src/main/res/values/themes.xml` + `values-night/themes.xml` (added `preferenceTheme` = `@style/PreferenceThemeOverlay`)
    - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` (new; empty `PreferenceFragmentCompat`, programmatic `createPreferenceScreen`)
    - `app/src/main/res/layout/activity_main.xml` (overwritten; `CoordinatorLayout` + `AppBarLayout`/`MaterialToolbar` + `FragmentContainerView` hosting `SettingsFragment`)
    - `app/src/main/java/org/y20k/voxscribe/MainActivity.kt` (rewritten; hosts settings, edge-to-edge + insets)
    - deleted transient `app/src/main/res/layout/activity_settings.xml`
- Notes:
    - **Chose `androidx.preference`/`PreferenceFragmentCompat`** despite maintenance-mode status — still the only official Views settings framework, project excludes Compose, matches sibling apps. (Release page has a maintenance-mode banner; the Views settings guide still recommends it.)
    - **Naming:** kept the entry activity as `MainActivity` (user convention — neutral entry point) instead of `SettingsActivity`; it hosts `SettingsFragment` via `FragmentContainerView` `android:name`. Manifest unchanged (`.MainActivity` already the launcher).
    - **Scope expanded beyond the plan:** `themes.xml` (both) for the mandatory `preferenceTheme` (each theme redefines `Base.Theme.Voxscribe` independently → both needed, else `PreferenceFragmentCompat` crashes); toolbar → `activity_main.xml` + `MaterialToolbar`, title `@string/app_name`, no up-arrow, no `setSupportActionBar`.
    - Empty screen built programmatically; no `res/xml/preferences.xml` yet (arrives with real options in P2.2).
    - Verified: compiles and launches (Voxscribe toolbar + empty settings, no crash).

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
