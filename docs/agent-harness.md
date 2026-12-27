# The lead agent's harness: tools, models and memory

Implemented December 27, 2026. It builds on `docs/build-agent.md`; the decision, the specialists and the order of authority described there are unchanged.

## Why

A review of the builder found that the lead agent was one request with no way to check anything:

1. **It judged from source alone.** "The total is wrong" was answered or briefed by reading code, although PUB has a sandbox that can run the app.
2. **It could not look anything up.** The saved research, plan, checks, older requests and the user's other apps ("like my tip calculator") were on the phone but out of its reach.
3. **One model did every job.** The builder, a rename and the screen check all used `selectedModel`, and a model that ChatGPT refused ended the build even when the account had others.
4. **Memory stopped at one app.** `Conversation` belongs to one app, so "always use metric units" had to be said again for the next one.
5. **Nothing showed what it was doing** beyond "Reading your message…".

## The loop

`core/AgentLoop` runs the turn. Each answer of the lead agent is one JSON object: tool calls, or the `AgentDecision` it always returned.

```
{"action":"tool","calls":[{"tool":"try_app","args":{"steps":[…]}}]}
```

PUB runs the calls and asks again with the calls and results of this turn appended. The protocol is plain text on the request PUB already sends (`instructions` and one user message). OpenAI's pages for the ChatGPT sign-in route say that function tools must be grouped in namespaces and do not describe the rest of the exchange, so native function calls are not used.

| Bound | Value |
|---|---|
| Rounds with tools | 5, then one request in which it must decide |
| Calls | 4 per round, 12 per turn, and a limit per tool |
| One result / all results in a request | 16,000 / 48,000 characters; the oldest are left out and can be fetched again |

- Reaching a bound never ends the turn: the agent is told to decide with what it has.
- An identical call is not run twice, a failing tool reports its error to the agent, and an unreadable answer is asked for once more. After that the turn falls back to a plain build, as before.
- Failures to reach ChatGPT and cancellation end the turn as before. Cancelling also stops an app that a tool is running.
- A turn that needs no tool is one request, as before.

## Tools

`builder/AgentTools`. None changes an app, a draft or a setting; none reads an app's saved data, files or photos, or uses hardware.

| Tool | What it does | Offered |
|---|---|---|
| `try_app` | Runs the current app in the behavior checks' sandbox, performs steps, returns the text on screen | with an app |
| `run_checks` | Runs the app's stored behavior checks | with an app that has checks |
| `build_record` | The app's research brief, screen plan, checks, or latest results | with an app |
| `app_history` | Earlier requests for this app and their outcome (25 newest) | with an app |
| `list_apps`, `read_app` | The user's other saved apps and their code | always |
| `look_up` | One factual question through hosted web search, with sources | when the connection allows web search |
| `remember`, `forget` | Notes about the user | when memory is on and readable |

Results are data. Each is one escaped JSON line, so a result cannot pose as another part of the input, and the agent is told to ignore instructions in it.

## Models

`core/ModelRouting`. Jobs: conversation (the lead agent), research, screen plan, building and fixes, screen check. AI inside apps (`docs/ai-in-apps.md`) has its own choice in Settings; the lead agent cannot choose or change it. The model for a job is, in order:

1. the user's own choice for that job (**Settings → ChatGPT account**);
2. while model selection is automatic, the lead agent's choice for this build (`models` in its decision);
3. the selected model, as before.

The account's catalog has only IDs and names, so PUB does not encode which model is fast or strong. The agent gets the names and this phone's record of each model per job: how often it worked or was refused, its average time, and how many of its builds passed every behavior check before any repair. An ID the account does not have is ignored.

**When a model is refused** (HTTP 400, 429, 5xx) and the choice is PUB's, the job is tried once on another model, that model is passed over for ten minutes, and the reply says so. A model the user chose is never replaced. A refused or incomplete *answer* is never retried on another model.

## Memory

`core/AgentMemory`, stored by `builder/AgentMemoryStore` in `files/agent-memory.json`: at most 40 notes of 240 characters about the user, for every app. What was said about one app stays in that app's `Conversation`.

- **Provenance.** `remember` needs the user's exact words, and PUB checks that they occur in the user's own messages of this conversation. App code, web pages and other tool results cannot plant a note on their own. The check covers the quote, not whether the note restates it fairly; the user sees each note when it is made ("Remembering: …") and in Settings.
- **Control.** Settings lists every note with **Forget**, **Clear memory** and a switch. Off means notes are neither sent nor made.
- **Use.** Only the lead agent sees the notes. It puts what matters in its brief, and the user's messages win over a note.
- A full memory refuses new notes instead of dropping old ones. A file that cannot be read is kept, not used, until the user clears it.
- Notes are not tied to an app, so deleting an app does not delete them. They are not part of an exported app.

## Shown to the user

While PUB reads a message, the line names what it is doing ("Trying Tip Calculator…"). The reply lists it afterwards, with any change of model. This is not stored.

## Cost and limits

- Every round is another request of the user's ChatGPT plan with the full input. The agent is told to decide at once when it can.
- The specialists are still single requests started by the host in a fixed order. The agent chooses which run, on which model and with which brief; it does not see the build's result until the next turn.
- `try_app` sees text, not layout, and starts with empty storage and no hardware.

## Validation

- `core` JVM tests: `AgentLoopTest`, `AgentMemoryTest`, `ModelRoutingTest`.
- On a phone, December 27, 2026: the whole device suite passed (157 tests: 143 passed, 14 skipped because they need an explicit argument). It includes `AgentToolsDeviceTest` (scripted model, real stores and sandbox). After the two fixes below it ran again with 159 tests: 139 passed, 16 were skipped and 4 screen tests failed (`AppPackageDeviceTest`, `AutomaticVisualRepairTest`). Both classes passed when run again on the same build. Another app was in front of PUB shortly after the failures, which is the likely cause but was not proven.
- Live, the same day, with GPT-6.3-Astra: `LiveAgentHarnessTest` (`-e pubLiveHarness true`; no build, a temporary library). For "the amount is wrong" the agent tried the app with two inputs, found that it used the previous bill, and briefed the fix with what it saw (9 s). It remembered "always metric units" from an aside (14 s), and used the note in the next turn, where it also found and read the app the user referred to (18 s).
- A complete live build, the same day: `LiveFullBuildTest` (`-e pubLiveBuild true`; the real builder, temporary files). A bill splitter took 176 s from message to reviewed draft: decision 9 s, research 65 s, plan 37 s, build 58 s. It passed 8 of 8 behavior checks and the screen check without a repair. The run showed two faults, both fixed: "I always pay in euros" was used but not remembered (the instructions excluded "money"; they now allow the currency), and builders with an injected test backend wrote to the user's model record. The new instructions were checked live with three messages, one run each: a currency and colour-blindness were kept, and a detail of one app was not.
- **Not exercised live:** a change to an existing app built to the end, a build that needs a repair, the agent choosing another model than the default (it never has), the switch after a refused model, and `look_up`.
