# WORK_PLAN — Voxscribe

## Archive

## ✅ F: build Voxscribe V1 — offline voice-input IME (closed 2026-07-12)

Greenfield build of Voxscribe: an input method editor that records speech
push-to-talk, transcribes it on-device with a user-supplied Whisper model via
whisper.cpp, and commits the transcript to the focused text field. Only regular
screen is a settings screen; V2 ideas (post-processing, translation) get a seam
and layout space, nothing more.

### Phases

| Phase | Name | Description | Depends on |
|-------|------|-------------|------------|
| P1 | Repo scaffolding | git init, `.gitignore`, MIT `LICENSE`, `README.md`, `Keys.kt`, `PreferencesHelper`, `Application` subclass, template cleanup | — |
| P2 | Settings screen | `androidx.preference` screen replacing `MainActivity` as the only UI; speech-recognition mode section (two favourite languages vs auto-detect); model info action with concrete download guidance | P1 |
| P3 | Model selection & validation | SAF file picker, persistable URI, shared `ModelHelper` validity check (URI readable + GGML magic), invalid-model warning in settings | P2 |
| P4 | IME shell & registration | `InputMethodService`, `method.xml` with voice subtype, full input view layout (mic dominant, all controls, V2 space reserved), settings + return-to-keyboard buttons, mic-button handoff verified, settings shortcut to enable the keyboard | P2 |
| P5 | Mic permission & recording | `RECORD_AUDIO` trampoline flow + denied state; push-to-talk `AudioRecord` capture (16 kHz mono float); recording indicator + 30 s cap with countdown | P4 |
| P6 | Whisper engine & commit | Vendor whisper.cpp (git submodule), CMake/NDK wiring, thin JNI bridge, model load from SAF fd, async transcription, commit via `TranscriptProcessor` seam, model lifecycle | P3, P5 |
| P7 | Language modes & polish | Language selector visibility + wiring, auto-detect mode, invalid-model warning on the panel, edge-state sweep, styling pass | P6 |

### Notes and risks

- **Whisper backend (decided):** whisper.cpp vendored as a git submodule
  (`external/whisper.cpp`), built via CMake/NDK, with a **custom thin JNI
  bridge** — the official `whisper.android` example wrapper does not expose the
  `language` parameter, so we write our own following its pattern. Only
  non-AndroidX additions: whisper.cpp (MIT, vendored source) and
  `kotlinx-coroutines-android`.
- **ABIs (decided):** `arm64-v8a` + `x86_64` — whisper.cpp's CPU backend builds
  both; the emulator test loop is preserved. NDK + CMake enter the toolchain
  (Android Studio auto-installs). Native code must compile with
  `-DCMAKE_BUILD_TYPE=Release` even in debug builds or transcription is
  unusably slow.
- **Voice handoff is the make-or-break integration** (P4.4): IME subtype with
  `mode="voice"` + auxiliary flag is what keyboard mic buttons target
  (mechanism confirmed via FUTO Voice Input / HeliBoard / FlorisBoard; Gboard
  is hardcoded to Google's service and will never hand off). Return via
  `switchToPreviousInputMethod()` has an Android-14 quirk that partly depends
  on the calling keyboard — physical GrapheneOS/OpenBoard test is a manual
  verification point.
- **Mic permission:** an `InputMethodService` cannot request runtime
  permissions; flow runs through a transparent trampoline activity (plus the
  settings screen); the denied state must be visible and recoverable.
- **Recording cap (decided): 30 s.** Whisper processes 30-second windows
  natively; longer input needs chunking (out of scope for push-to-talk). The
  countdown indicator is therefore required. The model is loaded lazily and
  kept resident across utterances (load takes seconds).
- **V2 accommodation only:** `TranscriptProcessor` pass-through between
  transcription and `commitText`, plus a reserved container in the input view
  and structural room in settings. No V2 features are planned or built.
- **Post-V1 backend eval (backlog):** Mozilla released `transcribe.cpp`
  (~July 2026) as a whisper.cpp alternative
  (https://blog.mozilla.ai/announcing-transcribe-cpp/). Evaluate after V1 — if
  it's faster or better maintained, consider switching. Not a V1 iteration.

### Iterations

#### Phase P1 — Repo scaffolding

- [x] **P1.1 — Initialize repository and hygiene files**
    - Allowed files:
        - `.gitignore`
        - `LICENSE`
        - `README.md`
    - Acceptance criteria:
        - `git init` done on the default branch; first commit contains the
          existing template plus the three files above.
        - `LICENSE` is MIT with the author's name; `README.md` states name,
          one-paragraph description (offline voice-input IME, whisper.cpp,
          user-supplied model) and a "work in progress" status line.
        - `.gitignore` covers `.gradle/`, `build/`, `local.properties`,
          `.idea/` (template file extended, not replaced).
        - Project still compiles and runs in Android Studio (unchanged app).

- [x] **P1.2 — App foundation: Application subclass, Keys, PreferencesHelper**
    - Depends: P1.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/Voxscribe.kt`
        - `app/src/main/java/org/y20k/voxscribe/Keys.kt`
        - `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt`
        - `app/src/main/AndroidManifest.xml`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - `Voxscribe` (`Application` subclass) is registered in the manifest
          and initializes `PreferencesHelper` on launch (visible via log line).
        - `Keys.kt` exists as the single constants file; `PreferencesHelper` is
          an `object` wrapping `SharedPreferences` (no `companion object`).
        - App name string is "Voxscribe"; app compiles and launches unchanged
          otherwise.

#### Phase P2 — Settings screen

- [x] **P2.1 — Replace MainActivity with the settings screen**
    - Depends: P1.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/SettingsActivity.kt` (new; delete `MainActivity.kt`)
        - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` (new)
        - `app/src/main/AndroidManifest.xml`
        - `app/build.gradle.kts` + `gradle/libs.versions.toml` (add `androidx.preference`)
        - delete `app/src/main/res/layout/activity_main.xml`
    - Acceptance criteria:
        - Launcher icon opens `SettingsActivity` hosting a
          `PreferenceFragmentCompat` (no Navigation component — single screen).
        - Screen is empty of options but styled: stock Material, day/night
          correct, edge-to-edge insets handled.
        - `MainActivity.kt` and its layout are gone; project compiles and runs.

- [x] **P2.2 — Speech-recognition mode section**
    - Depends: P2.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt`
        - `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt`
        - `app/src/main/java/org/y20k/voxscribe/Keys.kt`
        - `app/src/main/res/values/strings.xml` (+ language list entries)
    - Acceptance criteria:
        - A "Speech recognition" category offers exactly two exclusive modes:
          *two favourite languages* and *automatic detection*; default is
          favourite languages.
        - In favourite-languages mode two language pickers (Whisper-supported
          languages, stored as ISO codes, defaults `en`/`de`) are enabled; in
          auto mode they are disabled/hidden.
        - Mode and both languages persist via `PreferencesHelper` across app
          restart.
        - Category layout leaves room for a future post-processing section
          (structure noted in a code comment, nothing user-visible).

- [x] **P2.3 — Model info action with download guidance**
    - Depends: P2.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - An info action in the model section opens a dialog with concrete
          guidance: Hugging Face repo `ggerganov/whisper.cpp`; recommended
          files `ggml-base-q5_1.bin` (~60 MB, default recommendation) and
          `ggml-small-q5_1.bin` (~190 MB, better quality); `ggml-tiny-q5_1.bin`
          (~32 MB) for weak devices; **multilingual only — `.en` variants break
          both language modes**.
        - Dialog offers a button that opens the Hugging Face page in the
          browser (plain `ACTION_VIEW`).
        - Guidance text lives in `strings.xml`, not hardcoded.

#### Phase P3 — Model selection & validation

- [x] **P3.1 — SAF model picker with persisted URI**
    - Depends: P2.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt`
        - `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt`
        - `app/src/main/java/org/y20k/voxscribe/Keys.kt`
    - Acceptance criteria:
        - A "Model file" preference launches `ACTION_OPEN_DOCUMENT`
          (`Activity Result API`), takes a persistable read permission via
          `takePersistableUriPermission`, and stores URI + display name via
          `PreferencesHelper`.
        - The preference summary shows the picked file's display name; "no
          model selected" before first pick.
        - Selection survives app restart; reboot survival flagged for one
          manual check (persistable grant).

- [x] **P3.2 — Shared model validity check (ModelHelper)**
    - Depends: P3.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/helpers/ModelHelper.kt` (new)
        - `app/src/main/java/org/y20k/voxscribe/Keys.kt`
    - Acceptance criteria:
        - `object ModelHelper` is the single source of truth for model
          validity: no URI stored / URI unreadable (moved, deleted, permission
          revoked) / wrong content (GGML magic-number check, mirroring
          whisper.cpp's loader) each yield *invalid*; a real ggml model file
          yields *valid*.
        - Check is a `suspend` function (or runs off the main thread) — it
          touches the `ContentResolver`.
        - Verified by log output for: valid model file, deleted file, renamed
          file, non-model file (e.g. a JPEG renamed to `.bin`).

- [x] **P3.3 — Invalid-model warning in settings**
    - Depends: P3.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - When `ModelHelper` reports invalid, the settings screen shows a
          clearly visible warning row/banner; tapping it opens the model file
          picker (same flow as P3.1).
        - Warning disappears (on re-entry/refresh) once a valid model is
          selected.
        - Deleting or moving the model file behind the app's back makes the
          warning appear on next settings open.

#### Phase P4 — IME shell & registration

- [x] **P4.1 — InputMethodService skeleton with voice subtype**
    - Depends: P1.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` (new)
        - `app/src/main/res/xml/method.xml` (new)
        - `app/src/main/res/layout/input_view.xml` (new, placeholder content)
        - `app/src/main/AndroidManifest.xml`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - Service declared with `android.permission.BIND_INPUT_METHOD` and the
          `android.view.InputMethod` intent filter; `method.xml` declares one
          subtype with `imeSubtypeMode="voice"` (auxiliary flag per research —
          final values may be tuned in P4.4) and points
          `settingsActivity` at `MainActivity`.
        - Voxscribe appears under system Settings → On-screen keyboard and can
          be enabled.
        - Once selected (via system IME picker), tapping a text field shows the
          placeholder input view instead of a keyboard.

- [x] **P4.2 — Full input view layout + LayoutHolder**
    - Depends: P4.1
    - Allowed files:
        - `app/src/main/res/layout/input_view.xml`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt` (new)
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/res/drawable/` (new vector icons: mic, keyboard, settings, warning)
        - `app/src/main/res/values/` (strings, colors as needed)
    - Acceptance criteria:
        - Input view (ConstraintLayout) shows: dominant centered mic button;
          recording indicator + countdown text (present, `gone`); settings
          icon; keyboard-return icon; language selector (present, `gone`);
          model-warning view (present, `gone`); an empty reserved container
          for V2 controls (commented in the XML, no visual impact).
        - `InputViewLayoutHolder` inflates the layout and wires all views via
          `findViewById` (no ViewBinding); service uses it in
          `onCreateInputView`.
        - Panel height is keyboard-like (roughly normal keyboard height) in
          portrait and landscape; content-only descriptions set on all
          interactive views.

- [x] **P4.3 — Wire settings and return-to-keyboard buttons**
    - Depends: P4.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
    - Acceptance criteria:
        - Settings icon opens `MainActivity` (`FLAG_ACTIVITY_NEW_TASK`)
          while the IME stays functional afterwards.
        - Keyboard icon calls `switchToPreviousInputMethod()`; after switching
          from another keyboard to Voxscribe and tapping it, the previous
          keyboard reappears (emulator check; Android-14 quirk noted for
          P4.4's device test).

- [x] **P4.4 — Verify mic-button handoff from a real keyboard**
    - Depends: P4.3
    - Allowed files:
        - `app/src/main/res/xml/method.xml`
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - Acceptance criteria:
        - With HeliBoard (or OpenBoard) installed on the emulator and Voxscribe
          enabled, pressing the keyboard's mic button replaces the keyboard
          with Voxscribe's input view in place, and the keyboard icon returns
          to the keyboard (round trip).
        - Subtype flags (`isAuxiliary`, `supportsSwitchingToNextInputMethod`,
          overridable flags) tuned to whatever the round trip requires; final
          values documented in the work log.
        - **Manual verification point (physical device):** same round trip on
          GrapheneOS with OpenBoard — flagged for the human, not automatable.

- [x] **P4.5 — Settings shortcut: enable Voxscribe as a keyboard**
    - Depends: P4.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - A "Setup"/"Keyboard" action in settings opens the system on-screen
          keyboard settings via `Settings.ACTION_INPUT_METHOD_SETTINGS`, so the
          user can enable Voxscribe as a keyboard.
        - Optionally offers the input-method picker
          (`InputMethodManager.showInputMethodPicker()`) to switch to Voxscribe
          after enabling.
        - Guidance text lives in `strings.xml`; consistent with the README
          setup steps (P7.4).

#### Phase P5 — Mic permission & recording

- [x] **P5.1 — RECORD_AUDIO permission flow with trampoline activity**
    - Depends: P4.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/PermissionActivity.kt` (new)
        - `app/src/main/AndroidManifest.xml`
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - `RECORD_AUDIO` declared; pressing the mic button without the
          permission launches a transparent `PermissionActivity` that shows the
          system permission dialog and finishes immediately after.
        - Granted → panel returns to ready state; denied → panel shows a
          clear denied state whose tap retries (or opens the app's system
          settings page after "don't ask again").
        - Permission state is re-evaluated every time the input view is shown
          — no stale denied state after granting via system settings.

- [x] **P5.2 — Push-to-talk audio capture**
    - Depends: P5.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/helpers/RecorderHelper.kt` (new)
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/build.gradle.kts` + `gradle/libs.versions.toml` (add `kotlinx-coroutines-android`)
    - Acceptance criteria:
        - Holding the mic button records via `AudioRecord` (16 kHz, mono,
          PCM 16-bit converted to `FloatArray` — whisper.cpp's expected input);
          releasing stops recording and hands the samples to the service.
        - Recording indicator is visible exactly while recording; releasing or
          leaving the input view stops and releases the `AudioRecord`.
        - Captured sample count matches hold duration (log check: ~16 000
          samples per second held).

- [x] **P5.3 — 30-second cap with countdown**
    - Depends: P5.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/src/main/java/org/y20k/voxscribe/Keys.kt`
    - Acceptance criteria:
        - Recording hard-stops at 30 s (`Keys` constant) and behaves exactly
          like a release (captured audio proceeds to transcription once P6
          lands).
        - Countdown showing remaining seconds is visible while recording and
          resets afterwards.
        - Releasing before the cap cancels the countdown without artifacts.

#### Phase P6 — Whisper engine & commit

- [x] **P6.1 — Vendor whisper.cpp and wire the native build**
    - Depends: P1.1
    - Allowed files:
        - `.gitmodules` + `external/whisper.cpp` (new git submodule)
        - `app/src/main/cpp/CMakeLists.txt` (new)
        - `app/build.gradle.kts`
    - Acceptance criteria:
        - whisper.cpp pinned to a release tag as submodule; `externalNativeBuild`
          builds it for `arm64-v8a` and `x86_64` only (`abiFilters`).
        - Debug builds pass `-DCMAKE_BUILD_TYPE=Release` for the native part
          (arguments documented in a comment).
        - App compiles and runs on the x86_64 emulator; APK contains
          `libwhisper`(+ JNI lib) for both ABIs (verified via APK Analyzer).

- [x] **P6.2 — JNI bridge: model load from SAF + transcribe entry point**
    - Depends: P6.1, P3.2
    - Allowed files:
        - `app/src/main/cpp/whisper_jni.cpp` (new)
        - `app/src/main/cpp/CMakeLists.txt`
        - `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt` (new)
        - `app/src/main/java/org/y20k/voxscribe/helpers/ModelHelper.kt`
    - Acceptance criteria:
        - `WhisperBridge` exposes: init from the stored SAF URI (via
          `ParcelFileDescriptor` → `/proc/self/fd/<fd>` path — no copy of the
          model file), `transcribe(samples: FloatArray, language: String?)`
          where `null`/"auto" enables Whisper's auto-detection, and release.
        - All native access serialized on a single-threaded dispatcher
          (whisper.cpp contexts are not thread-safe); never called on main.
        - Loading the picked model logs success + load time; an invalid model
          returns an error state instead of crashing.
    - Implementation note (pitfalls + safe approach):
      - whisper.cpp is plain C++ (`fopen`) and cannot consume content URIs;
        the `/proc/self/fd/<fd>` path is the standard bridge and needs no
        native changes.
      - Keep the `ParcelFileDescriptor` alive until `whisper_init_*` returns
        (hold a reference or `detachFd()`) — a GC'd/closed PFD leaves the
        `/proc` path dangling.
      - Open a *fresh* fd for the native load; do not reuse the fd from the
        P3.2 magic-number check (read position is not guaranteed to rewind).
      - Edge case: some DocumentsProviders (cloud, e.g. Drive) return a
        pipe instead of a seekable file-backed fd; re-opening a pipe via
        `/proc` fails. Local storage / Downloads — the target scenario —
        always yield seekable fds. Treat any native load failure as the
        invalid-model state (already required above), never as a crash.
      - Fallbacks if the fd path ever fails in the wild (no redesign
        needed): `whisper_init_from_buffer_with_params` (read model into
        memory via `ContentResolver`; transient double memory) or
        `whisper_init_with_params` with a `whisper_model_loader`
        (read/eof/close callbacks over the fd). Verified present in current
        whisper.cpp master.
    
- [x] **P6.3 — End-to-end transcription (log only)**
    - Depends: P6.2, P5.3
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - Releasing the mic button sends captured audio through
          `WhisperBridge`; the transcript appears in logcat (not yet in the
          field).
        - A busy/"transcribing" indicator shows during inference; mic button
          disabled meanwhile; UI stays responsive (inference off main thread).
        - Spoken test sentence on the emulator produces a recognizable
          transcript with the base or tiny model.

- [x] **P6.4 — Commit transcript through the TranscriptProcessor seam**
    - Depends: P6.3
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/TranscriptProcessor.kt` (new)
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - Acceptance criteria:
        - `TranscriptProcessor` is a pass-through step (V1: returns input
          unchanged) sitting between "transcript produced" and
          `currentInputConnection.commitText` — the single V2 insertion seam,
          documented as such in a comment.
        - Speaking into a focused field commits the transcript at the cursor;
          empty transcript commits nothing.
        - Round trip works in a third-party app's text field (not just the
          emulator's own apps).

- [x] **P6.5 — Model lifecycle: lazy load, reuse, reload on change**
    - Depends: P6.4
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt`
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - Acceptance criteria:
        - Model loads lazily on first use and stays resident across
          utterances — second utterance skips the load (log timing shows the
          difference).
        - Picking a different model file in settings causes a reload on next
          use (stored-URI comparison); native context released in the
          service's `onDestroy`.
        - A model invalidated mid-session (file deleted) fails gracefully into
          the invalid-model state instead of crashing.

#### Phase P7 — Language modes & polish

- [x] **P7.1 — Language selector wiring**
    - Depends: P6.4
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt`
    - Acceptance criteria:
        - Favourite-languages mode: selector visible on the panel, shows the
          active language (e.g. ISO code), tap toggles between the two
          favourites, choice persists across IME show/hide.
        - Auto-detect mode: selector `gone`; `transcribe` called with auto.
        - Active language is passed to `WhisperBridge.transcribe`; speaking
          German with `de` selected yields German text, English with `en`
          English text; auto mode handles both without selection (manual
          speech test).

- [x] **P7.2 — Invalid-model warning on the input view**
    - Depends: P6.5
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - When `ModelHelper` reports invalid at input-view show (or at first
          use), the panel shows the warning prominently and disables the mic
          button; tapping the warning opens settings scrolled/focused on the
          model picker.
        - Fixing the model (picking a valid file) restores the normal panel on
          next show without restarting the IME.
        - Same shared check as settings (single source of truth — no duplicated
          logic).

- [x] **P7.3 — Edge-state sweep**
    - Depends: P7.1, P7.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - Empty/whitespace transcript gives subtle feedback ("nothing
          recognized") instead of silence; nothing is committed.
        - Rotation and switching between fields mid-session keep the panel
          consistent (no stuck recording/busy state); leaving the input view
          during recording cancels cleanly.
        - Denied-permission, invalid-model, and busy states are mutually
          consistent (never two overlapping warnings; mic disabled state always
          matches).

- [x] **P7.4 — Styling pass and README update**
    - Depends: P7.3
    - Allowed files:
        - `app/src/main/res/values/themes.xml` + `app/src/main/res/values-night/themes.xml`
        - `app/src/main/res/layout/input_view.xml`
        - `README.md`
    - Acceptance criteria:
        - Input view and settings follow neutral stock Material styling, both
          day and night, consistent icon tinting; no custom-drawn widgets.
        - Reserved V2 container still present and invisible after the pass.
        - README documents setup: enable keyboard, pick model (with the P2.3
          download guidance), select voice input from the keyboard's mic
          button; License + status sections current.
    - Notes (added 2026-07-11): branding already applied manually (escapepod
      theme family: `AppTheme`, colors, theme overlays, `shape_input_view`) —
      supersedes the "neutral stock Material" criterion above; this pass now
      reconciles the branding rather than introducing styling. Also folded in:
        - Neutralize the reused status-view names — `recording_indicator`
          (Group), `busy_indicator`, `countdown_text` + holder vars +
          `VoiceInputService` refs → `status_*`; they serve both the countdown
          and the transcribing indicator.
        - Fix the `recording_indicator` Group referencing `busy_indicator`
          twice (should be `busy_indicator, countdown_text`); drop the now-unused
          `LinearLayout` import in `InputViewLayoutHolder`.
        - Control-on-surface contrast: keyboard/settings icon buttons render
          white on `colorSurface` (low contrast) — adjust control/surface colors.
      Allowed files gain:
      `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`,
      `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`.
