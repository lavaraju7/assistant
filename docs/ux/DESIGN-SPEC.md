# Vaagmi design system and screen specification

**Status:** the owner approved this direction on 2026-12-19, with refinements. Those refinements are part of this document. Built 2026-12-20 (PLAN.md Phase 5) and not yet seen on a device; the gaps against this text are under Known issues in PROGRESS.md.
**Visual source of truth:** [mockups/2026-12-19-redesign-mockups.pdf](mockups/2026-12-19-redesign-mockups.pdf). It is an export of the design canvas, and every value in it is a sample.
**Relationship to other documents:**
- [UX-REDESIGN.md](UX-REDESIGN.md) gives the product behaviour per screen.
- This document gives the visual system, layouts, component contracts and acceptance criteria to build against.
- Where the two disagree, this document wins on look and layout, and UX-REDESIGN.md wins on behaviour, unless this document says otherwise.
- The hard rules in [AGENTS.md](../../AGENTS.md) win over both.

Where the PDF and this text disagree, this text wins. It includes the owner's refinements, and the PDF does not yet show them (section 9).

---

## 1. Design principles

**Warm, quiet, and honest about evidence.** The user should feel encouraged to improve, not judged by a score.

1. **One primary action per screen.** It is the only filled coral button in view. Everything else is outlined, text, or a card.
2. **Measured and AI opinion never look alike.** Teal means measured from the audio. Coral outline means AI opinion. The label on screen always says which it is (hard rule 5). Colour is never the only signal.
3. **Show the learning loop.** Each screen shows where the user is in the loop: weakness, exercise, practice, measure, compare, next recommendation (section 5).
4. **Progressive disclosure.** Give one takeaway first. The detail sits behind a tap.
5. **Explain absence.** A missing value says why it is missing (not enough speech, no model, too few sessions) and what would make it appear.
6. **Quiet while recording.** Coaching during a recording is rare, small and dismissible. It never covers the controls.
7. **No verdicts about the person.** There is no wording about personality, intelligence, accent "defects" or psychology (hard rule 7). Findings are tendencies with evidence and confidence.
8. **Offline and light.**
   - No downloadable fonts, because they need the network and Play Services and so break hard rule 1.
   - No new UI library. Everything is built with Compose Material 3 and the icons already in the build.

---

## 2. Design tokens

All tokens live in `ui/theme`. Screens read them only through `MaterialTheme` and one small `VaagmiTokens` object for values Material has no slot for. No screen may contain a raw colour, radius or text size.

### 2.1 Colour: semantic roles

| Role | Meaning | Light | Dark | Material slot |
|---|---|---|---|---|
| Paper | Screen background | `#FAF7F2` | `#1A1816` | `background` |
| Card | Cards and sheets | `#FFFFFF` | `#23201D` | `surface`, `surfaceContainerLowest` |
| Rail | Navigation rail and bar | `#F4EFE7` | `#201D1A` | `surfaceContainerLow` |
| Neutral | Inset panels, tracks, segmented-control ground | `#F1ECE4` | `#2E2A26` | `surfaceContainer` |
| Border | Card borders and dividers (decorative) | `#E8E1D7` | `#3A3530` | `outlineVariant` |
| Outline | Secondary button border | `#D9D0C4` | `#4A443E` | none: `VaagmiTokens.buttonOutline` |
| Field outline | Text field and slider-track borders (must reach 3:1) | `#8C8479` | `#8A8177` | `outline` |
| Ink | Primary text | `#1F1D1B` | `#F3EEE7` | `onBackground`, `onSurface` |
| Stone | Secondary text, metadata | `#5E5850` | `#BDB4A9` | `onSurfaceVariant` |
| Coral | The primary action; the AI-opinion accent | `#B8432C` | `#F0957E` | `primary` |
| On coral | Text on a coral button | `#FFFFFF` | `#2A0E06` | `onPrimary` |
| Coral pressed | Pressed or hovered primary | `#8F3220` | `#E07A61` | none: `VaagmiTokens.primaryPressed` |
| Coral soft | AI-opinion tint, "next" panels | `#FBE6DF` | `#4A241B` | `primaryContainer` |
| On coral soft | Text on coral soft | `#8F3220` | `#FFC9BA` | `onPrimaryContainer` |
| Teal | Measured values, progress, "ready" | `#2B7570` | `#7FC7BF` | `secondary` |
| On teal | Text on teal | `#FFFFFF` | `#0E2E2B` | `onSecondary` |
| Teal soft | Measured tint, target bands | `#E0EFEC` | `#173C39` | `secondaryContainer` |
| On teal soft | Text on teal soft | `#1E5753` | `#B5E3DD` | `onSecondaryContainer` |
| Charcoal panel | The single "takeaway" panel | `#1F1D1B` | `#F3EEE7` | `inverseSurface` |
| On charcoal | Text on that panel | `#FAF7F2`, label `#F4B6A6` | `#1A1816` | `inverseOnSurface` |
| Disabled text | Disabled labels | `#8C8479` | `#7D756C` | `onSurface` at the alpha that gives this colour |

**Rules for colour use**
- **Coral is used for:** the one primary button, AI-opinion labels and outlines, and "next step" overlines. It is not used for errors.
- **Errors** keep the existing `StatusPalette.bad`, always beside an icon and words.
- **Teal is used for:** measured values, target bands, progress bars, and "ready" status dots. A teal number is a measurement.
- **Text on a soft tint** uses the matching "on soft" colour, never the full coral or teal. Coral on coral soft is 4.51:1 and teal on teal soft is 4.57:1. Both pass, but too narrowly to survive a small change.
- **Light is the default; dark is a choice.** The approved mockups are light, so `ThemeChoice.DEFAULT` is `LIGHT` (decision 127) and a person who has not chosen gets the warm light theme even on a device set to dark. Settings, Appearance offers Light, Dark and Same as device. The dark values above are new and keep the same roles; dark mockups are a section 9 item. The status and navigation bar icons follow the app's theme, not the device's.

### 2.2 Contrast (verified)

I computed these with the WCAG 2.x relative-luminance formula, the same one `ContrastTest` uses. Text must reach 4.5:1. Field outlines and meaningful graphics must reach 3:1 (WCAG 1.4.11). Disabled text is exempt from WCAG, but we hold it to 3:1 anyway.

| Pair (light) | Ratio | | Pair (dark) | Ratio |
|---|---|---|---|---|
| Ink on Paper | 15.72 | | Ink on Paper | 15.34 |
| Ink on Card | 16.80 | | Ink on Card | 14.04 |
| Ink on Neutral | 14.29 | | Ink on Neutral | 12.33 |
| Stone on Paper | 6.58 | | Stone on Paper | 8.65 |
| Stone on Card | 7.03 | | Stone on Card | 7.92 |
| Stone on Neutral | 5.98 | | Stone on Neutral | 6.96 |
| Stone on Rail | 6.14 | | Stone on Coral soft | 6.58 |
| Stone on Coral soft | 5.85 | | Stone on Teal soft | 5.89 |
| Stone on Teal soft | 5.93 | | On coral on Coral | 7.99 |
| White on Coral | 5.42 | | On coral on Coral pressed | 6.12 |
| White on Coral pressed | 7.94 | | Coral on Card | 7.18 |
| White on Teal | 5.41 | | Coral on Paper | 7.84 |
| Coral on Card | 5.42 | | On coral soft on Coral soft | 9.18 |
| Coral on Paper | 5.07 | | Teal on Card | 8.35 |
| On coral soft on Coral soft | 6.61 | | Teal on Paper | 9.13 |
| Teal on Card | 5.41 | | On teal soft on Teal soft | 8.61 |
| Teal on Paper | 5.06 | | Disabled on Card | 3.58 |
| On teal soft on Teal soft | 6.97 | | Field outline on Card (UI) | 4.23 |
| On charcoal (paper) on Charcoal | 15.72 | | Teal marker on Neutral track (UI) | 7.34 |
| Label `#F4B6A6` on Charcoal | 9.67 | | | |
| Disabled on Card | 3.69 | | | |
| Disabled on Paper | 3.45 | | | |
| Field outline on Card (UI) | 3.69 | | | |
| Teal marker on Neutral track (UI) | 4.60 | | | |

More dark pairs: On teal on Teal 7.49; Stone on Rail 8.20; Ink on Rail 14.53; On charcoal (`#1A1816`) on the inverse panel (`#F3EEE7`) 15.34.

- The card border (`#E8E1D7` on Paper, 1.21:1) is decorative on purpose. A card is identified by its content, never by its border alone.
- The secondary-button outline is decorative too, because the button's label identifies it.
- **Acceptance:** `ContrastTest` gains every pair in this table for both themes. The phase-1 theme change is not done until it passes.

### 2.3 Typography

**Fonts**
- **Headings:** Plus Jakarta Sans, bundled in `res/font` in two static weights (SemiBold 600, Bold 700), Latin subset.
- **Body:** the system sans (`FontFamily.Default`, Roboto on most devices). It costs nothing in app size and follows the user's system font settings.
- **Inter, as used in the mockups:** not bundled. Inter and Roboto are close enough at body sizes that the extra ~300 KB is not justified.
- **Licence:** OFL 1.1 for Plus Jakarta Sans. The licence file ships in `res/raw` and is listed in Settings > About.
- **Size budget:** 200 KB for all bundled font files. Check the release APK size before and after, and record it in PROGRESS.md.

**Type scale.** Sizes are in sp so they follow font scaling. Line heights are fixed so layouts are predictable.

| Token | Use | Font | Size / line | Weight | Material slot |
|---|---|---|---|---|---|
| `display` | Screen title (expanded, medium) | Jakarta | 32 / 40 | 700 | `headlineLarge` |
| `displayCompact` | Screen title (compact) | Jakarta | 26 / 34 | 700 | `headlineMedium` |
| `takeaway` | The one-thing-to-take-away sentence; Home recommendation title | Jakarta | 24 / 32 | 700 | `headlineSmall` |
| `cardTitle` | Card titles | Jakarta | 20 / 28 | 700 | `titleLarge` |
| `sectionTitle` | Section headings in a screen | Jakarta | 18 / 26 | 700 | `titleMedium` |
| `itemTitle` | List-item and exercise titles | System | 16 / 24 | 600 | `titleSmall` |
| `body` | Body text | System | 15 / 22 | 400 | `bodyLarge` |
| `bodySmall` | Descriptions, notes | System | 14 / 20 | 400 | `bodyMedium` |
| `label` | Buttons, chips, metadata | System | 14 / 20 | 600 | `labelLarge` |
| `caption` | Axis labels, footnotes | System | 13 / 18 | 400 | `bodySmall` |
| `overline` | "YOUR NEXT STEP", "MEASURED" | System | 12 / 16, +0.08 em, all caps | 600 | `labelSmall` |
| `metric` | Large measured numbers | Jakarta | 28 / 34, tabular figures | 700 | none: `VaagmiTokens.metric` |

**Typography rules**
- Body text never goes below 13 sp.
- Overlines are at most three words.
- Numbers that change between attempts use tabular figures, so they don't jump around.

### 2.4 Spacing, size and shape

| Token | Value |
|---|---|
| Spacing scale | 4, 8, 12, 16, 20, 24, 32, 40, 48 dp |
| Screen padding | expanded 40 dp horizontal, 28 dp top; medium 24 / 20 dp; compact 16 / 16 dp |
| Gap between cards | expanded 20 dp; medium and compact 16 dp |
| Card padding | expanded 24 dp; compact 16 dp |
| Corner radius | card 20 dp; inner panel and button 12 dp; chip and pill: fully round; small tag 8 dp |
| Borders | card 1 dp Border; secondary button 1 dp Outline; text field 1 dp Field outline, 2 dp Coral when focused |
| Elevation | flat. Cards use a border, not a shadow. Only the selected segment of a segmented control and floating sheets get a shadow, of at most 2 dp. |
| Button height | primary and secondary 48 dp; compact-row button 40 dp; minimum touch target 48 × 48 dp everywhere |
| Icon size | navigation 24 dp; inline 20 dp; small 16 dp. Outlined style only (`Icons.Outlined.*`), already in the build. |
| Header | top app bar 56 dp, flat, Paper background, 1 dp Border below only on scrolled content screens |
| Navigation rail | 96 dp wide, Rail background, 1 dp Border on the right edge, selected item in a 56 × 32 dp Coral soft pill |
| Bottom bar | 72 dp tall, Rail background, same pill |
| Status dot | 8 dp |
| Progress track | 6 dp (task steps), 8 dp (target band); markers 4 × 16 dp |

### 2.5 Breakpoints

These follow Material window size classes on width. The code already has `NavigationLayout.RAIL_MIN_WIDTH_DP = 600`.

| Class | Width | Navigation | Layout |
|---|---|---|---|
| Compact | < 600 dp | Bottom bar | One column; cards stacked; secondary detail collapsed |
| Medium | 600–839 dp | Rail | One column, max width 720 dp, or two columns where the screen spec allows |
| Expanded | ≥ 840 dp | Rail | Two columns (main about 60–65%, side about 35–40%); max content width 1200 dp, centred |

Height matters on one screen only. Recording in a landscape phone (height < 480 dp) hides the side panel and places the controls on the right.

### 2.6 Motion

- Duration is 150–250 ms, with standard easing. Nothing loops except the live waveform and the transcribing indicator.
- When the system setting turns animation off (`Settings.Global.ANIMATOR_DURATION_SCALE` = 0), waveform movement becomes a static level bar.

---

## 3. Navigation

### 3.1 Destinations

Four top-level destinations, plus a profile and settings control. This keeps the four tabs of decision 28 and renames and regroups them.

| Destination | Icon (outlined) | Holds (current routes) |
|---|---|---|
| **Home** | `Home` | `home`, with links to `plan` and `recommendations` |
| **Learn** | `MenuBook` | `knowledge` (library and document detail), `packs` (coaching packs), communication techniques |
| **Practice** | `Mic` | `practice_hub`, `practice` (recording), `chat` (AI conversation), `baseline`, `stories`, `story/{id}`, drills, `history`, `recordings`, `replay`, `analytics` |
| **Improve** | `TrendingUp` | `progress`, `area_progress/{area}`, `how_it_is_going`, `communication_profile`, `lens`, `learning_priorities` |

- **Profile and settings.**
  - Rail: the bottom slot holds the user's initial in a 40 dp circle and opens a menu with Profile, Settings and Models.
  - Bottom bar: the same control sits at the right end of each top-level screen's header. It is not a fifth tab.
- **Rail order:** Home, Learn, Practice, Improve, as in the mockups.
- **Feedback** (`evaluation`) is reached from a recording or from history. It belongs to Practice, so the Practice tab stays selected.
- **Back.** A back arrow appears only on screens below a destination. It is never a destination icon (UX-REDESIGN.md section 2).
- **Tabs keep their own back stacks.** Re-selecting the current tab returns to its root.

### 3.2 Acceptance

- The four tabs and the profile control are reachable at every size. The rail shows at 600 dp and wider, the bottom bar below that, and rotating keeps the current screen and its state.
- TalkBack reads each tab as "Home, tab, 1 of 4, selected" or similar. The profile control reads "Profile and settings".
- `TOP_LEVEL` in `AppNavHost` lists the four routes in the order above. A unit test pins the mapping from a route to its tab, so for example `evaluation` maps to Practice.

---

## 4. Component contracts

Each component sits in `ui/components`, takes plain UI models, and has no business logic. Each has a preview for light, dark, and 200% font scale. "Tests" lists what a JVM or Compose test pins.

| Component | Signature (sketch) | States | Contract |
|---|---|---|---|
| `VCard` | `VCard(modifier, tint: CardTint = Plain, content)` | Plain, Coral soft, Teal soft, Charcoal | 20 dp radius, 1 dp border (Plain only), padding from tokens. No elevation. |
| `PrimaryButton` | `PrimaryButton(text, onClick, icon?, enabled)` | enabled, pressed, disabled, busy | Filled coral, 48 dp. At most one in view per screen; screen tests assert it. Busy shows a spinner and keeps its width. |
| `SecondaryButton` | `SecondaryButton(text, onClick, icon?)` | enabled, pressed, disabled | Outlined, card background, Ink label. |
| `EvidenceLabel` | `EvidenceLabel(kind: Evidence, detail: String?)` | `Measured(confidence)`, `AiOpinion`, `NotEnough(reason)` | Measured: teal-soft pill, "From the audio · high confidence". AiOpinion: coral 1 dp outline pill, "On this device · can be wrong". NotEnough: neutral pill with its reason. Every number on screen sits under one of these (hard rule 5). |
| `MetricRow` | `MetricRow(name, value, target: ClosedRange?, previous: Value?, change: Change?, onExplain?)` | in target, outside target, no target, unavailable | Name and value on one line. Target band in teal soft with a teal marker. `ChangeIndicator` beside the value. Unavailable shows the reason instead of a value. |
| `ChangeIndicator` | `ChangeIndicator(change: Change)` | `Better(delta)`, `Worse(delta)`, `Same`, `NotComparable(reason)` | An arrow icon plus words ("down 21 from last time · better"), never colour alone. "Better" is decided by the domain against the user's target, not by sign; for pace, lower is better only above the target. NotComparable says why, for example "different room noise" or "under 20 s of speech". |
| `VButton`, `VOutlinedButton` | `VButton(onClick, modifier, enabled, shape, colors) { … }` | filled, outlined | The one definition of button radius (12 dp), minimum height (48 dp) and colours. `PrimaryButton` and `SecondaryButton` are built on them. A screen uses these for dialog actions or a destructive button; it never calls Material's `Button` (guarded by `DesignSystemGuardTest`, decision 136) |
| `KindTag` | `KindTag(kind: PracticeKind)` | `Recommended`, `RevisionDue(days)`, `Optional`, `Baseline` | An overline tag on exercise cards. Recommended and Baseline in coral, Revision due in teal-dark text on teal soft, Optional in Stone. Sourced from `ActivityStatus.DUE_FOR_REVISION`, `RecommendationReason` and the plan. |
| `ModelStatusChip` | `ModelStatusChip(speech: Ready/Missing, ai: Ready/Missing/Loading, onSetUp)` | all ready, AI missing, speech missing | One compact pill in the header: dots plus at most six words and a "Set up" link. Expands to a sheet on tap. |
| `TaskSteps` | `TaskSteps(steps: List<Step>, current: Int)` | done, current, to do | Segmented 6 dp bars with labels. Done in teal, current in coral, to do in neutral. Reads as "Task 3 of 5, Tell a story". |
| `InsightCard` | `InsightCard(evidence, title, body, action?)` | measured insight, AI insight | Teal-soft card for measured insights, coral-soft card for AI insights, each with its `EvidenceLabel`. |
| `EmptyState` | `EmptyState(title, body, whatYouWillSee: List<String>, action)` | — | Says what will appear, what produces it, and has one action. No illustrations bigger than 64 dp. |
| `ExpandableSection` | `ExpandableSection(title, summary, expanded, onToggle, content)` | collapsed, expanded | A 48 dp header row with a chevron. State survives rotation. |
| `PeriodSelector` | `PeriodSelector(selected: Period, onSelect)` | 7 days, 30 days, All time | Segmented control on Neutral; the selected segment is Card with a 1 dp shadow. Announced as radio buttons. |
| `TrendChart` | `TrendChart(points, target, unit, summary: String)` | data, too few points (< 3) | Canvas drawing: line in teal, target band in teal soft, three y labels. The `summary` sentence is its accessibility text (the existing `ChartSummary`). With too few points it shows the points and the line "3 recordings are needed for a trend". |
| `TranscriptQuote` | `TranscriptQuote(text, tint, onOpen: (offset) -> Unit)` | measured highlight, AI highlight | An inline highlighted quote. A tap opens the transcript scrolled to the quote with the quote highlighted. A clickable role and label "Show in transcript". |
| `RecordingControls` | `RecordingControls(state: RecState, onRecord, onPause, onResume, onStop, onDiscard)` | idle, recording, paused, stopping, stopped | See section 6.3. Record and stop is 72 dp, coral; pause is 56 dp, outlined. The state is shown by a label and icon as well as colour. |
| `Waveform` | `Waveform(levels: State<FloatArray>, state: RecState)` | live, paused, stopped | Live: moving bars in Ink at 70%. Paused: frozen bars at 30% with a "Paused" label over them. Stopped: hidden, replaced by the duration. Reads levels from the frame-rate state flow (decision 79). |
| `MicActivityDot` | `MicActivityDot(active: Boolean)` | active, silent | An 8 dp teal dot beside the timer that pulses with input level; static when animations are off. Label "Microphone is listening". |
| `CoachNudge` | `CoachNudge(text, onDismiss)` | shown, hidden | One line, body-small, Stone, on Neutral, at the top of the recording area, never over the controls. Auto-hides after 6 s. No more than one per 30 s (the live-coach rules already enforce this). |
| `SectionHeader` | `SectionHeader(title, trailing?)` | — | sectionTitle style plus an optional Stone trailing note. |

**Shared UI models** sit next to the components, not in the domain:
- `Evidence`, `Change`, `PracticeKind` and `RecState`.
- ViewModels map domain types to them. `MetricConfidence` maps to `Evidence.Measured`, and `ActivityStatus` plus `RecommendationReason` map to `PracticeKind`.

---

## 5. The learning loop on every screen

**Weakness** (Speaking too quickly) → **Exercise** (Slow down the turn) → **Practise** (record) → **Measure** (pace, fillers; AI review) → **Compare** (against the last attempt and the target) → **Next recommendation** (keep, change, or move on).

| Screen | What it shows of the loop |
|---|---|
| Home | Weekly objective (weakness) → today's exercise, explicitly "towards this week's objective" → a done-today state naming what comes next |
| Practice | Why each exercise is offered (`KindTag` and the reason line) |
| Recording | The exercise's focus, in one line under the prompt |
| Feedback | Measured result against the target, change from the last attempt, the one takeaway, and "Practise again" or "Next: …" |
| Progress | The biggest current improvement area first, then trends, then how scoring works |
| Plan | The weekly objective, its exercises, and the four-week measure (U6e). The screen opens with the weekly objective (open weaknesses and targets from the baseline) and a "How your plan has changed" summary. Each day shows its completion (today: practised of planned; later days: planned). Each exercise has a kind tag and a "Why:" line. Practice sits under "Regular practice"; baseline tasks are not in the plan (decision 134) |

**Acceptance:** from any finished recording, the user can see in two taps or fewer which weakness it served and what the app suggests next.

---

## 6. Screen specifications

Each screen lists its states, its expanded (tablet) and compact (phone) layout, and its acceptance criteria. "Current" names today's code.

### 6.1 Home (current: `feature/home`)

**States**
- **A. Baseline not finished:** the starting point is the main action.
- **B. Plan running:** today's recommendation is the main action.
- **C. Today's recommendation done:** a quiet completion, then a suggested next step.
- Also: first launch with no models, which shows the setup line in `ModelStatusChip`, and loading.

**Expanded layout**
- Header: greeting at `display` size on the left; `ModelStatusChip` on the right.
- Main column, about 62%:
  - **State A.** Starting-point card:
    - "YOUR NEXT STEP" overline, `takeaway` title, "2 of 5 · about 9 minutes left".
    - `TaskSteps`, the primary "Record task 3 · 90 s" button, and a note that recorded tasks are kept.
    - Early measurements line under an `EvidenceLabel` of "Early measurements · incomplete".
  - **State B.** The weekly objective and today's recommendation are one card, not two:
    - The top strip is the weekly objective: overline "THIS WEEK", the objective, and a "3 of 5 sessions" step bar.
    - Below it, today's exercise, joined visually by a 2 dp coral rule on the left and the words "Today, towards this week's goal".
    - Then the reason line (teal soft, measured evidence) and the actions: primary "Start · 6 min", secondary "Something else", text button "Not today".
  - **State C.** The card shrinks to a completion row: a check icon, "Done for today: Slow down the turn", and the measured result with its `ChangeIndicator`. Then one suggestion, which depends on the plan:
    - "Optional: replay your take", or
    - "Tomorrow: End on the point", or
    - "Revision due: Explain in 60 s".
    - The suggestion is a secondary button or a card. There is no second primary button.
- Side column, about 38%: learning progress.
  - Visually quieter than the main card: plain card, no tint, `sectionTitle` heading, at most four rows.
  - Before the baseline: "Unlocks after the baseline" with the four areas.
  - After: one measured row and one AI row, each with its label.
- Below both columns: "Upcoming practice", at most three cards with `KindTag`. Before the first baseline is done nothing is ranked, so the heading reads "Optional before your baseline" and every card is tagged OPTIONAL (`HomeStages.kindOf`).
- Then a "Personalised learning" group holding the repeat-baseline link when due and the story bank, so the story bank is not a loose row at the foot of the page.
- Before the baseline the learning progress panel is about the baseline itself: tasks recorded, a bar, minutes left, and what finishing it unlocks. The starting-point card shows "0 of 5 · about 15 minutes left" as a title-sized line.

**Compact layout**
- The header greeting is `displayCompact`; the chip drops to its dots plus "Set up" and opens the sheet.
- The main card comes first and full width, with the primary button pinned to the bottom of the card. It is not floating.
- Learning progress becomes an `ExpandableSection`, collapsed, with a one-line summary.
- Upcoming practice is a horizontal row of cards, 280 dp wide, scrolling sideways.

**Acceptance**
- Exactly one primary button in every state. A Compose test counts it.
- State B shows the weekly objective and today's exercise in the same card, and the words linking them.
- After completing today's item, Home shows state C on return without a restart. Its suggestion comes from the plan, not a fixed string.
- Learning progress never uses the coral fill or the `takeaway` size.
- At 200% font scale on a 360 dp phone nothing is clipped, and the primary button is reachable without horizontal scroll.

### 6.2 Practice (current: `feature/practicehub`)

**Groups**
- **Start practising:** speaking practice, AI conversation.
- **Personalised learning:** baseline, recommended drills, story bank.
- **Your history:** session history.

**Changes from the mockup**
- Every exercise card carries a `KindTag`: RECOMMENDED, REVISION DUE · 3 days, OPTIONAL, or BASELINE · NEXT.
- The drills list sorts recommended items first, then revision due, then optional. This is the same order `ActivityRanker` already produces.
- A card with an unavailable model shows why ("Needs the AI model") and a "Set up" link instead of starting and failing.

**Expanded layout:** two cards across for Start practising (the mode that can start first), then Personalised learning on a tinted panel: three drill cards in one row with "See all drills" beside their title, then Baseline, Story Bank and the lens as equal cards in one row; one full-width row for history.

**Drills (decision 129):** at most three, ones that can start first. A recommended drill has a coral rule on its left edge, a revision-due one a teal rule, an optional one none, and each shows its reason. A mode or drill that needs a model is muted and says so in one short line; the header chip is the one persistent model status.

**Compact layout:** one column. The Personalised learning panel becomes a list. Tags stay visible, and the descriptions are clamped to two lines.

**Acceptance**
- Every exercise shown anywhere in Practice has exactly one `KindTag`, derived from the domain. There are no hard-coded tags.
- An exercise due for revision shows the number of days overdue.
- Starting an exercise whose model is missing leads to setup, never to a dead end.

### 6.3 Recording (current: `feature/practice`)

**Order:** prompt and focus → timer and mic indicator → waveform → controls. Live coaching is quieter than the controls.

**States and how each is shown**

| State | Timer | Waveform | Main control | Label |
|---|---|---|---|---|
| Ready | 0:00 / limit | flat line | Record (coral, mic icon) | "Ready" |
| Recording | counting, Ink | live bars | Stop (coral, square icon) and Pause (outlined) | "Recording" with `MicActivityDot` |
| Paused | frozen, Stone, blinking off when animations are on | frozen at 30%, "Paused" over it | Resume (coral, mic icon) and Stop (outlined) | "Paused, not recording" |
| Stopping | frozen | frozen | spinner in place of Stop | "Saving…" |
| Stopped | the final length | hidden | none; moves to processing and feedback | "Saved" |

Paused and stopped never look alike. Paused keeps the waveform and offers Resume. Stopped leaves the screen.

**Expanded layout**
- Main area, about 65%: prompt, timer, waveform, controls.
- Side panel, about 35%: "What happens next", which explains measured results now and an optional AI review after.
- **Focus mode.** A "Focus mode" toggle in the header hides the side panel and coaching nudges. It is off by default and remembered per user in `ProfilePreferences`.

**Compact layout**
- Portrait: the prompt is collapsible to one line once recording starts. Controls sit at the bottom within 72 dp of the edge so a thumb reaches them, with the main control centred.
- The side-panel text is behind an "i" button.
- Landscape phone: the controls go in a column on the right.

**Acceptance**
- Paused and stopped each pass a test that reads the label, the icon content description and the main-control action.
- A `CoachNudge` never overlaps the controls at any size, and never appears in focus mode.
- With animations off the waveform is static and the mic dot does not pulse.
- Dictation fields are not on this screen. Decision 120 still holds: dictation never stops this recording.

### 6.4 Feedback (current: `feature/evaluation`)

**Order:** header (title, date, length, Replay) → takeaway panel (charcoal, one sentence, primary "Practise again") → two columns: Measured | AI opinion → expandable detail (Transcript, Storytelling, Delivery, Compare attempts).

**Refinements (all required)**
1. **Change indicators.** Each measured row has a `ChangeIndicator`, not just "last time 172". When the last attempt was under different conditions (`NotComparable`), it says so instead of showing an arrow. Different conditions means:
   - LOW confidence on either attempt;
   - more than 30% difference in speaking time;
   - a different exercise kind.
2. **Clickable quotes.** Quotes are `TranscriptQuote`s. Tapping one opens the transcript at that place.
3. **Unavailable metrics** keep their row and show the reason, for example "Pitch: not measured · too little voiced speech". They are never dropped silently.
4. **AI reliability.**
   - The AI column always carries "On this device · can be wrong".
   - When the rubric came from a fallback or partial parse, or the model was a small one, add "Partial review" or "Short review".
   - The golden-set agreement is not shown to users until it has been run on a device (decision 117).
5. **"Practise again"** starts the same exercise with the same prompt, and keeps the previous attempt. Compare attempts then shows both.
6. **A single response never changes a skill score (hard rule 6).** The AI column's per-skill lines say "this answer", not "your skill".

**Expanded layout:** the two columns are equal width; the detail sections span both.
**Compact layout:** stacked in this order: Measured, then AI opinion. The primary button moves to the bottom of the takeaway panel. Detail sections are collapsed.

**Acceptance**
- No number on the screen lacks an `EvidenceLabel` above it.
- A comparison across a material change in conditions shows `NotComparable` with its reason (unit test on the comparison rule in `domain.attempt`).
- Tapping a quote scrolls the transcript to its start offset (Compose test).
- "Practise again" opens Recording with the same exercise id. After recording, both attempts are listed.

### 6.5 Progress (current: `feature/progress`)

**States**
- **Empty**, before the baseline (decision 130): a way in, not a blank page. In order:
  1. The starting-point card (the same one Home shows): "0 of 5 · about 15 minutes left", the five task steps and the one primary action, "Start task 1" or "Record task n".
  2. "Four areas of communication": a card for each area with its one-line description, four across on a wide screen, two across on a tablet in portrait, one on a phone.
  3. "How improvement is calculated": the baseline is the reference and later recordings are compared with it, pace and filler words are measured against the person's own target band, one answer never changes a rating, and measured versus AI opinion.
  Once anything is recorded the dashboard below takes over.
- **With data.**

**Hierarchy with data** (refined from the mockup; the two insight cards no longer sit side by side above the chart):
1. **Most important improvement**: one `InsightCard`. It is measured if the top weakness is measured, otherwise AI, with its label and an action.
2. **Skill overview**: the four areas, each with value, evidence label, number of sessions, and trend words. AI ratings show "AI opinion"; measured rows show "Measured". A row with too little evidence says so ("2 of 3 reviewed sessions needed").
3. **Trends**: `PeriodSelector` and `TrendChart` for pace and fillers. Measured values only; AI ratings are not charted as lines.
4. **How scoring works**: an `ExpandableSection` covering thresholds, why one answer never changes a rating, and measured versus AI.

**Expanded layout:** item 1 full width; items 2 and 3 side by side (overview 40%, trends 60%); item 4 full width.
**Compact layout:** in the order 1, 2, 3, 4. The chart fills the width at 200 dp tall, and the period selector sits above it.

**Acceptance**
- The evidence label is visible on every value in Progress, the overview included.
- With fewer than three recordings in the period, the chart shows the "3 recordings needed" line instead of a trend.
- Changing the period updates the chart, the summary sentence and the overview counts, without leaving the screen.

### 6.6 Screens not yet mocked up

These need mockups, phone and tablet, before they are built (section 9). Their content and acceptance criteria are set now. Behaviour is unchanged unless stated.

| Screen | Current | Must show | Acceptance |
|---|---|---|---|
| **Baseline: intro** | `feature/baseline` | What the five tasks are, about 15 minutes in total, "you can stop and come back", what you get at the end, and one primary "Start task 1" | Shows the remaining time from `BaselineProgress.minutesLeft`. Resuming starts at the first unrecorded task. |
| **Baseline: in progress and complete** | same | `TaskSteps`; early measurements with "incomplete"; on completion, the report with measured and AI sections and the incomplete label until all AI reviews are in (decision 121) | The incomplete label disappears only when `isFullyReviewed`. |
| **Story bank and a story** | `feature/story` | A list of stories with the last practised date and the latest measured pace. Story detail: notes, takes, "Tell it again". The creation sheet has a title and notes, with dictation allowed. | Creating a story needs only a title. Dictation in notes never touches an ongoing recording (decision 120). |
| **AI conversation** | `feature/conversation` | Situation header, chat turns, voice or keyboard, per-message "Rate this" (AI opinion label), end-of-chat summary | Works without the AI model only to say it needs the model, with "Set up". Model replies render as Markdown (existing `ChatMarkdown`). |
| **Session history** | `feature/history`, `recordings`, `replay` | List by date with exercise, length and measured pace. Filters: all, practice, conversation, baseline. A row opens Feedback. | Empty state explains what will be listed. Deleting asks first and says the audio is removed from the device. |
| **Learn: library and document** | `feature/knowledge`, `packs` | Library list with import (existing file picker); document detail with sections and "Practise with this"; coaching packs | Imported text is shown as content, never as instructions (hard rule 8). First-use empty state (decision 131): no folder list and no search box until a document exists; instead what importing does with one primary Import button, a "Private by design" panel (processed and kept on the device, nothing uploaded, the only download is a model the person starts, delete removes the passages), and the built-in packs read from the catalog. With documents, a one-line privacy note stays above the folders. |
| **Profile and learning memory** | `feature/profile`, `communication_profile`, `lens`, `learning_priorities` | Three separate parts: **A** what you told us (editable), **B** what was measured (read-only, labelled), **C** what the app has learned (each item removable). Each noticed skill shows its evidence (how many reviewed answers scored below 3 of 5, across how many sessions), a confidence of Low, Moderate or High that is the app's own measure, and a suggested practice from the catalogue when a weak answer or a regressing trend calls for one (decision 133). The lens findings use the four-part card (decision 118). | Nothing about psychology or personality (hard rule 7). Each learned item can be deleted, and is gone at once. |
| **Settings and model management** | `feature/settings`, `modelmanager`, `setup` | Groups, each with a rule and a one-line description (decision 132): Practice (focus mode first, then live coach), Speaking preferences (speaking targets, decision 119; filler lexicon with an explanation of when context-dependent words count), My profile, Models and storage (download, delete, size, status, recordings, packs, AI writing settings), Privacy and data (export), Appearance (theme), About (licences, versions), and Delete your data last. Restoring filler defaults, restoring starting targets and deleting all data each ask first. Model download says it is the one network use and only on tap (hard rule 1). | No model name is hard-coded in UI text; names come from the catalog (hard rule 10). |
| **Onboarding and setup** | `feature/onboarding`, `setup` | Welcome, goal, what stays on the device, model choices with sizes, start | Usable with no network; skipping downloads leads to Home state A with the setup chip. |

---

## 7. Implementation phases

Each phase ends with the full build, the offline guard, the listed tests, and a device pass on the Lenovo tablet and one phone-sized emulator. Device results go in PROGRESS.md. Anything not run is *pending device verification*.

| Phase | Scope | Done when |
|---|---|---|
| **1. Foundation** | Tokens (2.1–2.4) in `ui/theme`, light and dark; bundled heading font; the components in section 4 with previews; navigation regrouped (section 3) with the profile control | `ContrastTest` covers the section 2.2 pairs; a route-to-tab mapping test; previews of every component at 200% font scale; release APK size difference recorded (font budget 200 KB) |
| **2. Core experience** | Home (A, B, C), Practice, Recording, Feedback | The acceptance lists in 6.1–6.4 pass; one primary button per screen asserted in Compose tests |
| **3. Learning intelligence** | Progress, recommendations, baseline screens, story bank, plan | 6.5 and the baseline and story rows of 6.6 |
| **4. Supporting experiences** | Learn and library, profile and learning memory, settings and model management, onboarding | The remaining rows of 6.6 |

Phases 2–4 restyle screens. They don't change domain rules. A change that needs a domain rule, such as the "not comparable" condition in 6.4, ships that rule with its JVM tests first, in `:core:domain`.

---

## 8. What stays as it is

These are kept from the current app and are not to be "simplified away" during the restyle:
- the live-coach rate limits;
- dictation ownership (decision 120);
- the baseline-in-parts behaviour (decision 121);
- speaking targets (decision 119);
- the lens four-part card (decision 118);
- the status palette for errors;
- chart summaries for TalkBack;
- `UiText` for ViewModel messages;
- all strings in resources.

---

## 9. Open design work before phase 2

1. Refresh the mockups with the refinements above:
   - Home state B with the joined objective and exercise card, and state C;
   - Practice tags;
   - Recording paused and focus mode;
   - Feedback change indicators and an unavailable metric;
   - Progress in the new order.
2. Phone layouts, 360 × 800 dp, for Home, Practice, Recording, Feedback and Progress.
3. Mockups for each screen in 6.6.
4. A dark-theme sheet using the 2.1 values.

The owner reviews these before phase 2 starts. Phase 1 can start once this document is accepted, because it changes only tokens, components and navigation.
