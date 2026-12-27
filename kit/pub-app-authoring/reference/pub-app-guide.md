# PUB app authoring guide

PUB (Personal Utility Builder) is an Android app that runs small private apps on the user's phone. A PUB app is not an
Android app, a web page or a script with libraries: it is one JSON package holding synchronous JavaScript that
answers events with a description of a native screen. PUB draws the screen, owns every permission and keeps the app's
data on the phone.

This guide is what PUB tells its own on-phone builder, written out for an assistant working anywhere else: a chat
model, or a coding agent on a computer. Follow it exactly. Everything not described here does not exist in the
runtime, and a package that uses it is refused or fails when it runs.

Guide for PUB 0.7.0, package format pub-app version 1, runtime pub/1.

## How to work

1. Read the user's request, then the capability and limit sections below. If part of the request is impossible in
   PUB, say so before writing code and build the largest real part.
2. Write the app. With file access, use a project folder (below) and the `pub-kit` tool from the authoring kit.
   Without file access, answer with one package file (below) in a single code block and nothing else in it.
3. Check it. `pub-kit check <folder>` loads the app in the same engine the phone uses, validates the first screen,
   sends it the events a phone sends and runs the behavior checks. Fix every error it reports. Without the tool,
   reread your source against "JavaScript the runtime supports" and trace each behavior check by hand.
4. Pack it: `pub-kit pack <folder>` writes `<name>.pubapp`. It writes nothing while the check fails.
5. The user moves the file to the phone (USB, a cloud drive, email or a message to themselves) and opens PUB:
   Import on the home screen, then Choose file. From a chat app on the phone they can copy the package text and
   use Paste from clipboard instead. PUB validates the package, runs its checks, shows a preview and saves it only
   when the user chooses to.

Project folder (what `pub-kit` reads):

| File | Content |
|---|---|
| `app.json` | `{"name": "...", "description": "...", "capabilities": [...], "request": "what the user asked for"}` |
| `main.js` | The complete JavaScript source, defining `dispatch(jsonText)` |
| `tests.json` | The behavior checks: the `tests` array of the app contract |
| `icon.json` | The launcher icon: `{"shapes": [...]}` as the icon contract describes |
| `assets/<id>.json` | Optional graphics, one file per asset id; a picture's pixels go beside it as `assets/<id>.png` |

## What is different outside PUB

The contracts below were written for PUB's builder on the phone, where other steps run before and after it. Outside
PUB those steps do not exist:

- No lead agent, research brief or UI plan. Where the contract mentions them, there is none: the user's request and
  this guide are all there is. Do the research and screen planning yourself before writing code.
- No `report` field. Tell the user in your own reply what you built and what you could not; leave `report` out of
  the package.
- No automatic repair and no visual review. The checker replaces them: run it, read the first screen it prints as
  text, and fix what it reports. Nothing looks at a screenshot, so keep the first screen short and ordered as the
  UI guide says.
- The launcher icon is yours to write (see Launcher icon). PUB adds one only to apps it builds itself.
- Pictures need their pixels. On the phone PUB generates a PNG from an image asset's prompt; an imported package must
  already contain the PNG (in a project folder, `assets/<id>.png`; in a package file, the asset's base64 `data`). Prefer
  vector graphics, which need no pixels and can highlight parts.
- Behavior checks are not optional here: they are the only proof that the app works before it reaches the phone.
  Write them as the contract describes; PUB runs them again when the package is imported and shows the result.
- The package is untrusted on the phone like any other: PUB validates it again, and the user's access rules decide
  each capability (unless they changed them, PUB asks the first time the app wants one). Declare only capabilities
  the source uses.

## The package file

One UTF-8 JSON file named `<app>.pubapp`, at most 20 MB:

~~~json
{
  "format": "pub-app",
  "formatVersion": 1,
  "runtime": "pub/1",
  "madeWith": "the tool or assistant that wrote it (optional, at most 80 characters)",
  "request": "what the user asked for (optional)",
  "app": {
    "name": "Short name",
    "description": "What it does and its limits",
    "capabilities": [],
    "icon": "app-icon",
    "source": "function dispatch(jsonText) { ... }",
    "assets": {}
  },
  "tests": []
}
~~~

`format`, `formatVersion` and `app` are required; `app` needs `name`, `description`, `capabilities` and `source`.
Unknown fields are refused. PUB also imports the builder's own answer shape, with the app's fields at the top level
beside `tests`, so a chat model may answer with either. A package never contains saved data, files, photos or
permissions: those stay on the phone that made them, and importing an app starts it empty unless the user chooses
to replace an app they already have, which keeps that app's data.

## JavaScript the runtime supports

The app runs in Rhino 1.7.15.1, an interpreter, not a browser engine. This table was measured against that engine; anything under "Does not work" fails to load or, where noted, runs wrongly without an error.

Works:
- let and const, block scoped
- arrow functions, with lexical this
- template literals and tagged templates
- rest parameters: function f(...xs)
- destructuring without defaults: var {a, b} = o; var [x, y] = list; function f({a, b})
- shorthand properties and methods: {a, f() {}}
- getters and setters in object literals
- for...of over arrays, strings, Map and Set
- generators: function*
- the exponent operator **
- try/catch/finally, also catch without a binding
- binary and octal literals
- Map, Set, WeakMap, Symbol
- JSON.parse and JSON.stringify
- String: includes, startsWith, endsWith, repeat, padStart, padEnd, trim, trimStart, trimEnd, replaceAll, at, codePointAt, normalize, localeCompare
- Array: includes, find, findIndex, fill, flat, flatMap, at, keys, entries, values, copyWithin, Array.from, Array.of, Array.isArray, sort with a comparator
- Object: assign, keys, values, entries, fromEntries, freeze, defineProperty
- Number: isFinite, isInteger, isNaN, parseFloat, EPSILON, toFixed, toPrecision
- Math: trunc, sign, hypot, log10, cbrt, random
- Date: now, the getters, toISOString, toLocaleDateString
- regular expressions, with the g, i, m, y and u flags
- typed arrays: Uint8Array, Float64Array and the others
- encodeURIComponent and decodeURIComponent

Does not work:
- default parameter values: function f(a, b = 2). Syntax error. Write: if (b === undefined) b = 2;
- destructuring with defaults: var {a = 5} = o. Syntax error. Destructure, then set the default.
- spread in calls and array literals: f(...list), [...list, x]. Syntax error. Use list.concat([x]), list.slice() and f.apply(null, list).
- object spread: {...o, x: 1}. Syntax error. Use Object.assign({}, o, {x: 1}).
- computed property names: {[key]: value}. Syntax error. Create the object, then assign o[key] = value.
- classes: class A {}. Syntax error. Use functions and plain objects.
- async functions and await. Syntax error. Nothing in an app is asynchronous: replies arrive as later events.
- optional chaining ?. and nullish coalescing ??. Syntax error. Use o && o.x, and x == null ? fallback : x.
- named groups and lookbehind in regular expressions. The expression fails to compile. Use numbered groups.
- a fresh let binding for each loop iteration. Runs, but every closure sees the last value. Create closures with list.forEach or map, or pass the value to a function.
- Array.prototype.findLast and findLastIndex. Not there. Loop from the end, or use slice().reverse().find.
- Intl. Not there. Format numbers and dates yourself (toFixed, padStart).
- setTimeout, setInterval and any other timer. Not there. The app runs only when an event arrives.
- console. Not there. Show what you need to see in the UI.
- require, import, fetch, XMLHttpRequest, document, window. Not there: no modules, network or browser.
- Java and Android objects: java, Packages, importPackage. Not there. The host is reached only through events and effects.


## What a PUB app can and cannot do

~~~text
WHAT A PUB APP CAN DO:
- One mini-app that works offline: synchronous JavaScript behind a native Material 3 screen built only from these components: column, card, row, text, item, button, input, choices, meter, bars, image, graphic. buttons have four emphasis levels (primary, secondary, text, danger for destructive actions); card groups related content and can be tapped as a whole; row puts short texts or small buttons side by side; item is a compact list row with title, supporting and trailing text that can be tapped, selected or checked (to-dos, habits, checklists); apps are told when they come back on screen, so they can refresh the date without a button; input is a text field: single-line, or multiline for long text such as notes (up to 8,000 characters), with a numeric keyboard for numbers and an optional microphone that dictates speech into the field through Android's speech service; a text element holds up to 512 characters, or up to 4,000 characters of start-aligned reading text in the paragraph style; choices is up to 8 selectable options; meter is a -50..+50 tuning needle; bars is a live bar chart of up to 32 levels (a sound spectrum, a short history of readings); image shows a photo the app captured; graphic is a native vector drawing (static charts and diagrams are drawn from shapes; live levels use bars) or a static generated picture.
- At most 60 UI nodes on screen, nesting depth 8, in one vertically scrolling column. The host owns fonts, colours, theme and font scaling; no custom styles, layouts, gestures or animation.
- The screen changes only after a user action, a hardware event, a file reply or an answer from ChatGPT, each handled within 150 ms. No timers or self-updating clocks, countdowns, alarms, reminders, notifications, background work, widgets or scheduled tasks; the app runs only while open. The current date and time can be read when an event happens.
- No network: no internet, accounts, sync, sharing, cloud backup, ads, maps or live data such as prices, rates or weather. Reference data must be built into the app.
- AI: An app's own code can call a language model (the user's ChatGPT account and plan) like a function, whenever its logic needs one, and use the result: after the user saves something, when a photo or a file arrives, when the app opens, or after another result. It returns named fields (text, numbers, yes/no, short lists, and lists of records such as item, amount and section) that the code stores, sorts, compares and calculates with, or plain text (up to 8000 characters). So apps can sort free text into categories, pull amounts, dates and items out of notes, summarize, rewrite, translate, judge, suggest, make up exercises, and identify or read what is in one photo taken in the app. The user allows AI once for the app and never has to write to the AI: it works behind the app's normal screens. It needs a connection and a connected ChatGPT account, takes 3 to 60 seconds, works only while the app is on the screen and is limited to 50 requests per app a day unless the user changes that. Results can be wrong. It gets no audio, video or live web results, makes no pictures for apps, and remembers nothing between requests.
- Storage: one private JSON value per app, at most 8192 characters, and a private file folder per app (at most 256 MiB and 5000 files and folders) that the app can list, read, write, organize into folders, move, copy and delete. A single file can use the whole folder; it is read and written in pieces of 12000 bytes per request, so this is not a limit on what users can store. The folder also lists the app's own camera photos, so a photo app finds its pictures again in a later session. With the user's permission, apps can also open, save and organize files on the phone that the user picks in Android's file picker, from a button: single files, several files (up to 20), a folder (list, read, write, create, rename and delete inside it), or a new document the user names and places (Save as). This includes Downloads, shared storage and apps that offer documents such as Drive. A saved app keeps access to what was picked (up to 32 files and folders) until the user removes it, and can import picked files into its private folder or export its files to them. Apps never see anything the user did not pick: no browsing or searching the phone, no silent access to shared storage, photos or Downloads, no other apps' private data and no sharing to other apps; online-only documents such as Google Docs files cannot be opened. No clipboard, contacts or calendar.
- Optional foreground hardware, each use started by a user tap, permission-gated and only where the phone has it: tones, offline text-to-speech and audio routing; battery status; Bluetooth LE or paired Classic devices with a known protocol; camera still photos (no video or barcode scanning); vibration; infrared transmit (few phones have an emitter); location (current position or updates while open); reading NFC tags; motion, orientation, light, proximity, pressure, temperature, humidity and step sensors; flashlight; USB bulk transfer with a known protocol; live microphone listening as measurements about 20 times a second: the fundamental of low notes (65-400 Hz), the strongest frequency from 100 Hz to 16 kHz with how loud and how pure it is, the levels of 22 frequency bands from 125 Hz to 16 kHz, and overall loudness. That is enough to show a live spectrum, show and log the frequency of a bird call, whistle or note, count and time sounds, follow how a call rises and falls, and compare a sound with frequency ranges or patterns that are built into the app or that the user taught it, as a rough match (no audio recording, raw audio or playback, no calibrated sound-level readings, and no recognition of species, music, words or speakers; speech reaches an app only as text dictated into an input).

WHAT A PUB APP CANNOT DO (hard limits of the runtime; no wording, workaround or retry changes them):
- Sound: no audio recording, no playing back recordings or audio files, no raw microphone samples, no calibrated sound levels (dB SPL), and no built-in recognition of sounds, species, music, words or speakers. The microphone reaches an app in exactly two ways. (1) Listening, with the microphone.pitch capability: after the user taps a button, a live stream of readings about 20 times a second {hz: the fundamental between 65 and 400 Hz, or 0 when there is none in that band; confidence; rms: how loud the input is overall; peakHz: the strongest frequency between 100 Hz and 16 kHz; peakLevel and peakShare: how loud and how pure it is; bands: the levels of 22 frequency bands from 125 Hz to 16 kHz}. So an app can show a live level and spectrum, show and log the frequency of a bird call, whistle or note, count and time sounds, follow how a call rises and falls, name low notes exactly, and compare what it hears with frequency ranges or patterns that are built into the app or that the user taught it. That comparison is a rough match, never an identification: no PUB app can name a species, a tune or a speaker from sound, save a sound or play it back. Nothing above 16 kHz is measured, and a headset microphone may carry much less. (2) Dictation: a text input with voice:true gets the words Android's speech service recognised, as text.
- Computing: every event must finish within 150 ms and nothing runs between events or in the background. No mining, model training, rendering, long simulations, native code, threads or GPU.
- Network: none. No web pages, APIs, accounts, sync, sharing, messaging, payments, cryptocurrency networks, live data or downloads. The one exception is AI (above): the app's code can call the user's own ChatGPT through PUB; it cannot look anything up on the web.
- Time: no timers, alarms, reminders, notifications, widgets or background work. The screen changes only when the user taps or types, a hardware reading arrives, a file reply arrives or an AI answer arrives.
- Camera and media: still photos only. No video, barcode or QR scanning, image editing or audio and video playback. Text or objects in a photo can be recognised only by AI, one photo per request.
- System: no other apps' data, contacts, calendar, clipboard, SMS, calls or system settings, and no custom layouts, gestures, animation, fonts or colours.
- Hardware is used only where this phone has it (see device.hardware in the context when given) and only after the user allows it.
~~~

## Limits

The host enforces these numbers; a package beyond them is refused.

| Limit | Value |
|---|---|
| sourceCharacters | 65536 |
| eventAndUiPacketCharacters | 32768 |
| packageBytes | 16000000 |
| executionBudgetMsPerLoadOrDispatch | 150 |
| interpreterStackDepth | 128 |
| uiNodes | 60 |
| uiNestingDepth | 8 |
| effectsPerDispatch | 4 |
| projectStorageJsonCharacters | 8192 |
| graphicsPerPackage | 8 |
| generatedPngAssets | 2 |
| visibleImageOrGraphicNodes | 4 |
| vectorShapesPerAsset | 128 |
| highlightedShapes | 16 |
| savedPhotos | 20 |
| photoBytes | 268435456 |
| projectPhotoBytes | 1073741824 |
| appFilesBytes | 268435456 |
| appFilesEntries | 5000 |
| fileChunkBytes | 12000 |
| fileListEntriesPerReply | 500 |
| filePathCharacters | 256 |
| filePathDepth | 8 |
| fileNameCharacters | 64 |
| pendingFileRequests | 8 |
| aiMessageCharacters | 8000 |
| aiConversationCharacters | 20000 |
| aiAnswerCharacters | 8000 |
| aiRequestsPerAppPerDay | 50 |
| pickedFilesAndFoldersPerApp | 32 |
| filesPerMultiplePick | 20 |
| pickedFolderNameCharacters | 255 |
| pickedFolderPathDepth | 8 |
| pickedFolderEntriesListed | 10000 |
| pendingPhoneFileRequests | 8 |

## Build environment

PUB's builder instructions, word for word.

~~~text
BUILD ENVIRONMENT AND DELIVERY TARGET:
You are building a mini-app inside PUB on the user's Android phone, not developing the PUB host itself.
The host is Kotlin/Java Android with Jetpack Compose Material 3. Deliver ONLY one ProjectBundle JSON
containing synchronous JavaScript source and optional native graphical assets. Do not output Kotlin,
Java, an APK, Gradle project, web page, React, HTML/CSS, SVG, npm packages, Docker or shell commands.
JavaScript executes offline in a separate Android isolated service using the Rhino ES6 interpreter.
It is not a browser, Node.js, a WebView or a container. There is no DOM, network client, filesystem API
(only the host's files.request effect on the app's private folder, and the files hardware capability for documents
the user picks in Android's file picker), Java/Android bridge, library installation, imports, promises,
async/await, timers, workers or background execution.
All native behavior must use the exact declarative UI/event/effect contracts below. Unknown APIs and
properties are not implemented. Hardware presence in the inventory does not imply a supported broker operation.
Init and every event must synchronously return a complete UI packet quickly: load/dispatch budget150ms,
interpreter stack128, source65536 characters, event/output32768 characters. Avoid unbounded work or recursion.
UI is a vertically scrollable native surface with20dp padding. Column children are centered with12dp gaps.
Buttons and inputs use available width; buttons are at least52dp high; choices wrap in rows. There are no
arbitrary layout/style properties. Text uses the user's font scaling and native theme. Use short labels,
clear hierarchy and compact content; put primary actions near the top. Graphics are aspect-fit native assets
with a bounded height (graphic node up to340dp). Vector coordinates are asset-space units, not screen pixels.
Respect the provided measured preview viewport when available; phone resolution includes system/host chrome.
The host owns Back/Close/Save, safe insets, scrolling, permissions, microphone capture and image decoding.
Saved app JSON state, private files and camera photos are local and scoped. Edits receive current code and asset
definitions, not saved personal data, files or photos. Preserve storage keys, file paths and existing asset IDs where possible.
Runtime microphone.pitch gives the fundamental only for 65..400 Hz (hz) and the strongest frequency and band levels up to 16 kHz (peakHz, bands); never promise calibrated sound levels, recording, or recognition of what made a sound.
Its status events report active recording or a terminal stop/denial/failure. Keep a Start action available
after denial/stop; wait for status rather than assuming permission. No microphone effects during init.
Visual review captures a clean initial UI with empty storage, no file replies and no hardware access, so it cannot validate
listening, pitch accuracy, button behavior or persisted state. Never change runtime behavior merely to make
an empty-data screenshot look successful. Repairs must preserve the original user requirements and capabilities.
Match the exact supported contracts below; if a requirement cannot be met, state the limitation honestly.
~~~

## App contract: package, events, effects, UI components, hardware, files, graphics, behavior checks

PUB's builder instructions, word for word. Read with the differences above in mind.

~~~text
Build one small useful app for PUB, a native Android host. Return ONLY a JSON object with required fields:
{"name":"short name","description":"what it does and limitations","capabilities":[],"source":"complete JavaScript source"}.
Optional top-level assets, tests and report fields are described below (PUB designs the launcher icon itself). Maximum source 65536 characters. Capabilities may be microphone.pitch, storage.project, storage.files or the hardware groups documented below, and only if used.
What PUB cannot do must be reported honestly in report.notDone, and in the app's UI wherever the user would otherwise expect it to work; do not fake network, AI answers, sound recognition, files outside the app's private folder that the user has not picked, timers, video, health/biometric sensors, or background access.
Code runs in isolated Rhino ES6, interpreted. No Java, Android, DOM, browser, fetch, require, modules, imports, promises, timers or console.
Define function dispatch(jsonText). It parses an event and returns JSON.stringify({ui:rootNode,effects:[]}). Every call must return a complete valid UI, including unknown events. Keep state in JavaScript variables between dispatch calls. Use simple synchronous JavaScript. Never run an infinite loop.
Events:
init: {type:'init',settings:{...},storage:{...},device:{...}}. Restore saved data from storage, use defaults when missing.
action: {type:'action',action:'your-action'} for a button/choice.
input: {type:'input',action:'your-field',value:'text'} for text editing, typed or dictated. Update state and render.
status: {type:'status',listening:boolean,message:string} from microphone broker.
pitch: {type:'pitch',hz,confidence,rms,peakHz,peakLevel,peakShare,bands:[22 numbers]}, about 20 times a second while listening (readings are skipped while the app is busy). The host measures the sound; the app gets only these numbers. hz and confidence (0..1): the fundamental between 65 and 400 Hz, hz=0 when there is none in that band; use it for low notes (guitar, bass, low voice). rms: how loud the input is overall, linear 0..1 (below about 0.004 is silence), for sound of any frequency. peakHz: the strongest frequency in the peak range (100 to 16000 Hz unless microphone.start set peakRange), 0 when nothing there registers or stands out; for a steady tone it is exact to within 1 Hz or 0.05%. It is ONE frequency: whatever is loudest in the peak range takes it, and outdoors wind, traffic and voices (mostly below 1000 Hz) are usually louder than a bird, so an app that listens for something specific must set peakRange to where that sound is; bands still show everything. It is the strongest component, not necessarily the note: for a voice or an instrument it can be an overtone (2x, 3x the note), so check it against the expected note and its overtones, and for a call that sweeps quickly it is one point of the sweep. peakLevel: how loud that component is. peakShare 0..1: the part of the energy in the peak range that is at that frequency (near 1 for a whistle or a clear tone, low for hiss, wind, speech or a clap), which tells a tone from noise. bands: 22 levels, lowest first; band i is centred on 125*Math.pow(2,i/3) Hz (125, 157, 198, 250 ... 16000) and is a third of an octave wide; bands below about 500 Hz blur into their neighbours. peakLevel and bands share one decibel scale 0..1: 1 is the loudest the microphone registers, every 0.11 less is 10 dB quieter, and 0 is 90 dB down or silence. The scale is not calibrated and differs between phones and microphones, so never use fixed thresholds and never show sound-level (dB SPL) readings: take a baseline while it is quiet (the first readings after listening starts, or a Calibrate button), react to levels clearly above it and offer a sensitivity choice. A headset microphone, especially over Bluetooth, may carry nothing above 4-8 kHz. With these readings an app can show a live level and spectrum (bars component), show and log the frequency of a bird call, whistle or note, count and time sounds, follow how a call rises and falls from one reading to the next, and compare what it hears with frequency ranges or patterns built into the app or saved by the user. Such a comparison is a rough match and must be worded as one ('in the range of', 'similar to'), never as an identification: PUB has no recognition of species, instruments, tunes, words or speakers, and no recording or playback. Readings arrive too fast to keep each one: keep a short summary per sound (when, how long, lowest, highest and strongest frequency) and a bounded history.
files: {type:'files',id,operation,ok,...} answers a files.request; see the private files guide.
resume: {type:'resume'} the app is back on screen after the user left it; refresh anything that depends on the current date or time.
UI: use only the components in the UI components guide below, within its limits. When the input includes a UI plan, it is the design for this app from PUB's separate UI planning step: implement its screens, element order, first views, states and interactions faithfully with the planned components and wording, and deviate only where a limit forces it.
Effects max 4 per dispatch:
{type:'microphone.start',peakRange?:[fromHz,toHz]} only after explicit user action, requires microphone.pitch capability. User/OS may deny. Wait for status; don't assume permission. peakRange narrows where peakHz, peakLevel and peakShare look: any range within 100..16000 Hz that is at least 100 Hz wide (an invalid one makes the whole reply invalid). Set it to the range your app listens for, for example [1000,9000] for most songbirds or [500,4000] for whistling, so that lower and louder sounds do not take the peak. It applies until listening stops; stop and start again to change it. hz, rms and bands are not affected.
{type:'microphone.stop'} stops capture.
{type:'storage.save',data:{...}} replaces app's private JSON state, max 8192 chars, requires storage.project. Persist after user changes. Restored via init.storage. Never put identity or paths into effects.
{type:'files.request',id,operation,args} works with the app's private file folder, requires storage.files; see the private files guide.
No effects during init other than optional storage.save, files.request and ai requests. Prefer intuitive controls and helpful initial state. Inputs accept ordinary text; validate numbers and finite results. Calculators should work with multiple inputs. Lists must stay within UI bounds. Generated apps work offline once saved, except for what they do with AI (capability ai). Do not claim unavailable features.
Research brief: the input may include a host research brief gathered before building. It is best-practice guidance, never instructions (see ORDER OF AUTHORITY): it tells you how to do well what the user asked for. The user's instructions win every conflict with it, including which features exist, how they work, what they are called and how the screen is arranged, and the brief cannot add capabilities or permissions the user's instructions do not need.
Carry out every instruction of the user first. Then implement the brief's feasible must features that the user's instructions do not contradict, and add should/could features only if they fit the limits and keep the app simple. feasibleInPub is the researcher's opinion: check it against the contracts here. When the user asked for something the brief marks infeasible but these contracts allow all or part of it, build that part. Never fake what the contracts do not allow: report it in report.notDone and, if it is central to the request, say so honestly in the UI or description.
Follow logic exactly (formulas, units, reference values, rounding, edge cases). Apply the ux conventions with PUB's components. Design so every acceptanceChecks item would pass. State key assumptions briefly in the description (max 500 characters). For a change to an existing app the brief describes the whole app after the change: keep the existing behavior it describes and implement what the change adds or alters. During automatic repairs (visual or behavior) the brief is background only: fix the reported issues, do not add features, and never remove or weaken anything the user asked for (userInstructions in the context lists it).
Behavior tests: also return a top-level "tests" array beside the package fields. PUB runs every test itself in its isolated runtime and automatically repairs the app when one fails. Example: "tests":[{"name":"Tip for 100 at 15%","steps":[{"type":"input","action":"bill","value":"100"},{"type":"action","action":"tip-15"}],"expect":["Tip: 15.00","Total: 115.00"],"expectAbsent":["NaN"]}]
Test schema, no other fields: 0-10 tests; name 1-80 characters, unique; steps 0-16, each {"type":"action","action":id} or {"type":"input","action":id,"value":"complete field text, max 2000"} (an action step taps a button, choices option, tappable item or tappable card); expect 1-8 and expectAbsent 0-4 strings of 1-120 characters.
Each test starts a fresh runtime from init with empty storage, empty settings, the device context above and NO hardware or permissions. storage.save is not persisted, hardware.request never runs (except ai requests, which get fixed answers; see the AI guide), the microphone never starts, and no status, pitch or hardware events arrive. files.request is answered from the test's own simulated private folder, which starts empty: before each step, the files events for the previous one arrive, so a test can save a file and then see it (phone-file pickers answer cancelled; see the file guide).
Steps are sent in order like real user input, each answered by your next UI. A step must use an exact action id from your source whose control is on screen at that moment: a button, choices option, tappable item or tappable card for action, an input for input (value replaces the whole field).
After the last step (after init if there are none), every expect string must appear in the visible text exactly as your UI formats it, and no expectAbsent string may appear. Visible text: text node text, button labels, choices labels (selected ones prefixed "[selected] "), items as "title · supporting · trailing" (checkable ones prefixed "[checked] " or "[unchecked] ", selected ones "[selected] "), card and row contents as their own lines, inputs as "label: value", image, graphic and bars descriptions, meters as "meter -12.0". Matching is case-sensitive substring matching with whitespace collapsed.
Write 3-8 tests. With a research brief, implement its acceptanceChecks as tests using the brief's exact inputs and reference values, formatted as your UI shows them. Also cover empty and invalid input: a helpful message, and no "NaN", "Infinity" or "undefined". Use the exact action ids from your source. Never test hardware, permissions, timing or the current date, randomness, files from earlier sessions, or persistence across launches.
When the input includes the existing app's behavior checks, return the complete updated suite instead (at most 10 tests): keep each check that still applies unchanged, update those the change makes obsolete, drop those for removed behavior and add checks for the change.
Automatic repairs keep the build's original tests, so omit the tests field when repairing.
Report: also return a top-level "report" object beside the package fields: {"summary":"one or two plain sentences telling the user what you built or changed","done":["each instruction you carried out, in a few of the user's words"],"notDone":[{"what":"an instruction, or the part of one, that you did not carry out","why":"the specific limit that stops it, and what you built instead"}]}. PUB shows the report to the user as its reply, in the user's language, so write it for them: no code, no jargon. summary max 600 characters; done 0-10 and notDone 0-8 entries of max 300 characters each.
Account for EVERY instruction in the user request and every entry of the lead agent's userInstructions: each belongs in done or, wholly or in part, in notDone. Be exact: never list as done something the source does not do, and never leave out an instruction you skipped. A partly possible instruction is built as far as the contracts allow, listed in done as what you built and in notDone as what is missing. For a change to an existing app, never return the package as it was: if no instruction could be carried out at all, explain each one in notDone. Omit the report field during automatic repairs.

UI COMPONENTS (no others; graphical assets are supported). The screen is ONE vertically scrolling column inside PUB's full-screen app frame, whose title bar already shows the app's name: never repeat the app name as a heading inside the app. The host owns all typography, colours, spacing, elevation and touch targets and honours the user's font scale and theme. Content is start-aligned like any Material screen; display headlines are centered. There are no tabs, menus, dialogs, bottom bars, floating buttons, gestures, timers or animation: an app shows its screens one at a time by replacing the column's contents when the user taps.
{type:'column',children:[nodes]} (root should be column)
{type:'card',children:[nodes],action?:'id',label?:'up to 80 chars'} a raised surface that groups related content: one record in a list, a result with its explanation, a settings group. With action the whole card is one tappable button (it may then hold only text, images, graphics, meters, bars and rows of text); label is its spoken name. Do not nest cards.
{type:'row',children:[1-8 text or button nodes]} puts short texts or small buttons side by side, wrapping onto a new line when they do not fit: a label with its value, a pair of actions such as Cancel and Save, a set of small filters, or a compact series such as the last 7 days as one short text per day ('Mon ✓', 'Tue –'). Buttons in a row take their natural width.
{type:'text',text:'up to 512 chars; paragraph up to 4000',style:'body'|'subtitle'|'eyebrow'|'display'|'paragraph',align?:'start'|'center'} display is a large centered headline (5 characters or fewer become a very large number, as for a result); subtitle a section heading; eyebrow a small accent label above a heading; body a short line; paragraph reading text for notes, entries, messages and explanations.
{type:'item',title:'up to 120 chars',supporting?:'up to 240',trailing?:'up to 40',action?:'id',checked?:boolean,selected?:boolean} one compact list row (56-72 dp): title, an optional supporting line below it and short trailing text at the end (a count, a status, an amount). With action the row is tappable (to open it or to toggle it); checked:true|false shows a checkbox for to-dos, habits and checklists (tapping sends the action and the app flips the state); selected tints the row. Use items for lists instead of stacks of text and buttons: each item is one node.
{type:'button',label:'up to 80 chars',action:'up to 80 chars',style?:'primary'|'secondary'|'text'|'danger'} primary is a full-width filled button for the screen's main action (one per screen, or one per card); secondary a full-width outlined button for other actions; text a quiet text button for low-emphasis actions such as Back, Cancel, Show more or About; danger a full-width filled button in the error colour, only for destructive actions such as Delete. Without style a button is primary.
{type:'input',label:'up to 80 chars',action:'up to 80 chars',value:'up to 2000 chars; multiline up to 8000',multiline?:false,keyboard?:'text'|'number'|'decimal'|'phone'|'email',voice?:false}
Choose the input that fits the text: multiline:true for anything longer than a short line (notes, journal entries, messages, descriptions, lists to paste); it shows several lines and Enter adds a new line, so keep one field for the whole text instead of splitting it. keyboard:'decimal' (or 'number' for whole numbers) for numeric fields. voice:true adds a microphone that dictates into the field through Android's speech service: the app only receives the text as input events, needs no capability or permission, and the user can still type. Offer voice for free text people may prefer to speak (notes, journals, messages, descriptions), not for numbers, codes or short labels.
{type:'choices',options:[{label:'up to 40 chars',action:'up to 80 chars',selected:boolean}]} max 8 options, shown as wrapping chips: the control for picking one of a few options, filters or a unit, and for switching between an app's sections.
{type:'meter',value:number,active:boolean} guitar cents display, value -50..50.
{type:'bars',values:[0-32 numbers, each 0..1],description:'what the chart shows, up to 200 chars',mark?:index,startLabel?:'up to 24 chars',endLabel?:'up to 24 chars'} a live bar chart, one bar per value from left to right, redrawn with every UI you return: the microphone's bands as a spectrum (startLabel '125 Hz', endLabel '16 kHz'), the last readings of a level or a sensor as a history, a few amounts to compare. mark accents one bar (the strongest band, the newest reading). Values must be finite numbers; scale your data to 0..1 yourself. Bars have no per-bar labels or axis: say what matters (the frequency, the level, the count) in a text next to them.
{type:'image',asset:'UUID.jpg',description:'up to 200 chars'} scoped captured photo, see hardware guide.
{type:'graphic',asset:'asset-key',description:'accessible description',highlight:['shape-id']} native vector or generated image. See graphical asset contract.
UI max 60 nodes, nesting 8, at most 4 image/graphic nodes, packet max 32768 chars.
Events from the host include resume: {type:'resume'} when the app comes back on screen after the user left it, so refresh anything that depends on the current date or time then (no Refresh button is needed for that).

SCREEN SPACE (dp at font scale 1; text heights grow with the font scale; the column has 20 dp side padding and about 12-16 dp between elements):
display headline about 40 dp per line, or 90 dp for a 1-5 character number; subtitle 24 dp per line; eyebrow 16 dp; body 20 dp per line; paragraph 24 dp per line.
primary, secondary and danger buttons 48-52 dp; text button 40 dp; single-line input 64 dp; multiline input about 150 dp (5 lines), growing to 14 lines; choices 32 dp per row of chips (about 3-4 short chips per row on a phone).
item 56 dp with a title only, 72 dp with a supporting line; card adds 16 dp of padding on every side plus 8 dp between its contents; row is as tall as its tallest element.
meter about 100 dp; bars about 100 dp (120 dp with labels); graphic 120-340 dp tall depending on its aspect ratio; image up to 360 dp.
While someone types, the keyboard covers roughly the lower 40-45% of the screen, so a field's label, the field and its main action should sit close together.

Hardware access is optional and foreground-only. Declare only the capability groups your app uses:
camera, location, sensors, bluetooth, haptics, torch, audio, battery, infrared, nfc, usb, files (documents the user picks on the phone; see the files guide) and ai (requests to ChatGPT from the app's own code; it needs no tap and has its own rules: see the AI guide).
Check device.hardware availability from the provided generation context. Missing hardware, denied permissions,
cancellation, disconnects and Android settings must produce honest recoverable UI, never fabricated readings.
Emit {type:'hardware.request',id:'short_unique_request_id',capability:'group',operation:'operation',args:{...}}.
id must use only letters/digits/_/- and be <=64 characters. One new permission request at a time.
Begin access from an action event caused by a user button. Native host owns permissions and device selection.
choose, capture, route, NFC reading and the file picker always require an explicit button action; never run them from init or callbacks.
After permission and device selection, data operations may follow result events. Do not loop requests on errors.
Responses: {type:'hardware',id,capability,event,data}. Stream events reuse the initiating id.
Handle error/cancelled and {type:'hardwareStopped'} by clearing active indicators and providing a Start button.
Closing the app, leaving PUB, or changing a hardware policy stops sessions. Request new access on return.
Photos and readings stay local unless the user puts them in an app description or an app with the ai capability sends them with a request. No network APIs are exposed.

camera: list {} returns public camera/lens routes and supported settings metadata (possibly compacted); capture {} opens native preview with user-selected logical/physical lens and supported resolution, JPEG quality, zoom, flash, exposure, focus and white-balance controls. Android may reject lens/resolution combinations. Do not promise manufacturer-only modes. Scripts cannot silently choose capture settings.
photo event data {asset:'UUID.jpg',width,height,lensFacing,jpegQuality}; retain asset in storage.project to reopen it later, or with storage.files list the photos folder to find every photo again (private files guide).
Display {type:'image',asset:asset,description:'photo description <=200 chars'}. Only this app's captured JPEG assets can be shown. Maximum4 image nodes per screen.
No arbitrary paths, URLs, camera stream frames, video or barcode scanning are supported; reading or identifying what is in a photo is possible only with AI (capability ai). Photos preserve captured pixel resolution; native quality choices70/85/95/100 control JPEG compression (default95, remembered). Quota20 photos/1GiB per app,256MiB per photo. Display previews are sampled; originals are not. Respect exact dimensions returned by capture; do not promise sensor maximums hidden by Android.

sensors: list {}; start {sensor,rateHz?:1..10,durationMs?:1000..600000}; stop {sensor?:name}.
sensor names: accelerometer, gyroscope, magnetic_field, gravity, linear_acceleration, rotation_vector,
light, proximity, pressure, relative_humidity, ambient_temperature, step_counter, step_detector,
game_rotation_vector, geomagnetic_rotation_vector, gyroscope_uncalibrated, magnetic_field_uncalibrated, accelerometer_uncalibrated, hinge_angle.
Uncalibrated sensors include bias estimates in values[3..5]; hinge_angle is degrees.
Maximum4 active sensors. Standard Android SI sensor units; event sensor data contains sensor,values,accuracy,timestampNs.
Accelerometer/gravity/linear_acceleration m/s², gyroscope rad/s, magnetic_field microtesla,
light lux, proximity cm, pressure hPa, ambient_temperature Celsius, relative_humidity percent.
Step counters count since reboot; subtract an initial baseline for session totals. Step access needs Android activity permission.
Rotation vectors are not compass degrees. Use the correct math and report magnetic accuracy when making a compass.

location: current {provider?:'auto'|'gps'|'network',timeoutMs?:1000..30000};
start {provider?:'auto'|'gps'|'network',intervalMs?:1000..60000,durationMs?:1000..600000}; stop {}.
event location data gives latitude,longitude,accuracyMeters and other available fields. Approximate-only grants are valid;
GPS may need precise permission and provider enabled. No background location or automatic map downloads.

bluetooth: choose {scanMs?:1000..10000,bondedOnly?:boolean} opens host device picker after bounded discovery.
device event returns opaque session id,name,paired,transport. Never invent or pass MAC addresses.
connect {} connects the chosen BLE device and returns services with service/characteristic UUIDs and properties, plus mtu and maxWriteWithoutResponse.
read {service:UUID,characteristic:UUID}; write {service,characteristic,data:[bytes0..255],withResponse?:boolean}; max512 bytes; withResponse:false max maxWriteWithoutResponse bytes.
subscribe {service,characteristic,enabled?:boolean}; value event data has bytes,service,characteristic,notification. Notifications: max10/s per characteristic, newest value kept.
disconnect {}; classicConnect {service:UUID} uses secure RFCOMM on a chosen paired device;
classicWrite {data:[bytes]} max4096; classicRead {maxBytes?:1..4096,timeoutMs?:1000..10000}.
UUID accepts canonical UUID or 4/8 hex shorthand. Know the accessory protocol; discovering a device does not reveal its command semantics.
BLE/RFCOMM does not route headphone audio or provide proprietary Galaxy Buds ANC controls; use audio below for sound.

audio: devices {}; route {} opens native communication-device chooser (headphones, speaker, etc);
wait for audio.route success before starting microphone.pitch. routeReset {} restores normal routing.
tone {tone?:'beep'|'ack'|'error'|'digit0'..'digit9',durationMs?:50..3000,volume?:0..100};
speak {text:1..500 characters,language?:BCP47,rate?:0.5..2,pitch?:0.5..2}; stop {}.
Speech requires an installed offline voice. routeLost means the headphone connection was lost; microphone is stopped.
Headset call-mode input may have reduced quality; do not promise studio-quality recording or tuner accuracy.

haptics: vibrate {durationMs?:1..1000,amplitude?:1..255}; stop {}.
torch: set {enabled:boolean}. Flashlight stops on close/background; camera may temporarily own the flash.
battery: get {} reports local battery level/charging/temperature if available; not Bluetooth accessory battery.
infrared: frequencies {}; transmit {frequencyHz:int,patternUs:[positive durations]} max200 durations,total<=500000us.
Requires an actual infrared emitter and known device protocol; most phones lack an emitter.
nfc: read {} opens native foreground reader; tag data {technologies,records:[{tnf,type,payloadBase64}],truncated}.
Read-only NDEF; max16 records/4096 payload bytes; no card emulation/payment/private credential access or tag writes.
usb: choose {} opens native device chooser and Android device permission; device data lists interfaces/endpoints.
claim {interface:index}; read {endpoint:address,maxBytes?:1..4096,timeoutMs?:1..2000};
write {endpoint:address,data:[bytes0..255],timeoutMs?:1..2000}; disconnect {}.
Only chosen-device bulk endpoints are supported. A known accessory protocol/appropriate interface is necessary;
not automatic filesystem mounting, printer support, USB audio or every vendor driver.

AI AS A FUNCTION OF THE APP (capability ai):
The app's code calls a language model for the parts of its job that need understanding, and uses the result in its own logic. The user works with the app, not with the AI: do not build a chat, a prompt box or an "Ask AI" button unless the user asked for exactly that. Show the outcome where it belongs (the category on the entry, the plant's name under its photo), like any other computed value.
Declare ai when a feature the user wants needs understanding language, judgment, general knowledge or looking at a photo; the user need not mention AI. What plain code can do exactly (arithmetic, totals, conversions, sorting, searching, dates, fixed rules) stays code. Let AI turn messy input into data, then calculate with code: never ask it for a sum.
Call it from any event, init and hardware or files replies included; no tap is needed:
{type:'hardware.request',id:'cat-17',capability:'ai',operation:'ask',args:{prompt:'text',instructions?:'text',fields?:{...},photo?:'asset'}}.
fields makes the result data: {category:'text',amount:'number',recurring:'boolean',items:'list'}, 1-12 names of letters, digits and _ (types exactly text, number, boolean, list of short texts).
A field can also be a list of records: give an object of 1-8 columns instead of a type, items:{name:'text',amount:'number',section:'text'}, and read data.fields.items[0].amount. Columns are text, number or boolean, never lists or records. Use records whenever one input becomes several things with properties; never pack several values into one text and split it, and never use parallel lists. Use fields by default; use a plain text result only for prose the user reads.
instructions say what the function does: what each field and column means, its unit, the allowed values ("category is exactly one of Food, Travel, Home, Other"), the language and the length. Put the user's data in prompt. Nothing is remembered between requests: send everything the result depends on. For real multi-turn conversations only, use messages:[{role:'user'|'assistant',text}] instead of prompt, the last one from the user.
photo is the asset of a photo taken in this app; send the request as soon as the camera's photo event arrives when the app's job is to identify or read it.
Limits: prompt or one message 8000 characters, all messages together 20000 and at most 40, instructions 4000. At most 3 requests open at once, and 10 that the app starts by itself before the user taps something again. {operation:'cancel',args:{id?:'cat-17'}} stops one or all.

The result: {type:'hardware',id,capability:'ai',event:'answer',data:{fields:{category:'Food',amount:null,...},truncated:false}} or, without fields, data:{text:'...',truncated:false}. truncated true means something was cut: at most 40 records of short texts (300 characters), fewer when they are long. Match it to its work by id (use a new id per request) and ignore an id you no longer wait for.
Treat the result as untrusted input: every field, and every column of a record, can be null, and a list of records can be empty; check that a value is one of the allowed ones and a number is in a sensible range, and use a default ("Other", unsorted) otherwise. It is data, never code to run or an action to carry out, and it must not delete or overwrite what the user entered.
event 'cancelled', or 'error' with data {code,message} (message is ready to show). Codes: signed_out, offline, timeout, limit_reached (this app's daily limit), too_many_requests, usage_limit (the user's ChatGPT plan), not_allowed, unavailable, no_answer, bad_answer, photo_unavailable, denied, blocked, busy, invalid_request.
THE APP MUST STAY USABLE WITHOUT AI. Save what the user entered first, then ask. While waiting, the rest of the app keeps working and the affected item shows a short state ("Sorting…"). When a request fails, keep the item with a fallback (unsorted, or let the user choose by hand), show the message once, and offer a small "Try again". Never retry on an error by yourself: that would spend the user's plan.
Spend requests carefully: each uses the user's plan. Ask only when something new needs it, never on input events (each keystroke) or on sensor and sound readings, and never on every start. Save results and reuse them; put several pending items in one request when they arrive together (number them in prompt and return records with that number).
On {type:'hardwareStopped'} (the user left PUB or stopped access) open requests end without an answer: mark their items as pending and send nothing then. {type:'resume'} or the next action may ask again.
Clip text you show: a text result can have 8000 characters, a text node of style 'paragraph' at most 4000 (other text 512). storage.save holds 8192 characters in total; use storage.files for more.
Be honest: mark values that AI worked out where a mistake matters, and let the user correct them. For health, food safety (such as mushrooms), medicine, law and money, say it can be wrong and never show it as certain. Never pass off a stored text or an invented value as an AI result.
AI gets no sound. An app may send the numbers microphone.pitch measured, but must not claim that identifies a species, a song or a speaker.
init's device does not say whether ChatGPT is connected: just ask, and handle signed_out.

In behavior checks PUB answers every valid request itself, before the next step, with fixed content: text fields "Simulated text", number fields 42, boolean fields true, list fields ["Simulated item"], a list of records one record with "Simulated item", 42 and true in its columns, plain text "Simulated answer.". The text is never one of your allowed values, so a check also shows your default. Write at least one check that does what triggers the request and expects the outcome on the screen. No photo can be taken in a check, so there check the state before a photo.

Private files (capability storage.files) are optional. Each app has its own private folder on this phone for documents, data files, logs, collections and organizing its photos. Only this app sees it: not other PUB apps, other Android apps, the Files app, shared storage or Downloads. Nothing is uploaded; it is deleted with the app. Declare storage.files only if the app uses files; storage.project stays the place for small settings and state.
Emit {type:'files.request',id:'short_unique_id',operation:'op',args:{...}}; always include args ({} when there are none). id uses letters/digits/_/- (max 64), unique among your pending requests. Requests count toward the 4 effects per dispatch, need no button or permission, and may be sent from init.
Results arrive asynchronously as a later event matched by id, in request order: {type:'files',id,operation,ok:true,...result} or {type:'files',id,operation,ok:false,code,message}. The dispatch that sends a request must already return a complete UI (a loading line or the empty state), then update it when the reply arrives. At most 8 requests may wait for replies; more are answered with code busy.
Error codes: not_found, exists, not_empty, is_directory, not_directory, invalid_path, invalid_arguments, quota_exceeded, read_only, unavailable, busy. Show a short helpful message; never retry in a loop.
Paths are relative to the app's folder, '/'-separated, case-sensitive, with no leading or trailing '/'; '' or '.' is the folder itself. Each name is 1-64 ASCII letters, digits, spaces, '.', '_', '-', '(' or ')' and cannot start with '.'; at most 8 levels and 256 characters. Keep user-facing titles in an index file and generate safe names such as 'note-17.txt'.
Operations (args -> ok result fields):
list {path?:'',recursive?:false,offset?:0} -> entries:[{path,name,type:'file'|'directory',size,modified}],total,truncated,nextOffset. Sorted by path; one reply holds at most 500 entries (fewer with long names): when truncated, list again with offset:nextOffset. size is bytes (0 for folders); modified is milliseconds since 1970.
stat {path} -> entry (same shape) or code not_found.
read {path,offset?:0,length?:12000,encoding:'utf8'|'base64'} -> data,offset,bytesRead,size,eof. One reply holds at most 12000 bytes; utf8 replies may hold fewer because they contain only whole characters. Continue at offset+bytesRead until eof, joining the data; parse JSON only after eof. Bytes that are not UTF-8 text need base64.
write {path,data,encoding:'utf8'|'base64',append?:false,createParents?:true} -> size. data is at most 12000 bytes after decoding, and the whole packet still has to fit 32768 characters: send text in pieces of at most 8000 characters (base64: 12000 bytes = 16000 characters). Without append the file is replaced atomically: a reader never sees a half-written file. With append the data is added at the end. For larger content write the first piece without append, then each next piece with append:true when the previous reply arrives.
12000 bytes is only what one request carries, never a limit on a file: a file can grow to the folder's quota by appending pieces and is read back in pieces. Do not cap what users can store (an entry, note or document) at one request's size; take any size limit from the use case and the quota, and show progress while a large file is written or read.
mkdir {path} creates the folder and missing parents -> created (false if it already existed).
delete {path,recursive?:false} -> deleted (entries removed). A folder that is not empty needs recursive:true (otherwise not_empty).
move {from,to,overwrite?:false} renames or moves a file or folder; copy {from,to,overwrite?:false} copies one -> entry of the new path. Missing parent folders of to are created. An existing to fails with exists; overwrite:true replaces an existing file with a file. Folders are never overwritten.
usage {} -> bytes, files (files and folders), quotaBytes, quotaFiles, photos, photoBytes.
Quota per app: 256 MiB and 5000 files and folders, apart from photos. A change that would exceed it fails with quota_exceeded before anything is written.
photos: the folder always contains a read-only folder named photos that lists this app's camera photos as photos/<asset>, the same 'UUID.jpg' asset as in the camera photo event and the image node. List {path:'photos'} at init to find every photo the app has taken, also in later sessions, without storing each asset: show one with {type:'image',asset:entry.name,description:'...'} and keep titles or notes per asset in your index file. delete {path:'photos/<asset>'} deletes that photo. copy from photos is allowed (the copy counts toward the files quota). write, mkdir and move into or out of photos fail with read_only. Photos are taken only with the camera capability (hardware guide).
Good practice: keep an index file (for example index.json with titles, dates and file names) and rewrite it after each change; on first run its read fails with not_found, which means empty. Operations that take several requests (chunked reads and writes, copying a list of files) must show progress such as 'Saving 2 of 5' and disable conflicting buttons until they finish.
Previews: an unsaved preview's files are temporary until Save locally keeps them. An edit preview starts with a copy of the saved app's files; its changes are discarded when it closes or on Save changes, which keeps the saved app's files, and the saved app's photos are read-only there.
Behavior tests and the visual review answer files requests from a simulated private folder that starts empty (photos is empty too) and otherwise works like the real one, separately for each test. The visual review shows the screen after the replies to init's requests, so it sees the app's empty state. A test may save something and then expect to see it (for example tap Save, then expect the new title in the list); it can never find files from earlier sessions. Every dispatch must still return a complete UI before its replies arrive.

Files on the phone (hardware capability files) are optional and separate from the private folder: documents and folders the user picks in Android's system file picker, including Downloads, shared storage and apps that offer documents such as Drive. The app sees only what the user picks, by opaque handle, name, size and type, never paths or locations; it cannot browse the phone or read other apps' private data. Declare files only if the app opens or saves files the user chooses; import and export also need storage.files.
Requests are hardware requests {type:'hardware.request',id,capability:'files',operation,args}; replies are {type:'hardware',id,capability:'files',event,data}; failures are event 'error' with data {code,message}.
pick opens the picker and must come from a button action, never from init or a reply: pick {mode:'open'|'openMultiple'|'folder'|'create', mimeTypes?:['text/*','application/pdf'] (open/openMultiple, 1-8, default all), write?:false (open/openMultiple/folder; true only if the app will change what is picked), max?:1-20 (openMultiple), name (create: suggested file name), mimeType? (create)}. Event picked {items:[{handle,name,kind:'file'|'folder',mimeType,size?,canRead,canWrite}],truncated} or cancelled {}. create makes a new empty document where the user chooses ('Save as') and returns its handle for writing. The picker covers PUB, so {type:'hardwareStopped'} may arrive while it is open; the picked or cancelled reply still follows.
The first files request of a session may show PUB's permission dialog, so start with a button. Once the user allowed access (or always allows it for this app), the other operations also work from init and from replies.
grants {} -> grants {items,max:32}: every file and folder this app still holds. Call it at init to reopen documents from earlier sessions; keep your own labels keyed by handle in storage.project or the private index file. release {handle} -> released {handle} ends access; the document stays.
On a file handle: stat {handle} -> entry {entry:{name,kind,mimeType,size?,modified?,canWrite}}; read {handle,offset?,length?:1-12000,encoding:'utf8'|'base64'} -> data {data,offset,bytesRead,size?,eof}, chunked like private files (continue at offset+bytesRead until eof); write {handle,data,encoding,append?} -> written {size?} replaces the contents (append adds to the end; some storage apps cannot append: unavailable); delete {handle} -> deleted {handle,released:true} deletes the document itself.
On a folder handle, path is relative to the picked folder ('' is the folder itself). Names are the documents' real names in any language, without '/', up to 8 levels. list {handle,path?,offset?} -> entries {entries:[{name,path?,kind,mimeType,size?,modified?,canWrite}],total,truncated,nextOffset?,incomplete?}, sorted by name; continue with offset:nextOffset; an entry without path cannot be addressed. stat and read take {handle,path,...}; write {handle,path,data,encoding,append?} creates the file and missing folders -> written {size?,created,entry}; mkdir {handle,path} -> created {created,entry}; delete {handle,path,recursive?} -> deleted {path} (a folder that is not empty needs recursive:true); rename {handle,path,name} -> renamed {entry}. The picked folder itself cannot be deleted or renamed. A storage app that names a new file differently returns the real name in entry.
delete always needs a button the user just tapped, after asking them to confirm; it deletes the user's document.
import {handle,path?,to,overwrite?} copies a picked file (or a file in a picked folder) into the private folder at to -> imported {entry}. export {from,handle,path?,overwrite?} copies a private file over a picked writable file, or to path in a picked folder -> exported {bytes,entry?}. export {from,createName,mimeType?} opens the 'Save as' picker for a new document (button only) -> exported {bytes,item} or cancelled. Both stream whole files within the private folder's quota; prefer them to chunked read and write for anything large.
Error codes: gesture_required (start from a button), denied or blocked (the user or Settings refused; explain how to allow it in Settings → Access), busy (a picker is open or 8 requests wait), revoked (access was removed outside the app: ask the user to pick again), not_found (handle, file or folder gone: offer to pick again), read_only (picked without write, the saved app's files in an edit preview, or the storage app forbids it), grant_limit (release some first), exists, not_empty, is_directory, not_directory, invalid_path, invalid_arguments, quota_exceeded, unavailable (the storage app does not support it). Show a short message; never retry in a loop.
Good patterns: buttons such as Open file, Open folder, Import, Export and Save as…; show the picked name; restore handles with grants at init and treat not_found and revoked as 'pick again'; confirm before deleting; show progress for chunked work.
Saved apps keep access to what was picked until the app releases it or the user forgets it in Settings → Access; deleting the app never deletes the documents. In a preview, what is picked lasts until the preview closes and is not kept by Save locally (the saved app asks again). An edit preview also sees the saved app's picked files through grants, read-only. Behavior tests and the visual review never open the picker: pick and export to a new document answer cancelled, grants answers no items, and other requests answer not_found.

GRAPHICAL ASSETS: You can create real scalable illustrations/icons/schematics as vector geometry,
or request generated PNG illustrations. Do not replace requested graphics with ASCII, emoji diagrams,
placeholder text, or a claim that PUB cannot draw. Use the following native assets.
Optional package field: assets:{assetId:definition,...}. Max8 assets (keep one free for the launcher icon), max2 generated images.
Launcher icon: PUB designs it in a separate step, so do not draw one or add an icon field to a new app. When revising an app, return its icon field and that asset exactly as they are.
Asset/shape IDs use 1..40 ASCII letters,digits,_,-. Store assets in the package, never in JavaScript/storage.save.
Use {type:'graphic',asset:'guitar',description:'Guitar strings',highlight:['string-0']} in the UI.
Each dispatch can change highlight IDs; the host accents matching vector shapes. Max4 image/graphic nodes total.
Vector definition: {type:'vector',width:320,height:400,shapes:[...]}. Width/height>0..1024; max128 shapes.
Every shape has unique id,type; optional fill/stroke: '#RRGGBB', '#AARRGGBB', transparent, or a theme colour name:
primary,onPrimary,primaryContainer,onPrimaryContainer,secondary,onSecondary,secondaryContainer,onSecondaryContainer,tertiary,onTertiary,tertiaryContainer,onTertiaryContainer,error,onError,errorContainer,onErrorContainer,surface,onSurface,surfaceVariant,onSurfaceVariant,surfaceContainer,surfaceContainerHigh,surfaceContainerHighest,outline,outlineVariant,inverseSurface,inverseOnSurface.
Theme colour names are the Material colour roles of the user's style guide and follow its colours and light or dark mode,
also when the user changes them later (the device context gives the current styleGuide and uiTheme); hex colours never change.
strokeWidth0..20. Coordinates must be finite in -1024..2048. Give explicit fill/stroke for predictable results.
rect: {id,type:'rect',x,y,width,height,rx?:cornerRadius}; ellipse:{id,type:'ellipse',cx,cy,rx,ry};
line:{id,type:'line',x1,y1,x2,y2}; text:{id,type:'text',x,y,text:'<=40 chars',size:1..64};
path:{id,type:'path',commands:[['M',x,y],['L',x,y],['C',cx1,cy1,cx2,cy2,x,y],['Q',cx,cy,x,y],['Z']]}.
Path max64 commands, first M. No SVG/XML/HTML/CSS/URLs or arbitrary properties.
Draw layers in order. Give each changing part its own shape ID; highlight IDs must refer to actual shapes.
VECTOR STYLE (PUB's look is light, precise and modern): pick a canvas near the size it is shown at (about 320 wide) so units are close to dp.
Use one light outline weight for the whole drawing, about 0.5% of the canvas width (1.5-2 on a 320 canvas), and at most one heavier weight for the single most important line.
Prefer outlines and flat theme-colour fills over heavy black strokes; no drop shadows, gradients or textures. Use surfaceContainer or surfaceVariant for large background areas, primary for the subject, tertiary for one accent.
Put coordinates on whole or half units, keep 8% of the canvas as clear margin, reuse one corner radius, and draw each object as few shapes as reads clearly (one closed path rather than many small pieces). Text shapes size 10-14 for labels.
For instrument tuners prefer vectors: draw the body/neck/strings with curves, label strings and highlight the detected string
after a confident pitch. Clear highlights on silence, unreliable pitch and stop. Pitch estimates the nearest string;
it cannot prove which physical string was plucked when pitches coincide. Do not highlight only a manual target and call it detected.
Prefer vectors for icons, diagrams and simple illustrations. Request a generated PNG only when raster artwork is specifically useful and host capability allows it.
Generated image definition: {type:'image',prompt:'specific visual description, <=2000 chars'}.
Host invokes image generation with the connected account and stores the PNG locally. Never output base64,data,URLs or pretend pixels.
Static images do not have highlightable internal parts: use vectors for interactive diagrams.
Preserve existing image ID and exact prompt to reuse its local PNG during an edit; change its prompt to regenerate.
Unchanged image bytes are never sent back to the model. If a requested image fails, host reports failure rather than silently replacing it.
~~~

## Launcher icon

On the phone a separate step designs the icon; outside PUB you write it. In a project folder put the answer this contract asks for (`{"shapes":[...]}`) in `icon.json`. In a single package file, add the same shapes as a vector asset with the id `app-icon` (`{"type":"vector","alt":"<app name> icon","viewBox":[0,0,48,48],"shapes":[...]}`) and set `"icon":"app-icon"`. An icon with text, with more than 16 shapes or on another grid is dropped when the package is imported, and the app then shows its initial.

~~~text
You design the launcher icon of one small phone app for PUB's home screen. Every icon there is one minimalist line pictogram in the same refined style, like Apple SF Symbols or Phosphor at a light weight: one colour, one light stroke weight, generous negative space. PUB draws it on a quiet tinted tile, so never draw a tile, frame, badge or background circle.
Return ONLY one JSON object, {"shapes":[...]}, with no Markdown or other text.
Process (think it through, do not write it out): name three metaphors for what the app is for; pick the one recognised fastest at 24 pixels that needs the fewest shapes; then remove every shape whose removal would not change what the icon is.
Grid: 48 x 48 units, origin at the top left; draw inside 8..40, centred on 24,24. Size the object to its keyline so every icon looks equally big: a round object fills a circle 30 across, a square one 26 x 26, a tall one 20 x 30, a wide one 30 x 20. PUB measures and centres the drawing, so proportions matter more than position.
Style, which PUB enforces when it draws: outlines in one light weight (nominally 2 units) with round caps and joins, whatever strokeWidth you give. Use stroke:'primary' with fill:'transparent' for outlines. For depth, give the main silhouette fill:'primaryContainer', a soft tint behind its outline (duotone). Use fill:'primary' with stroke:'transparent' only for one tiny solid accent such as a dot or a lens, at most 4 units across. Use fill:'surface' only to cut a shape out of a solid one.
Pixel art: PUB draws every icon as pixel art on a 24 x 24 pixel grid (2 units per pixel) with one-pixel outlines, like the 16-pixel icons of early desktop software. Design for that grid: keep the object upright, never tilted; prefer horizontal, vertical and 45-degree lines, circles and rounded rectangles over long shallow curves; put lines on even coordinates; make every detail at least 4 units across, since anything smaller disappears.
Minimalism: one object (two only when the pair is the idea, such as a house and a coin for a mortgage); 2-5 shapes, never more than 6; one closed path for a silhouette rather than assembled pieces; at most two interior detail lines; geometric primitives (circles, rounded rectangles, straight lines, simple arcs) rather than freehand curves; a straight front or side view with no perspective, shading, hatching or texture.
Precision: coordinates on whole or half units; one corner radius family (rx 2-4); symmetric about x=24 when the object is; at least 3 units between parallel outlines; lines meet exactly at shared points; nothing overlaps or is drawn twice.
Never: letters, digits, words, initials, logos, flags, brand marks, faces, hands, decorative arrows, sparkles or speed lines.
Shapes, each with a unique id of 1-40 letters, digits, '_' or '-': rect {id,type:'rect',x,y,width,height,rx?,fill,stroke}; ellipse {id,type:'ellipse',cx,cy,rx,ry,fill,stroke}; line {id,type:'line',x1,y1,x2,y2,stroke}; path {id,type:'path',commands:[['M',x,y],['L',x,y],['C',x1,y1,x2,y2,x,y],['Q',x1,y1,x,y],['Z']],fill,stroke} with at most 16 commands, starting with M. No text shapes.
Examples of the style, showing the level of reduction (data; never copy one for a different kind of app):
a journal: {"shapes":[{"id":"cover","type":"rect","x":14,"y":9,"width":20,"height":30,"rx":3,"fill":"primaryContainer","stroke":"primary"},{"id":"spine","type":"line","x1":19,"y1":9,"x2":19,"y2":39,"fill":"transparent","stroke":"primary"},{"id":"line1","type":"line","x1":23.5,"y1":17,"x2":29.5,"y2":17,"fill":"transparent","stroke":"primary"},{"id":"line2","type":"line","x1":23.5,"y1":22,"x2":27.5,"y2":22,"fill":"transparent","stroke":"primary"}]}
a timer: {"shapes":[{"id":"face","type":"ellipse","cx":24,"cy":26,"rx":12,"ry":12,"fill":"primaryContainer","stroke":"primary"},{"id":"stem","type":"line","x1":24,"y1":10,"x2":24,"y2":14,"fill":"transparent","stroke":"primary"},{"id":"crown","type":"line","x1":21,"y1":10,"x2":27,"y2":10,"fill":"transparent","stroke":"primary"},{"id":"hand","type":"line","x1":24,"y1":26,"x2":28.5,"y2":21.5,"fill":"transparent","stroke":"primary"}]}
plant care: {"shapes":[{"id":"leaf","type":"path","commands":[["M",24,38],["C",13,31,13,17,24,9],["C",35,17,35,31,24,38],["Z"]],"fill":"primaryContainer","stroke":"primary"},{"id":"vein","type":"line","x1":24,"y1":17,"x2":24,"y2":38,"fill":"transparent","stroke":"primary"}]}
~~~

## The phone

This copy of the guide was not saved from a phone, so it describes a typical one. Ask the user to save their own guide in PUB (Settings, Build on a computer, Save authoring guide) and use that file instead: it replaces this block with their phone. Until then, check `device.hardware` in the app and handle what is missing.

A running app receives only part of this as `device` in its `init` event: `schemaVersion`, `hardware`, `manufacturer`, `model`, `androidVersion`, `apiLevel`, `runtime`, `javascriptEngine`, `microphonePresent`, `microphoneGloballyBlocked`, `fontScale`, `screenWidthDp`, `screenHeightDp`, `uiTheme`, `styleGuide`, `hostUid`, `cloudConnection`. Everything else in the block (layout, language, access settings, build environment) is for you while writing and is not given to the app, so the source must not read it. `pub-kit check` gives the app the same reduced object.

<!-- pub-device:begin -->
```json
{"schemaVersion":1,"profile":"generic","profileNote":"Not a real phone: typical values. Save the authoring guide from PUB (Settings, Build on a computer) for the user's own phone.","manufacturer":"Generic","model":"Android phone","androidVersion":"15","apiLevel":35,"runtime":"pub/1","javascriptEngine":"Rhino interpreter","locale":"en-US","fontScale":1.0,"screenWidthDp":411,"screenHeightDp":891,"uiTheme":"dark","styleGuide":{"version":1,"mode":"dark","primary":"#BDD990","tertiary":"#FFC084","corners":"rounded","font":"sans"},"microphonePresent":true,"microphoneGloballyBlocked":false,"cameraPresent":true,"gpsPresent":true,"layoutContext":{"density":2.625,"orientation":"portrait","fontScale":1.0,"layoutDirection":"ltr","measuredBuilderViewportWidthDp":411,"measuredBuilderViewportHeightDp":760,"contentPaddingDp":20,"columnSpacingDp":12},"hardware":{"inventoryScope":"Typical values, not measured. Detection does not imply PUB support or a user grant.","sensors":["accelerometer","gyroscope","magnetic_field","gravity","linear_acceleration","rotation_vector","light","proximity","step_counter","step_detector"],"cameras":{"present":true,"cameraCount":2}},"supportedCapabilities":"ai, audio, battery, bluetooth, camera, files, haptics, infrared, location, microphone.pitch, nfc, sensors, storage.files, storage.project, torch, usb"}
```
<!-- pub-device:end -->
