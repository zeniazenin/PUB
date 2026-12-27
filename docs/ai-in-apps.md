# AI inside apps

Added December 27, 2026. An app built in PUB can use a language model for part of its work, through the user's own ChatGPT
account. It is a function the app's code calls, not a chat the user has with ChatGPT: a notes app sorts entries, a plant app
names what was photographed. It is the `ai` capability of the hardware broker.

## What an app does

```js
{type:'hardware.request', id:'cat-17', capability:'ai', operation:'ask',
 args:{prompt:'lunch with Ana 14.50', instructions:'category is exactly one of Food, Travel, Home, Other; amount is in euros.',
       fields:{category:'text', amount:'number'}}}
```

- The code may send it from any event: an action, a saved entry, a photo or file that arrives, `init`, or another result.
- `fields` (`text`, `number`, `boolean`, `list`) makes the result data. PUB writes the output rule and checks the result; a
  value of the wrong type becomes null. OpenAI's structured output option is not used, because its preview page does not say
  whether it is allowed. Without `fields` the result is plain text.
- A field can be a list of records: `items:{name:'text', amount:'number', section:'text'}` gives up to 40 objects with those columns
  (at most 8; text, number or boolean). A column without a usable value is null, and records that do not fit are left out whole.
- `photo` is one photo taken in the app. `messages` replaces `prompt` for a real conversation.
- One event comes back: `answer`, `cancelled` or `error` with a code and a message ready to show.

`AiContract` (core) holds every limit and checks both directions. Results are cut to fit one 32 KB event.

## Rules the host enforces

- **The app must declare `ai` and the user must allow it**, while the app is open or always. The dialog may appear without a tap,
  because the app's code may need AI first. After "Not now" or "Stop access" the app's own requests are refused without a
  dialog until the user taps something in the app (`AiConsent`). There is no "allow for all apps" default. AI can be denied per
  app and blocked for all.
- **At most 3 requests at once, and 10 that the app starts by itself between two taps.** The second limit stops an app that
  keeps asking, also when every try fails and is not counted.
- **A daily limit per app** (20, 50, 100 or 200; 50 by default), counted before sending and given back when ChatGPT did not
  accept the request. All previews of new apps share one count; a preview of an edit counts for its app.
- **Only on the screen.** Requests are cancelled when the app closes, access ends or PUB leaves the screen. The screen stays on
  while one is open.
- **PUB sends the request.** The app's process has no internet permission and never sees the sign-in, the model or an HTTP
  error. No tools are offered to the model, so it cannot search or act.
- **A line above the app** shows that it uses the user's plan, today's count, that answers can be wrong, and Cancel.

What this does not prevent: an allowed app decides by itself what it sends and when. It can include anything it can read, such as
saved entries, readings, location or files picked for it. The permission dialog and the privacy policy say so.

## Sign-in shared with the builder

`ChatGptAuth.shared` is the one session of the process. Two instances would each renew the sign-in, and the second renewal
would use a token the first had already spent. Apps' requests have their own HTTP dispatcher and take only the token lock, so
they do not wait for a running build, and cancelling either leaves the other alone. **Settings → AI inside apps** picks the
model; otherwise it is the one chosen for building.

## Checks and the builder

`AiGuide` tells the builder, researcher, planner and lead agent to use AI where the job needs understanding, to calculate in
code, to keep the app usable when AI is not available, and not to build a chat unless the user asked for one. Behavior checks
never send anything: `SimulatedAi` answers valid requests with fixed content and refuses what the host would refuse.

## Not supported

Audio and video (OpenAI does not accept them on this route), gallery pictures and picked images, live web results, generated
pictures, results that arrive word by word, and requests in the background.

## Validation

On December 27, 2026, on a Samsung SM-S948U and on the computer:

- All JVM tests and lint pass (`AiContractTest` covers the contract, counting and simulated answers).
- The whole device suite passed: 172 tests, 153 passed and 19 skipped because they need an explicit argument.
  `AiInAppsDeviceTest` drives an expense app, a photo app and a shopping app with a fake backend: permission, refusal, limits,
  cancelling, stopping, blocked and undeclared access, records, and the photo copy.
- Live (`-e pubLiveAi true`, four requests), about 3 seconds each: two expenses sorted with amounts, one line of shopping split
  into three records, and a generated test picture identified.
- Live builds of a shopping list, from a request that did not mention AI: the builder chose `ai` both times, and used records once
  they existed (483 s, one automatic repair, 8 of 8 behavior checks).
- **Not exercised:** a photo taken with the real camera, a generated app with real answers, and OpenAI's refusals (limits, an
  account without access).

## Open before a wide release

- OpenAI's pages describe plan usage for the app itself and do not say whether apps generated inside it may share it. Ask first.
- The hosted privacy policy and the Play Data safety answers must match `privacy-policy.md` and `google-play-release.md`.
