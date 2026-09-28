# PROJECT_BRIEF — Voxscribe

Reference brief for Voxscribe, read by the planning AI at the start
of every task and by the coding AI for the Build section. Keep it
terse and factual; no prose for human readers.

## Summary

Voice-input IME (keyboard) — push-to-talk speech recording, on-device Whisper
transcription via whisper.cpp/JNI with a user-supplied model file, transcript
committed to the focused text field. The only regular UI is a settings screen
(the launcher `MainActivity`). Offline, no tracking, no cloud.

## Architecture

- **Language:** 100% Kotlin (+ one C++ JNI file for the whisper bridge).
- **UI system:** XML layouts + manual `findViewById` in `ui/*LayoutHolder`
  classes. No Compose, no ViewBinding/DataBinding plugin.
- **Navigation:** none — `MainActivity` (launcher) hosts a single
  `PreferenceFragmentCompat` (`SettingsFragment`) under a `MaterialToolbar`; no
  Navigation component.
- **IME:** `VoiceInputService` (`InputMethodService`) with a custom input view
  ("control panel"); registered via `res/xml/method.xml` with one
  `mode="voice"` subtype so keyboard mic buttons can hand off to it.
- **Theming:** light / dark / follow-system + optional Material You dynamic
  colors via `AppThemeHelper`. `AppCompatDelegate` / `DynamicColors` reach only
  Activities, so the IME panel (a non-Activity window) is inflated through a
  config-wrapped, dynamic-color-aware context (`createInputViewContext`), and the
  IME window's navigation-bar icon tint is set to match the panel.
- **Native layer:** whisper.cpp vendored as git submodule
  (`external/whisper.cpp`), built by CMake (`app/src/main/cpp/CMakeLists.txt`)
  for `arm64-v8a` + `x86_64`; thin custom JNI bridge (`whisper_jni.cpp` ↔
  `WhisperBridge.kt`); native access serialized on a single-thread dispatcher
  (`Dispatchers.IO.limitedParallelism(1)`); whisper/ggml logs routed to logcat
  via `JNI_OnLoad`; transcript crosses JNI as UTF-8 bytes (`NewStringUTF`
  aborts on 4-byte UTF-8).
- **Packages:**
  - root (`org.y20k.voxscribe`) — `Voxscribe` (Application), `VoiceInputService`,
    `MainActivity`, `SettingsFragment`, `PermissionActivity` (transparent
    trampoline for `RECORD_AUDIO`), `WhisperBridge`, `TranscriptProcessor`,
    `Keys` (constants).
  - `ui/` — `InputViewLayoutHolder` (inflates + wires the input view).
  - `helpers/` — `PreferencesHelper`, `ModelHelper` (single source of truth for
    model validity), `RecorderHelper` (AudioRecord push-to-talk capture),
    `AppThemeHelper` (theme selection, dynamic colors, IME-themed context).
- **DI:** none — manual construction.
- **Async:** Kotlin coroutines.
- **Persistence:** `SharedPreferences` via `PreferencesHelper`. No database.
  Model file stays where the user put it — accessed via persisted SAF URI;
  native reads the raw fd through `whisper_model_loader` callbacks (never
  copied; `/proc/self/fd` re-open is FUSE-denied on current Android).

## Idioms

- `object FooHelper` for helpers. No `companion object` anywhere.
- Product-level constants in `Keys.kt`; UI-feel and implementation values stay file-private
  top-level constants in their only user (e.g. `WORD_DELETE_REPEAT_MILLIS`, `CURSOR_SWIPE_STEP_DP`).
- Model validity has exactly one check (`ModelHelper`), surfaced in two places
  (settings + input view).
- `TranscriptProcessor` is the V2 seam: pass-through in V1, sits between
  "transcript produced" and `commitText` — the only place post-processing or
  translation may later hook in.

## Key files

| Path | Role |
|------|------|
| `app/src/main/java/org/y20k/voxscribe/Voxscribe.kt` | `Application` subclass — init prefs |
| `app/src/main/java/org/y20k/voxscribe/Keys.kt` | Constants and preference keys |
| `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt` | `InputMethodService` — IME lifecycle, recording→transcription→commit flow, space key (tap = space, hold = punctuation popup), backspace key (tap = character, hold = word-by-word delete), cursor-move swipe on the panel background, double tap on the panel background = line break (multi-line fields only); both background gestures can be switched off in settings (default on), re-read on every panel show |
| `app/src/main/java/org/y20k/voxscribe/MainActivity.kt` | Launcher/entry activity — hosts the settings fragment under a toolbar |
| `app/src/main/java/org/y20k/voxscribe/SettingsFragment.kt` | `PreferenceFragmentCompat` — model picker, language modes, info action, theme + dynamic-colors, panel-gestures switch, setup actions, about |
| `app/src/main/java/org/y20k/voxscribe/PermissionActivity.kt` | Transparent trampoline for `RECORD_AUDIO` request from the IME |
| `app/src/main/java/org/y20k/voxscribe/WhisperBridge.kt` | Kotlin side of the JNI bridge — init/transcribe/release |
| `app/src/main/java/org/y20k/voxscribe/TranscriptProcessor.kt` | Pass-through post-processing seam (V2 hook) |
| `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt` | Inflates/wires the input view |
| `app/src/main/java/org/y20k/voxscribe/helpers/PreferencesHelper.kt` | `SharedPreferences` wrapper |
| `app/src/main/java/org/y20k/voxscribe/helpers/ModelHelper.kt` | Model URI validity (readable + GGML magic) |
| `app/src/main/java/org/y20k/voxscribe/helpers/RecorderHelper.kt` | `AudioRecord` capture, 16 kHz mono float |
| `app/src/main/java/org/y20k/voxscribe/helpers/AppThemeHelper.kt` | Theme selection + dynamic colors; themed context for the IME panel |
| `app/src/main/res/xml/method.xml` | IME declaration — voice subtype |
| `app/src/main/res/layout/input_view.xml` | Control panel layout (mic dominant, space + backspace keys, punctuation popup row, reserved V2 container) |
| `app/src/main/res/layout/activity_main.xml` | Settings screen shell — toolbar + settings-fragment container |
| `app/src/main/cpp/CMakeLists.txt` | Native build — pulls in submodule |
| `app/src/main/cpp/whisper_jni.cpp` | JNI implementation |
| `external/whisper.cpp` | Vendored whisper.cpp (git submodule, pinned to a release tag) |
| `app/build.gradle.kts` | Module config, `externalNativeBuild`, ABI splits |

## System and external APIs in use

- **InputMethodService / method.xml voice subtype** — IME registration; keyboard
  mic buttons hand off to it (verified pattern: FUTO Voice Input, HeliBoard;
  Gboard never hands off — hardcoded to Google's service). The subtype must keep
  `overridesImplicitlyEnabledSubtype="true"` — a locale-less subtype is otherwise
  missing from `getEnabledInputMethodSubtypeList()`, so
  `getShortcutInputMethodsAndSubtypes()` never returns Voxscribe and the mic key
  stays hidden. Its counterpart: `isAuxiliary` must stay **false** — an enabled
  auxiliary subtype is dropped from the input-method picker unless an IME window
  is showing, which hides Voxscribe from every switcher opened from a settings
  screen. Auxiliary is not a precondition for the shortcut lookup.
- **`switchToPreviousInputMethod()`** — return to the normal keyboard
  (Android-14 quirk depends partly on the calling keyboard).
- **Storage Access Framework** — `ACTION_OPEN_DOCUMENT` +
  `takePersistableUriPermission` for the model file; survives reboots.
- **AudioRecord** — 16 kHz mono PCM, converted to float for whisper.cpp.
- **RECORD_AUDIO runtime permission** — requested via transparent trampoline
  activity (IME windows cannot request permissions).
- **NDK / CMake / JNI** — native whisper.cpp build (only app of the author's
  with a native layer).

## Key dependencies

| Library | Purpose |
|---------|---------|
| whisper.cpp (vendored submodule, pinned tag, MIT) | On-device Whisper inference — update via submodule pin (see Build) |
| `kotlinx-coroutines-android` | Async (recording, inference off main thread) |
| `androidx.preference` | Settings screen |
| `androidx.appcompat` / `material` / `constraintlayout` / `core-ktx` / `activity-ktx` | XML UI stack (template) |

No other third-party libraries. No Play Services, no analytics, no cloud.

## Build

- **Gradle wrapper:** `./gradlew` present. Debug: `./gradlew assembleDebug`.
- **Toolchain:** AGP with built-in Kotlin — no separate Kotlin plugin (keep it
  that way). NDK + CMake required since P6.1 (Android Studio auto-installs).
- **Native build:** CMake via `externalNativeBuild`; debug builds must pass
  `-DCMAKE_BUILD_TYPE=Release` for the native part — debug-built whisper is
  unusably slow. ABIs via `splits.abi` (`arm64-v8a`, `x86_64`; x86_64 = emulator
  loop), `isUniversalApk = false` → one APK per ABI for direct releases. F-Droid
  builds one APK via the fdroiddata recipe (`org.y20k.voxscribe.yml`): `prebuild`
  disables the split and pins `abiFilters` to `arm64-v8a`+`x86_64` (a plain
  `universalApk` flip emits multiple same-`versionCode` APKs → fdroidserver
  rejects). Both seds run under `subdir: app` against `app/build.gradle.kts`
  alone, anchored on `isEnable = true` and the `versionName` line — editing
  that file can break them; nothing else in the repo is patched, foojay
  included. `scandelete` drops the unused whisper.cpp
  `examples`/`bindings`/`models` (scanner-tripping blobs). Unlike Trackbook
  (no native layer).
- **Deferred F-Droid packaging (noted, not planned):** reproducible builds
  (`Binaries` + `AllowedAPKSigningKeys` against a published universal signed
  APK; hard with the native layer — output must byte-match F-Droid's toolchain)
  and per-ABI split binaries (needs per-ABI `versionCode` offsets in
  `build.gradle.kts`, currently absent, + `VercodeOperation` + re-release).
  Both from a future version via a work plan; a green F-Droid-signed build
  comes first.
- **Locales:** curated `localeFilters` list, synced by hand with
  `res/xml/locales_config.xml`. Don't complete it.
- **SDK / versions:** SDK levels and dependency versions live in
  `app/build.gradle.kts` + `gradle/libs.versions.toml` (single source of truth,
  not duplicated here).
- **Submodule:** clone with `--recurse-submodules` (or
  `git submodule update --init`). whisper.cpp is pinned to a release-tag
  commit — Gradle/CMake build whatever the submodule checkout contains.
- **Updating whisper.cpp:** move the submodule pin, not a version number:
  `cd external/whisper.cpp && git fetch --tags && git checkout <new-tag>`,
  then `git add external/whisper.cpp` + commit in the app repo. Afterwards:
  full rebuild (C-API breaks surface as compile errors), confirm the CMake
  options in `app/src/main/cpp/CMakeLists.txt` still exist
  (`WHISPER_BUILD_*`, `BUILD_SHARED_LIBS`), and re-run a model-load +
  transcribe smoke test. Version-coupled assumptions to re-verify on larger
  bumps: GGML magic `0x67676d6c` in `Keys.kt` mirrors whisper's loader (a
  model-format change, e.g. GGUF, breaks it); whisper calls the model-loader
  `close` callback on success *and* failure (fd ownership in
  `whisper_jni.cpp`); `whisper_full_default_params` picks `n_threads`.
- **Release shrinking:** R8 on — `optimization { enable = true }` in the release
  build type. Under AGP 9.3+ that one line covers code shrinking, obfuscation and
  optimized resource shrinking *and* pulls in the default Android keep rules, so
  there is no `proguardFiles` line and no `proguard-rules.pro`. Custom rules would
  go in `app/src/main/keepRules/*.keep`; the file there is empty boilerplate and
  none are needed — the JNI bridge is one-directional (nothing in
  `whisper_jni.cpp` calls back via `FindClass`/`GetMethodID`, and classes with
  native methods are kept by default), no code reflects, and the settings screen
  is built in Kotlin rather than inflated from preference XML. Cuts the per-ABI
  APK from 17.5 to 7.3 MB (dex 10.7 → 1.18 MB), leaving the native libs as ~65%
  of it. Debug builds are untouched — obfuscation reduces the `simpleName`-derived
  logcat tags to single letters in release only. R8 breakage surfaces at runtime,
  not at build time, so a release build must be installed and exercised, not just
  compiled; `app/build/outputs/mapping/release/mapping.txt` is the evidence R8
  actually ran.
- **Signing:** none in Gradle — deliberately, so the file F-Droid builds from
  carries no signing config. Release APKs come from `tools/release.sh` (macOS
  only — Keychain): Gradle builds unsigned (clean by default, `--no-clean` to
  skip; the clean also removes `app/.cxx/`, which `gradlew clean` leaves behind
  with the CMake cache and a few stale objects, so the native rebuild is
  complete), then `zipalign -P 16` + `apksigner` sign into
  `app/build/outputs/apk/release/` as `voxscribe-app-release-<version>-<abi>.apk`
  and the unsigned intermediates are deleted. Keystore path and both passwords
  come from the macOS Keychain (service `y20k-android-keystore`, shared by all
  y20k apps), so nothing machine-specific sits in the script. **The one-time
  per-machine Keychain setup is documented in the script header** — single
  source, don't restate it here. Refuses to build unless the working tree matches
  HEAD — untracked files included, since an untracked source file would compile
  in without existing in the tag (`--allow-dirty` for test builds); the banner
  names the built commit. Signs v2 only — v1, v3 and v4 are all switched off
  explicitly, since apksigner enables v1 by default and minSdk 29 never needs
  JAR signing; leaving it on adds a MANIFEST.MF/.SF/.RSA trio the wizard-built
  releases never had. Aborts unless the certificate matches the pinned SHA-256.
  Flavors: none.

## Future work (V2 — noted, not planned)

Two ideas, both post-processing of the transcript, both hooking into
`TranscriptProcessor` and the reserved input-view container + settings room:
(a) AI post-processing of the transcript (local or cloud, undecided; settings
toggle); (b) automatic translation (settings toggle + on-demand control on the
panel). Do not build without a new work plan.
