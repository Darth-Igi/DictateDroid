# Work Log

## Current state

Task **F — punctuation popup on the space key** is **complete** — phase P1, all four iterations done
and verified on device. Not yet closed out: by the 2026-08-29 decision below, a closed task's sections
are deleted from this file and from `.ai/WORK_PLAN.md` rather than archived. **Release 1.0.2 /
versionCode 3 is being prepared** (bumped in `app/build.gradle.kts`); it carries the punctuation popup
plus three earlier unreleased quick fixes — the launcher-icon recolour, the `method.xml` subtype fix
that made keyboards' mic keys find Voxscribe, and the space key on the input panel. The changelog is
still unwritten (see Open issues). Voxscribe has been on F-Droid since 2026-08-08.

## Open issues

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

### 2026-08-29 — Phase P1 complete
- Outcome: done
- Summary: holding the space key opens a punctuation popup; sliding highlights a key and releasing
  commits `,` `.` `?` or `!`, swallowing one preceding space and leaving one behind. Releasing with
  nothing selected types nothing.
- Open issues carried forward: the panel keys are still not constrained to the parent, and the popup
  row inherits it (it is aligned to the space key); the slide gesture has no TalkBack equivalent,
  accepted at planning time.


### 2026-08-29 — P1.4 — Commit on release, swallowing one preceding space
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - `app/src/main/res/values/strings.xml` (comment only — it replaces `Keys.kt` in the plan, below)
- Notes:
    - **The plan's last criterion was wrong and was corrected in place: the four characters live in
      `strings.xml`, not `Keys.kt`.** P1.1 had already defined them once, as translatable strings.
      `Keys.kt` constants would have been a second definition that can drift — a Greek user would see
      `;` on the key and get `?` in the field. The commit takes the character from
      `selectedPunctuationKey.text` instead, so the label and the committed character are one and the
      same. **`Keys.kt` was never touched.**
    - **A trailing space was added in a fix-up round.** The first build swallowed the preceding space
      but left none behind, so the next dictation ran into the mark (`hello.world`). The commit is now
      `commitText("${key.text} ", 1)`, the convention `commitTranscript` already follows. The panel now
      has one invariant: **swallow one space before, always leave one after.** The plan's example was
      corrected from `hello.` to `hello. `.
    - `ACTION_UP` and `ACTION_CANCEL` are separate branches; only `UP` commits. A cancelled gesture was
      taken away rather than finished — the abandoned-popup case.
    - The space test is `before[0] == ' '`, not `isWhitespace()`. That is what leaves a newline (and an
      empty field) alone.
    - `beginBatchEdit`/`endBatchEdit` wrap the delete and the insert. New to this repo: a compound edit
      should reach the editor as one.


### 2026-08-29 — P1.3 — Slide to highlight the key under the finger
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - `app/src/main/res/drawable/key_background.xml` (scope extension, see below)
- Notes:
    - **No new touch wiring was needed.** `ImageButton.onTouchEvent` consumes the `ACTION_DOWN`, so
      the space key captures the gesture and the existing non-consuming `setOnTouchListener` keeps
      receiving every `ACTION_MOVE`, including well outside the key's own bounds. Only a branch was
      added.
    - **Coordinate conversion:** the row and the space key are siblings under the root
      `ConstraintLayout`, so the touch point converts as `event.x + spaceBarButton.left - row.left`
      — and the keys are laid out in the *row's* space, so their `left`/`right` are row-relative.
      Comparing a raw `event.x` against `key.left` would be wrong by the row's offset.
    - **Hit band, both choices deliberate (y20k picked them before any code was written):**
      vertically the band runs from the row's top down to the space key's **top edge**, not the
      row's bottom, so sliding across the 8dp gap between them does not flash the selection off;
      horizontally the **nearest key by centre** wins inside the band, so the 2dp margins and the
      row's padding are not dead zones. Outside the row's width, or above it, nothing is selected.
    - The keys are cached once per input view as `punctuationKeys` (row order) rather than built per
      move — `ACTION_MOVE` is a hot path at display rate. This is the list P1.2 anticipated.
    - The popup keys are plain `TextView`s and not clickable, so the highlight is `isPressed` driven
      by hand, the way `record_button` drives its own. No hotspot is set: the fill covers the whole
      key, so a centred ripple is fine.
    - **SCOPE EXTENSION, approved mid-iteration: `key_background.xml` gained a `state_pressed`
      fill.** The criterion "shows its pressed state" was met but read too faint on device, for two
      reasons — `colorControlHighlight` is a low-alpha wash over `colorSurfaceVariant`, and a ripple
      fades in over its enter animation, so a sliding finger leaves before it peaks. A `<selector>`
      inside the ripple's content item now paints the pressed face `?attr/colorSecondaryContainer`
      with no animation. That colour is the pair of the glyphs' existing
      `colorOnSecondaryContainer`, and is defined in both themes and all four contrast overlays, so
      dynamic colours still follow. The `StateListDrawable` passes the outline through, so the key's
      elevation shadow is unchanged.
    - **The drawable is shared, so the space and backspace keys now press harder too** — chosen over
      a separate `popup_key_background.xml` (which would have meant two near-identical drawables and
      a second file in scope). It reads as an improvement on a small key; if it ever needs undoing,
      splitting the drawable is the fallback.
    - **For P1.4:** `hidePunctuationRow()` now clears the selection, so the `ACTION_UP` branch must
      read `selectedPunctuationKey` **before** calling it.


### 2026-08-29 — P1.2 — Show the popup on hold, hide it on release
- Outcome: done
- Files changed:
    - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
    - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - `.ai/WORK_PLAN.md` (behaviour change, see below)
- Notes:
    - **Behaviour changed mid-iteration, plan updated to match: a hold that commits nothing types
      nothing** (the plan previously said releasing without a selection still types a space).
      y20k's call — an abandoned popup should leave the text untouched.
    - **That change is what makes the cheap mechanism correct.** Space now uses the backspace idiom
      — `setOnLongClickListener` to show, plus a non-consuming `setOnTouchListener` watching
      `ACTION_UP`/`ACTION_CANCEL` to hide — rather than a consuming listener owning the whole
      gesture like `record_button`. Returning `true` from the long-click sets View's
      `mHasPerformedLongPress`, which makes `onTouchEvent` skip `performClick()` on release, so
      hold-and-release is silent for free and the click listener still handles plain taps.
      **Verified on device: no space on release.**
    - **The theme-rebuild criterion needs no code.** `onCreateInputView` builds a fresh
      `InputViewLayoutHolder`, so a rebuilt row inflates `gone`.
    - The long-press haptic is free — `View.performLongClick` fires `HapticFeedbackConstants.LONG_PRESS`
      when the listener returns `true`.
    - The four keys are exposed as named vals, not a `List<TextView>`, matching
      `languageButtonOne`/`languageButtonTwo`. P1.3 builds its own list for hit-testing.
    - Plan's "Touch wiring has in-repo precedent" note was corrected: it still pointed at
      `record_button` as the pattern to follow, which this iteration did not use.


### 2026-08-29 — P1.1 — Punctuation row in the input view
- Outcome: done
- Files changed:
    - `app/src/main/res/layout/input_view.xml`
    - `app/src/main/res/drawable/popup_key_panel_background.xml` (new)
    - `app/src/main/res/values/strings.xml`
- Notes:
    - **No `Group`.** The row is a `LinearLayout` carrying `popup_key_panel_background` and its own
      4dp padding, so visibility flips on the row itself and a `Group` around a single child would
      be ceremony. P1.2's criterion "exposes the group" therefore reads as "exposes the row".
    - **Consequence for P1.3:** the keys sit in the row's coordinate space, not the root's, so
      hit-testing a touch that arrives on the space key needs `row.left + key.left`.
    - **The row is left-aligned to the space key, not centred on it.** Centred, a ~176dp row against
      a 64dp key whose centre sits ~50dp from the panel's start edge clips off the left on a 360dp
      screen in English — the base case, not a long-translation edge case. The row still moves with
      the space key, so the known parent-constraint weakness is unchanged, just not amplified.
    - Keys are plain `TextView`s, not `MaterialButton`/`Button` — matches the ImageButton-over-
      MaterialButton call made for the backspace key, and P1.3 makes them non-clickable, so a button
      accessibility role would be a lie. Each carries a content description.
    - The four characters are translatable strings: `?` is `;` in Greek and `؟` in Arabic.
    - Panel radius 12dp = key radius 8dp + row padding 4dp (concentric corners). Coupled — change
      the padding and the radius has to move with it.
