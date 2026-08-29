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

## Archive

_None._
