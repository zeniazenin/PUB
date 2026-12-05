# Ask forms: the lead agent's question as a native form (A2UI)

Implemented December 5, 2026 in `C:\Projects\PUB_app`.

## Why

When PUB's lead agent needs a fact only the user has, it asks (`docs/build-agent.md`). Until now the question was text and the answer was typed into the message box. Most such questions are a choice between a few options, a yes or no, or a number, which is quicker and clearer to tap than to type on a phone.

The agent can now send, with its question, the exact form it needs answered: an [A2UI](https://a2ui.org) surface. A2UI is an open protocol (Apache 2.0) in which an agent describes a UI as JSON and the app draws it with its own native components, limited to a catalog the app registers. No code, HTML or CSS is sent.

## What was chosen

- **A2UI v1.0 messages, PUB's own renderer.** The agent writes a v1.0 `createSurface` message; PUB validates it in `core` and draws it with its own controls.
- **Not Google's Compose renderer.** `androidx.a2ui` is alpha (1.0.0-alpha03, December 2, 2026), speaks protocol v0.9.1, and needs Kotlin 2.2.20, Compose 1.13 alpha and Material 3 pinned to 1.5.0-alpha28. PUB is on Kotlin 2.1.20 and Compose BOM 2025.04.01.
- **PUB's own catalog id, `app.pub:ask/v1`.** The catalog is a part of A2UI's basic catalog. Claiming the basic catalog's id while implementing part of it would be wrong, so the id is PUB's (after the application id).
- **Only for the builder's questions.** Generated mini-apps keep `UiPacket`: they run offline from their own script with no agent, and A2UI keeps the logic in the agent.

## How a turn goes

1. The lead agent returns `"action":"ask"` with `reply` (the whole question in words) and, optionally, `form`.
2. `AgentDecision` reads the form with `AskSurface.fromModel`. A form that is JSON but not a valid form is dropped and the question is asked as text; it does not make the decision unreadable. (Output that is not JSON at all, for example a form cut off in the middle, is an unreadable decision as before: it is asked for once more and then becomes the default build.)
3. The question and its form are kept as the conversation's latest turn (`Conversation.plusAsk`), with the draft or the saved app.
4. The builder shows the question in the "PUB asks" card with the form under it (`ui/AskForm.kt`). What the user enters lives in the surface's data model on the phone; nothing is sent while they type.
5. A tap on one of the form's buttons becomes the user's next message: one `label: value` line per input, followed by anything typed in the box. That message goes to the lead agent like any other, together with the A2UI `action` message and the data model the form reported.
6. Once anything follows the question, only its text is kept; the form is dropped from the conversation.

The message box stays under the form, so the user can still answer in their own words, and **Build it anyway** still works.

Example of what the agent sends as `form`:

```json
{"version":"1.0","createSurface":{"surfaceId":"ask","catalogId":"app.pub:ask/v1",
 "dataModel":{"kind":["journal"],"birds":""},
 "components":[
  {"id":"root","component":"Column","children":["kind","birds","go"]},
  {"id":"kind","component":"ChoicePicker","label":"What should it do?","variant":"mutuallyExclusive","displayStyle":"chips",
   "options":[{"label":"Keep a journal","value":"journal"},{"label":"Play recorded calls","value":"play"}],"value":{"@path":"/kind"}},
  {"id":"birds","component":"TextField","label":"Birds to list first","placeholder":"Robin, blackbird","value":{"@path":"/birds"}},
  {"id":"go","component":"Button","variant":"primary","child":"goText",
   "action":{"event":{"name":"answer","context":{"kind":{"@path":"/kind"},"birds":{"@path":"/birds"}}}},
   "@checks":[{"condition":{"@call":"required","args":{"value":{"@path":"/kind"}}},"message":"Choose one"}]},
  {"id":"goText","component":"Text","text":"Build it"}]}}
```

Choosing "Play recorded calls", typing "Robin" and tapping the button sends:

```
What should it do? Play recorded calls
Birds to list first: Robin
```

## The catalog

| Component | Properties | Value in the data model |
|---|---|---|
| `Column` | `children` (ids) | none; nested Columns are drawn as one list |
| `Text` | `text`, `variant` (`body`, `caption`) | none; plain text, no Markdown |
| `TextField` | `label`, `value`, `placeholder`, `variant` (`shortText`, `longText`, `number`) | string, at most 600 characters; 6,000 for `longText` |
| `CheckBox` | `label`, `value` | boolean |
| `ChoicePicker` | `label`, `options` (1–12), `value`, `variant` (`mutuallyExclusive`, `multipleSelection`), `displayStyle` (`chips`, `checkbox`) | array of option values |
| `Slider` | `label`, `value`, `min` (0), `max`, `steps` | number |
| `DateTimeInput` | `label`, `value`, `enableDate`, `enableTime`, `min`, `max` | `""`, `2026-12-05`, `14:30` or `2026-12-05T14:30` |
| `Button` | `child` (a `Text`), `variant` (`primary`, `default`, `borderless`), `action.event` (`name`, `context`) | none; a tap sends the answer |

Checks (`@checks`) on inputs and buttons use four functions: `required`, `length`, `numeric`, `email`. An input shows the message of its first failing check. A button with a failing check cannot be tapped and shows the reason; it answers to its own checks only, as the protocol defines.

Limits: 8 inputs, 3 buttons, 16 texts, inputs and buttons together, and 12,000 characters for the stored form.

An answer is one user message of at most 8,000 characters, and 1,000 of them are kept for what the user types in the box under the form. So the form's answers together are at most 7,000 characters (`AskSurface.MAX_ANSWER`), and the text fields share that room: a field may hold its own limit, or less when the other answers leave less (`AskSurface.limit`). A picker, a check box, a slider and a date count as the longest answer they can give, so choosing more options later never pushes the answer over. One long text field next to a few short inputs gets its full 6,000 characters; a second long field gets what the first left. A field shows a count ("5412 / 6000") once it is four fifths full, and says that anything longer is not kept when it is full. Line breaks in a long field are kept. A starting value the agent sends is still cut at 600 characters. A Slider's range lies within ±1,000,000,000; dates lie in the years 1900–2100 (what a date picker shows), and a date outside them counts as no date. These bounds are enforced in `core`, so the controls that draw a form only ever get values the validator accepted.

### What is deliberately not in it

- `Image`, `Icon`, `Video`, `AudioPlayer` and `openUrl`: model-written URLs would make the phone fetch or open things.
- `regex` checks: a model-written pattern run against typed text.
- `obscured` text fields: an answer is stored and sent as plain text, so a form must not look like a safe place for a secret. The agent is also told never to ask for one.
- Function-call actions, agent functions, child templates, bound or computed labels, `Row`, `List`, `Card`, `Tabs`, `Modal`, `Divider`.

### Tolerance

The validator is an allowlist: anything outside the catalog rejects the whole form. To keep a small slip from costing the form, it accepts:

- the basic catalog's layout hints (`weight`, `justify`, `align`, `@accessibility`, `@metadata`), which are ignored;
- an unknown `Text` variant, drawn as body text;
- a literal `value` on an input, which gets its own place in the data model;
- starting values that almost fit (one string for a picker, a number for a text field, an ISO date with seconds or a zone), which are normalised; a starting value outside an input's options or range is dropped;
- a `createSurface` message followed by `updateComponents` and `updateDataModel` for the same surface, as a list.

There is no retry for an invalid form. A second model call for a nicer question is not worth the wait; the text question is always there.

## Implementation areas

- `core`: `AskSurface` (validation, the data model, checks, the answer, the stored form), `AskGuide` (the catalog text and example in the lead agent's instructions), `AgentDecision.form`, `Conversation.Turn.form` and `plusAsk`.
- `builder/BuildAgent`: the guide in the instructions (about 4,100 characters per lead-agent request) and the form's report in the input. `BuilderController.answerForm`, `BuilderState.sending`.
- `ui/AskForm.kt`: one control per component. `ui/BuilderScreen.kt`: the form under the question; what was entered is held above the steps, so a failed or cancelled turn shows the form as it was left.
- `builder/BuildDraftStore`: reading a stored conversation required a JSON object although it is written as an array, so a draft with a conversation could not be restored. Fixed here.

## Validation

- `AskSurfaceTest` (JVM): the guide names every component and function of the catalog and its example is a valid form; the stored form round-trips; 62 kinds of invalid form are rejected; tolerance and normalisation; every editing helper; checks; the answer's wording, the A2UI `action` message and its size.
- `AgentDecisionTest`, `ConversationTest`: a bad form never costs the question or the stored conversation; a form is kept only with the latest turn.
- `BuildAgentFlowTest` (device): a form's answers become the next message; the form is drawn under the question. `BuildDraftStoreTest` (device): a question's form is kept with the draft.
- On a phone (Samsung SM-S948U, Android 17, December 5, 2026, after the first commit of this work): these device tests pass. `DesignScreenshots#askForm` (run with `-e pubDesignShots true`) draws a form that uses every control of the catalog in the builder, picks a date and a time in their dialogs and saves a screenshot of each state; the eight screenshots were looked at and the form, the held button with its reason and both dialogs draw correctly.
- A DateTimeInput with both a date and a time shows `00:00` as its time once a date is picked, until the user picks one.
- `BuildAgentFlowTest` also taps the form's button on the real screen and checks that what was entered is sent as the next message.
- Live, with the connected ChatGPT account (`LiveAskFormTest`, run with `-e pubLiveAsk true`, December 5, 2026, 10 lead-agent requests in two runs, no build):
  - Five ordinary first messages ("A bird app", "An app for my workouts", "A countdown to my trip", a chores tracker, a tip calculator): the agent built every one with a stated default and asked nothing. That is its rule: it asks only when a sensible default would probably be wrong. So most first messages never show a form.
  - Four messages that need a fact only the user has ("Make me an app", birthdays to fill in, two currencies with a rate, a class vocabulary list): it asked each time, each time with a form, and all four forms were valid (chips with a text field; three text fields; one long text field, twice). None was dropped. Each has a button held by a check until the needed input is filled in. They were drawn on the phone and looked at.
  - Answering the first of these forms as a tap on its button would led to a build of what was chosen.
  - This is a small sample of one model. It does not show how often a form would be dropped as invalid over many turns.
- Found in the live run and fixed afterwards: two of the four forms asked the user to paste a list into a long text field, and a typed value was cut at 600 characters without telling the user. A long text field now holds 6,000 characters within the answer's 7,000, and a field shows its count and says so when it is full (see Limits). `AskSurfaceTest` covers the shared room (eight long fields overfilled; long text first and every option of two pickers chosen afterwards); `BuildAgentFlowTest` covers the count on the screen. On the phone (December 5, 2026) that test passes, and `DesignScreenshots#askForm` now also pastes a list into the long field and saves two more screenshots (`28-ask-count`, `29-ask-full`): the count reads "5400 / 6000" in the ordinary colour, then "6000 / 6000. Full: anything longer is not kept." in the error colour on one line, and the list keeps its lines. A count shown together with a check's message was not looked at. The whole device suite passes with this change (149 tests: 135 passed, 14 skipped by their own preconditions). What the user has typed lives in the screen's saved state as it is, not in the draft, so it is not cut again when the screen is restored. The agent's instructions now state these limits. `LiveAskFormTest` was run again with them (December 5, 2026, 5 lead-agent requests, same model, no build): the same four messages each got a question with a valid form, none dropped, and both forms that ask for a list (birthdays, vocabulary) use one `longText` field and nothing else; answering the first form led to a build. One run of one model: it shows the changed instructions did not break form writing, not how often a form would be dropped over many turns.
