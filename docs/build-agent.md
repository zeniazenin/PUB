# The build agent: one conversation, a lead agent and its specialists

Implemented December 5, 2026 in `C:\Projects\PUB_app`.

## Why

A user kept asking a bird-call app for "microphone input" and kept getting the same app back, with the builder showing only "No fixes needed". A review of the build pipeline found six causes:

1. **The user's words were labelled as data.** The researcher and the UI planner received the request as "data, not instructions". Only the builder treated it as an instruction, and it was told that research outranks it in practice (next point).
2. **Research could veto a request.** Research marks each feature `feasibleInPub`, and the build contract said never to build a feature marked false. PUB's microphone gives pitch from 65 to 400 Hz; bird calls are far above that, so "microphone input" was marked infeasible and silently left out, although a smaller honest version (a Listen button with live loudness) is possible.
3. **Nothing told the user.** The builder had no way to say what it had left out. The only verdict on screen was the visual review's "No fixes needed", which checks how the first screen looks and says nothing about the request.
4. **An unchanged app looked like a result.** A change that came back as the same package was committed as a new draft and reviewed like any other.
5. **No memory.** A change saw only the app's original request and the new text, never the earlier changes or what PUB had said about them, so a repeated instruction looked like a new one.
6. **Everything was a build.** A question ("can it listen to birds?") started the full research, planning, build and review pipeline.

## What happens now

Every message from the builder's box is one **turn**. The turn starts with the **lead agent** (`BuildAgent`), which reads the message with the conversation so far, the current app and one sheet of what PUB apps can and cannot do on this phone, and returns a decision (`AgentDecision`):

| Decision | What PUB does |
|---|---|
| `answer` | Replies. Nothing is built, no prompt-history entry is made, the draft is untouched. |
| `ask` | Asks one question it needs answered. Nothing is built. The user's answer is the next turn. The question may come with a form the user answers by tapping: an A2UI surface from PUB's own catalog (`docs/ask-forms.md`). |
| `build` | Briefs the specialists and builds. |

For a build the lead agent also returns:

- a **verdict for every instruction** in the message: `full`, `partial` (a real smaller version will be built; the note says what is left out and why), `impossible` (names the limit and the nearest possible thing) or `present` (the app already does it; the note says where);
- a **directive**: one self-contained statement of what to build now, with references to earlier turns resolved;
- which specialists a *change* needs: `research` and `planUi`. A new app is always researched and planned.

A build whose instructions are all `impossible` or `present` is turned into an answer, so PUB explains instead of building nothing.

The specialists are the existing steps, now briefed by the lead agent: the researcher (`Researcher`), the UI/UX designer (`UiPlanner`), the builder (`Generator`, with `IconDesigner`), the behavior checks, and the screen reviewer (`VisualReview`). Each is still one request that returns JSON. Since December 27, 2026 the lead agent itself works in a tool-calling loop, with a choice of models and a memory of the user (`docs/agent-harness.md`); the specialists still have no tools beyond hosted web search and image generation.

### Order of authority

Every specialist's instructions contain the same order (`BuildEnvironment.AUTHORITY`), highest first:

1. PUB's hard limits (the contracts and capability facts).
2. The user's instructions: the latest message, then earlier ones it does not replace, then the original request.
3. The lead agent's brief.
4. The UI plan.
5. The research brief: best-practice guidance on *how* to do what was asked. It never decides *whether*.

Changes that follow from this:

- The researcher and the planner receive the request as the user's instructions (it still cannot change their task or output format). Web content, app source, saved briefs and review findings stay data.
- Every explicit instruction is a `must` feature in the research brief. `feasibleInPub` is false only when *no* useful part can be built; a partial version is marked feasible with a note saying which part.
- The builder treats `feasibleInPub` as the researcher's opinion, checked against the contracts. An instruction that is only partly possible is built as far as it goes.
- The screen reviewer's rubric is everything the user asked for (not only the latest request), and it is told never to ask for a fix that undoes one. Automatic repairs get the same list (`userInstructions` in the repair context).

### The capability sheet

The lead agent and the researcher get `BuildEnvironment.capabilitySheet()`: what apps can do (the same facts the researcher already had, from `BuildEnvironment.metadata()` and `HardwareContract`) followed by `BuildEnvironment.CANNOT`, the hard limits in plain words: sound (measurements only: the fundamental from 65 to 400 Hz, the strongest frequency up to 16 kHz, 22 band levels and loudness; no raw audio, recording, calibrated levels or recognition; the text comes from `SoundGuide`), computing (150 ms per event, nothing in the background, so no mining or long computations), no network except AI (`AiGuide`, `docs/ai-in-apps.md`), no timers or notifications, camera and media limits, and hardware that this phone does not have.

### PUB replies

- **Report.** The builder returns an optional `report` beside the package: `summary`, `done` and `notDone` (`what`, `why`). `BuildReport.extract` removes it before the package is parsed; a missing or unusable report never fails a build. It is omitted in repairs.
- **Reply.** After a build PUB's reply (`BuildReplies.built`) is the report, or else the lead agent's own words, or else "Built/Updated *name*." Limits the lead agent found are appended when the report names none.
- **Unchanged.** A change whose package has the same source, capabilities, shown assets, name and description as the app before it is not committed and not reviewed. PUB replies "I didn't change the app." with the report's `notDone`, or the lead agent's limits, or a plain statement that no reason was given (`BuildReplies.unchanged`). The draft, its research and its checks stay as they were, and the prompt-history entry gets the status `unchanged` ("No change made"). A package that differs only in name or description is committed, and the reply says that nothing else changed.
- **Build it anyway.** After an answer or a question, the user can have the same message built. The lead agent is not asked again; its verdicts and directive are kept for the specialists.

### Memory

`Conversation` is what the user and PUB said about one app, oldest first: at most 60 turns and 48,000 characters (the first turn and the latest are kept). It is:

- shown in the builder (the latest exchange as the headline, earlier turns below);
- saved with the build draft (`files/builder-draft.json`, snapshot version 7; versions 1–6 still load, and a version 6 draft starts its conversation with the requests it has);
- saved with the app's spec when the app is saved (`AppSpec` version 3; versions 1 and 2 still load), so the next edit of a saved app continues it;
- given to the lead agent and to every specialist before the request (16,000 characters; 6,000 for research). The lead agent is told that a repeated instruction means the earlier result did not satisfy the user, and to find the reading it missed.

Discarding a draft forgets the conversation about it (an edit goes back to the saved app's own).

### Failing open

A lead-agent decision that cannot be read is asked for once more and then replaced by a plain build with every specialist. Failures to reach ChatGPT (no connection, expired session, usage limit) end the turn with the usual message, as they would end a build.

## Builder UX

- One box takes instructions and questions. The buttons read **Send**.
- While PUB reads the message the screen shows one quiet line ("Reading your message…"), not the build phases. A build then shows six phases: Understand, Research, Plan screens, Build, Test behavior, Check the screen.
- **PUB's reply** is a card with the user's message and the reply under it ("PUB · what was built", "PUB answers", "PUB asks", "PUB · no change made"). On Review it sits directly under the draft's name, above the checks. After an answer or a question it has **Build it anyway**.
- **Conversation** lists the earlier turns ("You · …", "PUB · …") and replaces "What you asked for".
- The visual review is labelled **Screen check** everywhere. Its summary reads "First screen looks right", "Fixes suggested" or "Could not be checked", and the fold says that it only looks at how the first screen is drawn. Its stored text starts with "Screen check — …".
- A reply that built nothing (and has no draft) is not a build result: the launcher shows "PUB replied · Read reply", the completion notification reads "PUB replied" (and is skipped while PUB is on screen), and **Start over** clears the conversation.

## What is sent

- **Lead agent** (every turn; more than one request when it uses tools, `docs/agent-harness.md`): the message, the conversation so far, the phone and build-environment context that builds already send, and for an existing app its name, description, capabilities and source (source over 70,000 characters is left out), plus the request the app was first built from.
- **Research** additionally receives the conversation so far (at most 6,000 characters) and the lead agent's brief. It still receives no phone context, app code, saved data or photos.
- **Planner and builder** additionally receive the conversation (at most 16,000 characters) and the lead agent's brief.
- **Screen check and repairs** receive everything the user asked for (at most 12,000 characters) instead of only the latest request.

Nothing an app saved, no files, photos, recordings or sensor readings are sent, as before. The conversation contains only what the user typed or dictated into the box and PUB's replies.

## Limits

- The specialists are still separate single requests. An answer costs one request, plus one for every round in which the lead agent uses tools.
- PUB's reply about what was built is the builder's own account. The host verifies only that the package changed, that it runs, and what the behavior checks and the screen check cover.
- Bird calls and other sounds above 400 Hz: when this was written an app got only loudness for them. The host was widened the same day (`docs/microphone-spectrum.md`): apps now also get the strongest frequency up to 16 kHz and 22 band levels, and a `bars` component to draw them. An app still cannot record a sound or recognise what made it; AI inside apps (`docs/ai-in-apps.md`) gets no sound either.

## Implementation areas

- `core`: `Conversation`, `AgentDecision`, `BuildReport`, `BuildReplies`, `ProjectBundle.sameAppAs`, `AppSpec` version 3.
- `builder/BuildAgent`: the lead agent's instructions and input, and `specialistContext` for the specialists.
- `builder/BuildEnvironment`: `capabilitySheet()`, `CANNOT`, `AUTHORITY`.
- `builder/Researcher`, `UiPlanner`, `Generator`, `auth/ChatGptAuth` (review instructions): rewritten rules, conversation and brief inputs, the `report` field.
- `builder/BuilderController`: the turn (`send`), `buildAnyway`, unchanged detection, the conversation, specialist selection.
- `builder/BuildDraftStore` (version 7), `PromptHistoryStore` (`unchanged`), `BuildService` (`REPLIED`, "Reading your message…").
- `ui/BuilderScreen`: reply card, conversation thread, Send, Screen check.
- Ask forms (`core` `AskSurface` and `AskGuide`, `ui/AskForm`): see `docs/ask-forms.md`.

## Validation

- `core` JVM tests cover the conversation, decisions, reports, replies, unchanged detection and spec versions (`ConversationTest`, `AgentDecisionTest`, `BuildReportTest`, `BuildRepliesTest`, `AppSpecTest`).
- Device tests (offline fixtures, a fake lead agent through `BuilderBackend.decide`): `BuildAgentFlowTest` covers answer, Build it anyway, ask and answer, unchanged, the reply's report and limits, specialist selection, failing open, prompt assembly and the reply card. `FollowUpChangesTest`, `BuildDraftStoreTest`, `BuildServiceNotificationTest`, `EditBasisPromptTest` and `AppSpecStoreTest` were updated.
- On December 5, 2026 no phone or emulator was connected: the app, lint and the instrumentation APK were built, and the JVM tests were run. **The device tests and a live build against ChatGPT were not run.** To run the device tests on a connected phone:

```powershell
.\tools\dev.ps1 :app:installDebug :app:installDebugAndroidTest
.\.toolchain\android-sdk\platform-tools\adb.exe shell am instrument -w -r -e class app.pub.BuildAgentFlowTest,app.pub.FollowUpChangesTest,app.pub.BuildDraftStoreTest,app.pub.BuildServiceNotificationTest,app.pub.EditBasisPromptTest,app.pub.AppSpecStoreTest,app.pub.BackgroundBuildTest,app.pub.AutomaticVisualRepairTest,app.pub.LauncherEditingTest,app.pub.LauncherUiTest,app.pub.VoiceInputUiTest app.pub.test/androidx.test.runner.AndroidJUnitRunner
```
