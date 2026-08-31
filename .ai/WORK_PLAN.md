# WORK_PLAN — Voxscribe

<!-- Closed tasks are removed, not kept: they live in the git history of this file. -->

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

- [x] **P1.1 — A horizontal drag on the panel background moves the cursor one character**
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

- [x] **P1.2 — Continuous stepping while the finger keeps moving**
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

- [x] **P1.3 — Guards and cleanup**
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
