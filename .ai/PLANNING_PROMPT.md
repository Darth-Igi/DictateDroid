# Planning Prompt — Voxscribe (Android voice-input IME)

You are a **planning AI**. Your single deliverable for this task is a **complete,
fully-formulated work plan** — every phase, broken into every iteration, with all
acceptance criteria written up front — plus the supporting project docs listed in
§9. **You do not write application code.** A separate implementation AI (and the
human, who compiles and reviews every diff himself) will build from your plan.

The app is greenfield: an empty Android Studio template already exists at
`/Users/solaris/Desktop/Codeberg/y20k/voxscribe` (Kotlin, XML/Views, AppCompat +
Material + ConstraintLayout, `namespace`/`applicationId` = `org.y20k.voxscribe`,
`minSdk 29`, `targetSdk 36`, `compileSdk 36`). Not yet a git repo. `MainActivity`
holds only stock edge-to-edge boilerplate.

---

## 1. First actions — request these approvals in ONE batch, then proceed

The human wants **minimal back-and-forth on this project** (an explicit, one-time
exception to his usual gate-everything workflow). Before doing anything else, ask
**once**, bundled together, for approval to:

1. **Run web searches / fetch documentation** — you will need current facts about
   on-device Whisper on Android, the IME + voice-subtype mechanism, NDK/ABI
   support, and where suitable model files are hosted. Do not answer these from
   memory; research them.
2. **Read these local folders** (read-only, for house-style and project context):
   - `/Users/solaris/Desktop/Codeberg/y20k/voxscribe` (the target project)
   - `/Users/solaris/Desktop/Codeberg/y20k/escapepod/.ai/` (reference `.ai/` docs)
   - `/Users/solaris/Desktop/Codeberg/y20k/stayput/.ai/PROJECT_BRIEF.md`
   - `/Users/solaris/Desktop/Codeberg/y20k/trackbook/.ai/PROJECT_BRIEF.md`
   - `/Users/solaris/Desktop/Codeberg/y20k/transistor/.ai/PROJECT_BRIEF.md`

After you have approval, work as autonomously as you can. Ask a follow-up question
**only when you are genuinely blocked** on something that changes the plan's
structure — never to confirm details you can decide yourself. See §11.

---

## 2. Read before planning

- The existing `voxscribe` project skeleton (build files, manifest, `MainActivity`).
- Escapepod's `.ai/PROJECT_BRIEF.md`, `.ai/WORK_PLAN.md`, `.ai/WORK_LOG.md` — these
  define the exact house format you must reproduce (§9, §10).
- The three other `PROJECT_BRIEF.md` files above — to absorb the author's
  conventions across apps.

---

## 3. What Voxscribe is (product summary)

Voxscribe is an **input method editor (IME)** — effectively a keyboard — that turns
speech into text using a **local Whisper model** and inserts that text directly into
whatever text field is focused. It has **no main screen**; the only regular screen
is a **settings/config screen**. The user enables Voxscribe as a keyboard in Android
system settings.

Typical flow: the user's normal keyboard (e.g. OpenBoard on GrapheneOS) has a
microphone button. Pressing it hands off to the selected voice input method. If
Voxscribe is that method, the normal keyboard is replaced by Voxscribe's **input
view** ("control panel"): the user speaks, the transcript is committed to the field,
and they can return to the normal keyboard.

Privacy-first, offline, free software — consistent with the author's other apps:
no tracking, no analytics, no proprietary dependencies, no Google Play services,
no cloud calls in V1.

---

## 4. Functional requirements

### 4.1 The IME input view (control panel)

Shown in place of the normal keyboard when Voxscribe is invoked. Elements:

- **Microphone button — push-to-talk.** Records only while held; on release,
  transcribe and commit the resulting text to the focused field. This is the
  **visually dominant, primary** control.
- **Recording indicator** — clear visual signal while audio is being captured.
- **Countdown indicator** — *if* you determine recordings should be capped (e.g.
  ~30 s, for memory/latency reasons), show remaining time. Decide whether a cap is
  warranted and justify it in the plan; if capped, the countdown is required.
- **Settings icon** — opens the settings screen (§4.2).
- **Language selector** — toggles between the **two** favourite languages defined in
  settings. **Shown only** when the user is in "favourite languages" mode; **hidden**
  in automatic-detection mode (§4.3).
- **Keyboard icon** — switches back to the previous / normal input method.
- **Model warning** — when no valid model is available (missing / moved / corrupt /
  never selected), show a warning here; tapping it must lead to the model-file
  picker. The app is unusable without a working model, so this state must be obvious.
- **Reserve layout space** for future post-processing controls — see §4.4.

### 4.2 The settings screen

The only regular screen. Neutral, stock Material / Android design — reinvent as
little as possible. Options:

- **Model location** — let the user browse for and set the location of the
  previously-downloaded Whisper model file (use the Storage Access Framework;
  persist the URI so it survives reboots).
- **Info action** (info icon) — opens instructions on where to download a suitable
  model (e.g. Hugging Face) and which variant/format/size to pick. Research and
  state concrete guidance (repo, model tier, quantisation) so the human can act on
  it without guessing.
- **Speech-recognition section** — the user picks exactly one mode:
  - **Two favourite languages** — user defines two languages; the control panel then
    shows the language selector (§4.1) to toggle between them, **or**
  - **Automatic language detection** — Whisper detects the language per utterance;
    the control-panel language selector is hidden.
- **Model warning** — same invalid-model state as §4.1, surfaced in settings too;
  tapping it opens the model-file picker.
- **Leave structural room** for a future post-processing section — see §4.4.

### 4.3 Model handling & language modes (cross-cutting)

- A single, shared notion of "current model validity" drives both warnings (§4.1,
  §4.2). Define where that check lives.
- Selecting/validating the model, persisting its URI, loading it for inference, and
  detecting an invalidated URI are core concerns — make sure iterations cover them.
- The favourite-languages vs auto-detect choice must consistently drive control-panel
  visibility.

### 4.4 Explicitly out of scope for V1 — design for it, do NOT build or spec it

The human named two **V2** ideas. **Do not plan, design, or write iterations for
them.** Only make two accommodations:

1. **Layout** — the input view and the settings screen must leave room to add these
   later without a redesign.
2. **Architecture** — since both are essentially **post-processing of the transcript**,
   keep a clean seam where a post-processing step could be inserted between
   "transcript produced" and "text committed."

The two V2 ideas (for context only): (a) AI post-processing of the transcript
(local or cloud, undecided; toggled in settings); (b) automatic translation to
another language (toggled in settings, invoked on demand from the control panel).
Note them as future work in the PROJECT_BRIEF; do not expand them.

---

## 5. Technical constraints & house style (follow exactly)

Match the author's existing apps. Verify against the `PROJECT_BRIEF.md` files you read.

- **Language:** 100% Kotlin. Code, comments, commits, and all docs in **English**.
- **UI:** XML layouts with **Views**, wired via manual `findViewById` in
  `*LayoutHolder` classes. **No Jetpack Compose. No ViewBinding/DataBinding plugin.**
- **Settings:** `androidx.preference`.
- **Persistence:** `SharedPreferences` via a `PreferencesHelper` wrapper. No database
  unless you can justify one (you almost certainly do not need one).
- **Constants:** a single `Keys.kt`.
- **Helpers:** `object FooHelper` singletons. **Do not use `companion object`.**
- **DI:** none — manual construction.
- **Async:** Kotlin coroutines.
- **UI stack:** AppCompat + Material Components + ConstraintLayout (already present).
- **Dependencies:** as **few third-party libraries as possible**. Every non-AndroidX
  dependency must be justified in the plan. No proprietary/closed-source libs, no
  Play Services, no analytics.
- **SDK:** keep `minSdk 29`; keep the template's `targetSdk`/`compileSdk` unless the
  Whisper toolchain forces a change (flag it if so).
- **Licence:** MIT. **Repo hygiene:** own git repo, README, `.gitignore`, `LICENSE`.
- **Package root:** `org.y20k.voxscribe`.

---

## 6. On-device Whisper — research directive

The engine choice is **delegated to you**, but with a baseline:

- **Presumed baseline: `whisper.cpp` with a GGML/GGUF model file, called via
  JNI/NDK.** (The human's mental model — "download a model file from Hugging Face
  and point the app at it" — matches this.) Confirm this is the best
  minimal-dependency path, or beat it with a justified alternative (e.g. LiteRT/
  TFLite, ONNX Runtime). Commit to one concrete approach in the plan — iterations
  cannot be written against an undecided backend.
- **Minimise footprint:** prefer the smallest viable native surface; avoid heavy
  ML frameworks if `whisper.cpp` suffices.
- **ABIs / platforms:** target **arm64-v8a** (real devices, incl. GrapheneOS Pixels)
  **and x86_64**. The x86_64 build matters specifically because **the human
  compiles and tests on the Android Studio emulator (typically x86_64)** — losing it
  would cripple his test loop. If supporting x86/x86_64 is genuinely impractical
  with the chosen engine, **ARM-only is acceptable** — but say so explicitly and
  note the emulator-testing cost.
- **Model format & source:** determine which model variants are appropriate
  (multilingual, quantised tiers) and where they are hosted, so the settings info
  screen (§4.2) can give concrete download guidance.
- Whatever you choose, the app must run the model **fully offline, on-device**.

---

## 7. IME-specific risks the plan MUST address explicitly

None of the author's existing apps is a keyboard, so these are new. Research each
and make sure the plan handles it (call them out in PROJECT_BRIEF "risks" and/or as
dedicated iterations):

- **IME architecture** — `InputMethodService` with a custom input view; declaring the
  service, `method.xml`, and enabling/selecting it in system settings.
- **Voice-subtype invocation** — how a standard keyboard's microphone button actually
  hands off to a voice input method (IME subtype with `mode="voice"` /
  `InputMethodManager` switching). Verify the real mechanism so pressing OpenBoard's
  mic button surfaces Voxscribe. This is the make-or-break integration point — do not
  assume; confirm from current docs.
- **Microphone permission from an IME** — `RECORD_AUDIO` is a runtime permission and
  **cannot be requested from the IME window directly**. Plan the correct flow (e.g. a
  transparent/trampoline `Activity`, or requesting it from the settings screen) and a
  graceful state when it is denied.
- **Audio capture + inference lifecycle** — where recording and Whisper inference run
  relative to the IME process (in-process vs. a bound/foreground service), model load
  time and memory, and keeping the UI responsive during transcription.
- **SAF persistable URI** — persisting read access to the user-selected model file
  across reboots, and detecting when that URI becomes invalid (moved/deleted).
- **Return-to-keyboard** — switching back to the previously selected IME cleanly.

Where a risk needs the human to test on a physical device (mic button behaviour,
GrapheneOS specifics), flag it as a manual-verification point rather than guessing.

---

## 8. Deliverables — what you write into the repo

Write these files (this is planning + scaffolding docs, **not** app code):

1. **`.ai/PROJECT_BRIEF.md`** — terse, factual target-state brief in the exact house
   format (see §9). Sections: `Summary`, `Architecture`, `Idioms`, `Key files`
   (planned target paths), `System and external APIs in use`, `Key dependencies`,
   `Build`. Add a short forward-looking note for the V2 ideas (§4.4). Because the app
   is greenfield, this describes the **intended** architecture the plan will build.
2. **`.ai/WORK_PLAN.md`** — the complete plan: all phases + **all** iterations, in the
   exact house format (§9).
3. **`.ai/WORK_LOG.md`** — blank scaffold with the required headings only (see §9);
   the implementation AI fills it in later.
4. Fold **repo hygiene into the earliest iterations** of the plan itself — i.e. plan
   iterations that create `git init`, `.gitignore`, `LICENSE` (MIT), and `README.md`.
   Do not create those files yourself now; they are the implementer's first tasks.

---

## 9. Plan format & conventions — reproduce the house style exactly

### 9.1 `WORK_PLAN.md` structure

```
# WORK_PLAN — Voxscribe

## F: <task label>

<1–3 sentence scope paragraph.>

### Phases

| Phase | Name | Description | Depends on |
|-------|------|-------------|------------|
| P1 | <name> | <one-line scope> | — |
| P2 | <name> | <one-line scope> | P1 |
| …  | …      | …               | …  |

### Notes and risks

- <≤6 bullets: cross-cutting decisions, the Whisper backend decision, the IME
  risks that shape the whole build, ARM/x86 outcome, V2 accommodations.>

### Iterations

#### Phase P1 — <name>

- [ ] **P1.1 — <one clear, testable goal>**
    - Depends: <IDs, or omit if none>
    - Allowed files:
        - `app/src/main/java/org/y20k/voxscribe/<File>.kt`
        - `<second real target path>`
    - Acceptance criteria:
        - <2–4 bullets, each a concrete, compile-and-run-observable outcome>
        - <include the happy path staying intact where relevant>

- [ ] **P1.2 — …**
    …

#### Phase P2 — <name>
    …
```

### 9.2 `WORK_LOG.md` scaffold (write exactly this shape, empty)

```
# Work Log

## Current state

<one line: "Planning complete; no iterations implemented yet. Start with P1.1.">

## Open issues

- <carry forward anything you flagged that the human must decide/verify, e.g. the
  physical-device mic-button test, or ARM-only fallback if you took it.>

## Decisions

- <YYYY-MM-DD> — <planning decisions worth keeping, esp. the Whisper backend choice
  and why, and the ABI/platform outcome.>

## History

<!--
Newest first.

### YYYY-MM-DD — <ID> — <short goal>
- Outcome: done / partial / blocked
- Files changed:
    - `path/to/file`
- Notes: decisions, issues, things to watch next time.
-->
```

### 9.3 `PROJECT_BRIEF.md` format

Terse and factual, no prose for human readers — mirror the four existing briefs.
Same section headings as §8.1. In `Key files`, list the **planned** target paths
(the code does not exist yet); mark it as target-state.

### 9.4 Iteration conventions

- **IDs:** features/refactors `P<phase>.<iter>` (e.g. `P1.1`, `P2.3`). Unique, never
  reused. Checkboxes `[ ]`.
- **Goal:** exactly one clear, testable behaviour per iteration.
- **Allowed files:** real target paths. The author's usual rule is 1–3 files; **for
  this project he accepts somewhat larger iterations** — up to ~5 files or one
  cohesive feature slice — as long as each iteration still **compiles and runs in
  Android Studio** and stays reviewable line-by-line. Prefer splitting over bloating,
  but do not fragment into trivially small steps.
- **Acceptance criteria:** 2–4 concrete bullets, verifiable by compiling and running.
- **No time/effort estimates ever.**
- **Do not** bake in refactors, renames, or new dependencies as side-quests — if one
  is needed, name it in "Notes and risks" for the human to decide.
- Note (don't plan) any bug/improvement you spot outside the task's scope.

### 9.5 Completeness override (important)

The author's normal rule is to detail only one phase's iterations at a time and not
plan ahead. **This task overrides that:** produce the **entire** plan now — every
phase, every iteration, all acceptance criteria fully written. The author knows
some iterations may need revising once implementation reveals reality; he still
wants the complete first-pass plan in one document.

---

## 10. Suggested phase progression (guidance, not binding)

Adapt freely as your research dictates — you own the final structure. A sensible
spine that covers everything above:

1. **Repo scaffolding** — git init, `.gitignore`, MIT `LICENSE`, `README.md`,
   `PROJECT_BRIEF.md`, app metadata/strings.
2. **Settings screen shell** — `androidx.preference` screen, navigation to it,
   `PreferencesHelper`, `Keys.kt`.
3. **Model selection & validation** — SAF picker, persistable URI, validity check,
   the shared "invalid model" warning surfaced in settings; info action content.
4. **IME skeleton & system registration** — `InputMethodService`, `method.xml`, input
   view layout (mic button dominant, all control-panel elements laid out, room
   reserved for V2), enable/select in system settings, return-to-keyboard.
5. **Voice-subtype invocation** — make the keyboard mic button surface Voxscribe.
6. **Audio capture & permission flow** — `RECORD_AUDIO` runtime-permission path from
   an IME, push-to-talk record/stop, recording indicator, optional countdown/cap.
7. **Whisper integration** — bundle/build the engine, load the selected model, run
   inference on captured audio off the main thread.
8. **Transcribe & commit** — insert the transcript into the focused field via the
   IME, with the post-processing seam (§4.4) in place but unused.
9. **Language modes** — favourite-languages vs auto-detect wiring; control-panel
   language selector visibility.
10. **Warnings, edge cases & polish** — invalid-model warning in the control panel,
    denied-permission and missing-model states, neutral Material styling pass.

---

## 11. How to work

- Do §1 first: one bundled approval request, then proceed autonomously.
- You **may** present the phase table (§9.1) for a single quick confirmation before
  writing all iterations — but keep it to that one checkpoint. Do not drip-feed
  questions; the author wants few interruptions on this project.
- When you hit something only the human can resolve (a live-doc fact you can't verify,
  a physical-device test, a genuine architecture fork), **stop and hand it back** as
  one focused question — don't guess at business logic or work around it with
  fabricated facts.
- Keep commentary minimal. Don't restate these requirements back; plan.
- End by writing the three files in §8 and pointing the human at `.ai/WORK_PLAN.md`
  (iteration `P1.1`) as the entry point for implementation.
