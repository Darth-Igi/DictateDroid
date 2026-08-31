# Work Log

## Current state

**Release 1.0.2 / versionCode 3 is prepared but not published** (bumped in
`app/build.gradle.kts`). It carries four user-visible changes since 1.0.1: the punctuation
popup on the space key, the space key itself, the `method.xml` subtype fix that made
keyboards' mic keys find Voxscribe, and the launcher-icon recolour. The changelog is still
unwritten (see Open issues). Voxscribe has been on F-Droid since 2026-08-08.

Task **G — cursor-move swipe on the input panel** is **in progress**: one phase, three
iterations, all in `VoiceInputService.kt`. **P1.1 and P1.2 are done** — a swipe across the panel
background walks the cursor continuously. Next up is **P1.3** (guards and cleanup). The step size
`CURSOR_SWIPE_STEP_DP = 32f` is still under real-use testing and may yet change.

## Open issues

- **Cursor-swipe reversal has a dead zone of up to two steps:** turning the finger around just before
  a step would have fired costs ~2 × `CURSOR_SWIPE_STEP_DP` before the cursor follows. P1.2's criteria
  asked for at most one step; meeting that needs turning-point detection with its own hysteresis
  constant, which is jitter-prone done naively. Accepted deliberately — revisit only if it annoys in use.
- **Changelog owed for 1.0.2:** `metadata/en-US/changelogs/3.txt` is unwritten (plain text, max
  500 chars; `1.txt` and `2.txt` set the format — `vX.Y.Z - <codename>`, date, bullets). Four
  user-visible changes since 1.0.1: the punctuation popup on the space key, the space key itself
  (`06623e8`), the mic-key fix (`115511b`), and the launcher-icon recolour (`324e870`).
- **The punctuation popup has no TalkBack equivalent.** The keys are reachable in the panel, but the
  slide gesture that selects one is not. Accepted at planning time — HeliBoard carries a whole
  `PopupKeysKeyboardAccessibilityDelegate` for this and matching it is out of proportion.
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

- 2026-08-29 — **Closed tasks are deleted from `.ai/WORK_PLAN.md` and `.ai/WORK_LOG.md`, not
  archived — for this project's shape.** Why: git history holds them in full (`git show
  6cb39f0:.ai/WORK_PLAN.md` for the V1 task, `2679f5e:…` for the punctuation popup), while these
  files are read at the start of every session, and Voxscribe's tasks are single-phase, so a closed
  one carries no context a later phase depends on. Live state (Current state, Open issues,
  Decisions) always stays; only History and the plan Archive are emptied. **This is a local
  override:** `JOB_IMPLEMENT_ITERATION.md` §4 archives instead, which is right for multi-phase tasks
  whose later phases depend on earlier ones — leave the workbench alone. The `## Archive` heading in
  the plan file is reserved for that case, not vestigial.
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

### 2026-08-31 — Phase P1 complete

- Outcome: done
- Summary: a horizontal drag across the panel's free background walks the insertion point, one
  character per `CURSOR_SWIPE_STEP_DP` of travel, restricted to the primary pointer and cleared on
  every exit path.
- Open issues carried forward: the reversal dead zone of up to two steps (see Open issues).

### 2026-08-31 — P1.3 — Guards and cleanup

- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
- Notes:
    - **The multitouch criterion covered a real bug, not just a hypothetical one.** `event.x` reads
      pointer *index* 0, and indices shift when a finger leaves: with two fingers on the background,
      lifting the first handed the drag to the second and jumped the cursor by the gap between them.
      Fixed by capturing `event.getPointerId(0)` on `ACTION_DOWN` and reading through
      `findPointerIndex` after that — which also makes "a second finger can neither start nor steer a
      drag" fall out of the design rather than needing a guard of its own.
    - `resetCursorSwipe()` is called from three places: `ACTION_UP`/`ACTION_CANCEL`, `onFinishInputView`
      beside the existing cleanup, and `onCreateInputView` — the service outlives the input view, so a
      theme rebuild would otherwise inherit an armed drag.

### 2026-08-31 — P1.2 — Continuous stepping while the finger keeps moving

- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
- Notes:
    - **Steps are counted from the touch-down point, not from the slop crossing**, so every character
      costs the same travel — AOSP's model for a space-bar slide. The slop is now only an *arming*
      gate deciding whether the drag is a cursor swipe at all, so the first arrow needs a full step
      where P1.1 fired it at the slop. Intended: it is what the phase description always described.
    - **The horizontal-vs-vertical test runs only until the gesture commits.** Re-checking it would
      stall a curved slide mid-gesture. Looks like a missing guard; is not.
    - **The anchor advances by exactly the steps sent and never snaps to the finger** — that is what
      makes sub-step travel accumulate rather than be discarded. `(travel / stepPixels).toInt()`
      truncates toward zero, and that is what makes reversal work at all: do not "fix" it to
      `roundToInt`. Several steps within one `ACTION_MOVE` are sent as several arrows, so a fast
      slide does not fall behind the finger.
    - `CURSOR_SWIPE_STEP_DP = 32f` is a first guess — roughly the key width AOSP-descended keyboards
      step by, trimmed because this panel is narrower than a keyboard. Resolved to pixels by a
      computed property rather than a lazy val, so a density change is picked up. Still under
      real-use testing; changing it is a one-line follow-up.

### 2026-08-31 — P1.1 — A horizontal drag on the panel background moves the cursor

- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
- Notes:
    - The root's `OnTouchListener` **must return `true` on `ACTION_DOWN`** or no `ACTION_MOVE` ever
      arrives: `View.onTouchEvent` returns false for a non-clickable `ConstraintLayout`, so nothing
      else claims the gesture. This makes `input_view_root` a touch target — anything added later
      that expects touches to fall through it will collide.
    - **`status_group` stays `INVISIBLE`, deliberately — do not "widen the swipe band" by making it
      `GONE`.** Invisible views already receive no touches (`ViewGroup.canViewReceivePointerEvents`
      requires `VISIBLE`), so that row is *already* free background and `GONE` widens it by nothing.
      It would also move things: `record_button` is constrained `Top_toBottomOf="status_spinner"`
      and the root is `wrap_content`, so collapsing the band would push the mic down on record start
      and up again on release — under a held finger — and resize the IME window on every push-to-talk.
    - `touchSlop` is a lazy `ViewConfiguration.get(this).scaledTouchSlop`; P1.2's step size is the
      first real tuning constant and belongs beside `WORD_DELETE_REPEAT_MILLIS`.
    - A `ClickableViewAccessibility` lint warning on the new listener was left unsuppressed — the
      root is not a control, so there is no click to announce.
