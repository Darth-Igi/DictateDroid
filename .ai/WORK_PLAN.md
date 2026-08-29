# WORK_PLAN — Voxscribe

<!-- Closed tasks are removed, not kept: they live in the git history of this file. -->

## F: punctuation popup on the space key

Holding the space key on the input panel opens a small popup offering `,` `.` `?` `!`,
the way a normal soft keyboard offers accents on a long-pressed letter. Sliding onto a
character highlights it; releasing commits it. Releasing without a selection still types
a space, so the existing tap behaviour is unchanged.

### Phases

| Phase | Name | Description | Depends on |
|-------|------|-------------|------------|
| P1 | Space-key punctuation popup | An overlay row of `,` `.` `?` `!` inside the input view, hidden behind a ConstraintLayout `Group`, revealed while the space key is held, highlighted by sliding, committed on release. Releasing without a selection still types a space. | — |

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
- **Touch wiring has in-repo precedent.** The space key currently has only a click
  listener; hold-slide-release needs an `OnTouchListener` that consumes the gesture. The
  record button is the pattern to follow (drives `isPressed` by hand, calls
  `performClick()` for accessibility); backspace's hold-then-release is the precedent
  for the release path.
- **Accessibility gap, accepted.** The overlay sits in the panel, so TalkBack can reach
  the keys, but a slide gesture has no TalkBack equivalent. HeliBoard carries a whole
  `PopupKeysKeyboardAccessibilityDelegate` for this; matching it is out of proportion.
  Plan content descriptions and record the gap.

### Iterations

_Not yet planned._

## Archive

_None._
