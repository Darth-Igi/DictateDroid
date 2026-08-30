# WORK_PLAN — Voxscribe

<!-- Closed tasks are removed, not kept: they live in the git history of this file. -->

## F: punctuation popup on the space key

Holding the space key on the input panel opens a small popup offering `,` `.` `?` `!`,
the way a normal soft keyboard offers accents on a long-pressed letter. Sliding onto a
character highlights it; releasing commits it. Releasing without a selection does nothing —
a hold can be abandoned empty-handed. A plain tap on the key still types a space, unchanged.

### Phases

| Phase | Name | Description | Depends on |
|-------|------|-------------|------------|
| P1 | Space-key punctuation popup | An overlay row of `,` `.` `?` `!` inside the input view, hidden behind a ConstraintLayout `Group`, revealed while the space key is held, highlighted by sliding, committed on release. Releasing without a selection does nothing; a plain tap still types a space. | — |

One phase: the whole feature is 3–4 iterations, and splitting it would add gates
without adding review value.

### Notes and risks

- **Decided — overlay, not a window; hold-slide-release, not tap-then-tap.** The popup
  is a row of key views inside `input_view.xml`, shown and hidden through a
  ConstraintLayout `Group` (the `status_group` idiom). No `PopupWindow`: no window
  token, no dismissal lifecycle, and it inherits the panel's themed context, so theme
  and dynamic colours keep working. It cannot draw outside the panel — acceptable, as
  there is empty room above the key row. HeliBoard's own approach (a placer view added
  to the IME window's `android.R.id.content`, see `MainKeyboardView.java:349`) was
  rejected as disproportionate for four characters.
- **The popup will have to break the neighbouring keys' commit convention.** Space and
  backspace deliberately use `sendDownUpKeyEvents` so the editor treats them as hardware
  keys (see Decisions, 2026-08-29). `?` and `!` have no keycodes of their own — they are
  shift+slash and shift+1 — so the popup realistically needs `commitText`. Pick one
  mechanism for all four characters; do not mix.
- **Trailing space.** A transcript is committed as `commitText("$text ", 1)`, so the
  cursor usually sits after a space, and the space key adds more. Punctuation then lands
  as `hello .`. Normal keyboards swallow the preceding space. Whether Voxscribe does is
  an acceptance criterion to settle at iteration level, not an assumption.
- **The popup inherits a known layout weakness.** Its position derives from the space
  key, which is constrained only to `record_button` — itself `wrap_content` around the
  "Hold to talk" label — and not to the parent (see Open issues). A longer translated
  label or a narrow screen moves the popup with it. Noted, not in scope here.
- **A hold that commits nothing types nothing.** Decided 2026-08-29, changing the original
  "releasing without a selection still types a space": an abandoned popup should leave the text
  untouched, the way lifting off a soft keyboard's accent popup does. It also removes the only
  reason the space key needed to own its whole gesture — `View.onTouchEvent` skips `performClick()`
  once a long-click has fired, so hold-and-release is silent for free, and the click listener keeps
  handling plain taps.
- **Touch wiring has in-repo precedent.** The space key currently has only a click
  listener; hold-slide-release needs a long-click listener to open the popup plus a
  non-consuming `OnTouchListener` for the release, exactly as backspace does at
  `VoiceInputService.kt:126-136`. The record button remains the pattern to copy only if the
  gesture ever has to be owned outright (drives `isPressed` by hand, calls `performClick()`
  for accessibility).
- **Accessibility gap, accepted.** The overlay sits in the panel, so TalkBack can reach
  the keys, but a slide gesture has no TalkBack equivalent. HeliBoard carries a whole
  `PopupKeysKeyboardAccessibilityDelegate` for this; matching it is out of proportion.
  Plan content descriptions and record the gap.

### Iterations

#### Phase P1 — Space-key punctuation popup

- [x] **P1.1 — Punctuation row in the input view, hidden behind a Group**
    - Allowed files:
        - `app/src/main/res/layout/input_view.xml`
        - `app/src/main/res/drawable/popup_key_panel_background.xml` (new)
        - `app/src/main/res/values/strings.xml`
    - Acceptance criteria:
        - Four keys `,` `.` `?` `!` sit in a horizontal row above `space_bar_button`,
          styled like the existing keys (reusing `key_background.xml`) on a panel
          background that visually lifts the row off the panel.
        - The row is declared after the existing controls, so it draws on top of the
          language switcher and status band and is not clipped by them.
        - A ConstraintLayout `Group` (`punctuation_group`, following the `status_group`
          idiom) holds the row's ids and is `gone`; `tools:visibility="visible"` shows it
          in the layout preview.
        - Each key carries a content description; no hardcoded display strings outside
          `strings.xml`.
        - App compiles and the running panel is visually identical to before.

- [x] **P1.2 — Show the popup on hold, hide it on release**
    - Depends: P1.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/ui/InputViewLayoutHolder.kt`
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - Acceptance criteria:
        - The layout holder exposes the punctuation row and the four keys by id.
        - A long-press on the space key makes the row visible; `ACTION_UP` or
          `ACTION_CANCEL` hides it again.
        - A plain tap on the space key still types a space, exactly as before.
        - A hold that reveals the row types no space when released.
        - The row is hidden in `onFinishInputView` and on a theme-triggered input-view
          rebuild, so it can never be left showing.
        - Nothing is committed from the popup yet.

- [x] **P1.3 — Slide to highlight the key under the finger**
    - Depends: P1.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/res/drawable/key_background.xml` (added mid-iteration, approved: the
          ripple alone read too faint to track a sliding finger)
    - Acceptance criteria:
        - While the popup is showing, moving the finger over a key marks it as the
          selection and shows its pressed state; at most one key is highlighted at a time.
        - Moving off the row clears the selection without hiding the popup; moving back
          re-selects.
        - The space key keeps the touch for the whole gesture — the popup keys are not
          independently clickable.
        - Release from any position hides the popup and clears the highlight.

- [x] **P1.4 — Commit on release, swallowing one preceding space**
    - Depends: P1.3
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
        - `app/src/main/res/values/strings.xml` (replaced `Keys.kt`, see the last criterion)
    - Acceptance criteria:
        - Releasing over a highlighted key commits that character with `commitText` — all
          four alike, no key events (see Notes: `?` and `!` have no keycodes).
        - Exactly one space immediately before the cursor is deleted first and one is left
          after the character, so a dictated `hello ` becomes `hello. ` and the next
          dictation does not run into the mark; with no preceding space nothing is deleted,
          and a newline or an empty field is left alone.
        - Releasing with no key highlighted commits nothing and types no space, unchanged
          from P1.2.
        - The four characters are defined once, in `strings.xml` — corrected from `Keys.kt`,
          which P1.1 had already overtaken: the strings are translatable, so a second
          definition could commit a character the key does not show. The commit reads
          `selectedPunctuationKey.text`.

## G: cursor-move swipe on the input panel

A horizontal drag across the panel's free background moves the insertion point, the way
sliding along a soft keyboard's space bar does. The cursor tracks the finger continuously —
one character per fixed step of travel, in the direction of travel — and reverses when the
finger does. Vertical drags do nothing, and every existing control keeps its own gesture.

### Phases

| Phase | Name | Description | Depends on |
|-------|------|-------------|------------|
| P1 | Horizontal cursor swipe on the panel background | A horizontal drag that starts on free panel background moves the insertion point continuously — one character per fixed travel step, in the direction of travel — by sending `KEYCODE_DPAD_LEFT` / `KEYCODE_DPAD_RIGHT`. Vertical drags, taps, and every existing control are unaffected. | — |

One phase: the whole feature is one touch listener plus a tuning constant, and a second
phase would add a gate without adding review value.

### Notes and risks

- **Decided — the root's own listener, not an intercepting root.** The gesture is wired on
  `input_view_root` with a plain `setOnTouchListener`, so it only ever sees touches no child
  consumed. The alternative — subclassing `ConstraintLayout` and stealing the gesture in
  `onInterceptTouchEvent` past the touch slop — would make the whole panel swipeable but has
  to exclude `record_button` (an intercepted child gets `ACTION_CANCEL`, abandoning a
  recording mid-hold) and `space_bar_button` (its punctuation gesture *is* a horizontal
  slide). Chosen deliberately as the cheap route first; **if it disappoints on device the
  pivot replaces this listener rather than extending it.**
- **The listener must consume `ACTION_DOWN` or it never sees the moves.** `View.onTouchEvent`
  returns false for a non-clickable `ConstraintLayout`, so the `OnTouchListener` has to claim
  the gesture itself. That costs nothing today — the root is the only view on the panel with
  no gesture of its own — but it makes the root a touch target, so anything added later that
  expects touches to fall through it will collide.
- **What counts as "free background" is state-dependent.** The band is widest when
  `language_switcher` and `model_warning_view` are both `gone`; in favourite-languages mode
  the switcher takes the middle of it, and the warning banner takes the top strip when shown.
  `status_spinner` and `status_text` are `invisible` rather than `gone`, and invisible views
  do not receive touches, so that row stays free.
- **Step size is a feel value, not a derivable one.** It goes in as a named constant with a
  first guess and should be expected to change after the first build on device; AOSP-descended
  keyboards step by roughly one key width. The same holds for the slop threshold that decides
  when a drag stops being a stray touch.
- **Discoverability is zero** — no key, no label, nothing on the panel says the gesture exists.
  Whether it earns a line in the settings info text or only a changelog entry is a separate
  decision, not part of this plan.
- **Multitouch.** A recording is held on the mic with one finger; a second finger landing on
  the background would otherwise start a swipe mid-recording. The gesture is restricted to the
  primary pointer.

### Iterations

#### Phase P1 — Horizontal cursor swipe on the panel background

Haptic feedback per step (`HapticFeedbackConstants.CLOCK_TICK`, what AOSP-descended keyboards
tick on a cursor slide) was deliberately left out — not requested, and it would have crept into
P1.2. It becomes P1.4 if wanted after the first build.

- [ ] **P1.1 — A horizontal drag on the panel background moves the cursor one character**
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - Acceptance criteria:
        - `input_view_root` carries an `OnTouchListener`, wired in `onCreateInputView` beside the
          existing ones, and it consumes `ACTION_DOWN` — otherwise the moves never arrive.
        - A drag whose horizontal travel passes `ViewConfiguration.scaledTouchSlop` **and** exceeds
          its vertical travel sends one `KEYCODE_DPAD_LEFT` or `KEYCODE_DPAD_RIGHT` via
          `sendDownUpKeyEvents`, direction following the sign of the travel — the same mechanism as
          the space and backspace keys.
        - Once a gesture has fired, the remainder of it is ignored until the next `ACTION_DOWN`;
          continuous stepping is P1.2.
        - A vertical-dominant drag, or one that never passes the slop, sends nothing and changes
          nothing.
        - Every existing control behaves exactly as before — settings, keyboard, mic hold-to-talk,
          space tap and its punctuation hold, backspace tap and its word-delete hold. Their touches
          never reach the root, but confirming that on device is the point of this iteration.

- [ ] **P1.2 — Continuous stepping while the finger keeps moving**
    - Depends: P1.1
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - Acceptance criteria:
        - While a cursor drag is active, each further step of horizontal travel sends another arrow
          event, so a sustained slide walks the insertion point through the text at a steady rate.
        - The step is a named private top-level constant in `VoiceInputService.kt`, beside
          `WORD_DELETE_REPEAT_MILLIS` — that is where this file keeps its tuning values, not
          `Keys.kt` — expressed in dp and converted at use so the feel holds across densities.
        - Reversing direction mid-drag reverses the cursor from where it currently stands, with no
          dead zone wider than one step and no burst of catch-up events.
        - Travel shorter than one step is not discarded; it accumulates until a step completes. The
          anchor advances by exactly one step per event rather than snapping to the finger.
        - Verified on device against a paragraph of dictated text: the cursor tracks the finger and
          does not run away from it.

- [ ] **P1.3 — Guards and cleanup**
    - Depends: P1.2
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/VoiceInputService.kt`
    - Acceptance criteria:
        - Only the primary pointer drives the gesture: a second finger landing on the background —
          while the mic is held, or at any other time — neither starts a drag nor moves one already
          in flight.
        - `ACTION_UP` and `ACTION_CANCEL` both end the drag and clear its state, so the next
          `ACTION_DOWN` starts from a clean anchor.
        - The state is cleared in `onFinishInputView`, alongside the existing `stopWordDelete()` and
          `hidePunctuationRow()` cleanup, so leaving the panel mid-drag cannot leave it armed.
        - A rebuilt input view (theme change in settings, or a system theme switch) starts with no
          drag in progress.

## Archive

_None._
