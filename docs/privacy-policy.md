# PUB privacy policy

Last updated: December 27, 2026

PUB (Personal Utility Builder) is an Android app published by LTTL LLC ("we", "us"). This policy explains what information PUB handles, where it goes, and the choices you have.

## In short

- PUB has no servers, no PUB accounts, no ads, no analytics and no tracking. We don't sell or rent any information.
- The apps you build stay on your phone, along with their data, files and photos.
- When you send a message in the builder (a question, or a request to build or change an app), PUB sends it and some details about your phone to OpenAI, through your own ChatGPT account.
- An app you allow to use AI can send OpenAI, by itself while it is open, what you entered or saved in it, photos taken in it and anything else you let it read. No app can do this until you allow it.
- If you report content, the report is sent to us.

## Information sent to OpenAI

PUB builds apps with your ChatGPT account, and apps you allow can use it for part of their work. You sign in on OpenAI's own page in your browser, and PUB never sees your ChatGPT password. Signing in, refreshing the session, loading the list of models and disconnecting exchange account tokens with OpenAI.

When you tap **Send** or **Build it anyway** in the builder, PUB sends OpenAI one or more requests:

- **Reading your message:** your message, the conversation you have had with PUB about this app (your earlier messages and PUB's replies), the details about your phone listed below, and for an existing app its name, description and current code. It also includes what PUB remembers about you (see below) and the list of your available models with how each has worked on this phone. PUB uses the answer to decide whether to reply to a question, ask you something or build.
- **Looking something up first:** before it decides, PUB's assistant may ask for more, and PUB then sends that too:
  - what the app shows when PUB tries it with empty storage and no hardware access, and the results of its behavior checks
  - the app's saved research, screen plan and checks, and your earlier requests for it with their outcome
  - the names and descriptions of your other saved apps, and the code and original request of one it needs, for example when you ask for something like another app
  - a question for OpenAI's web search
- **Research:** your message, the conversation so far and PUB's plan for the build. For an edit, it also includes the app's name, description and saved research. OpenAI may run web searches for this request.
- **Screen planning, building and icon design:**
  - your message, the conversation so far, PUB's plan for the build and PUB's building instructions
  - the research findings
  - details about your phone: manufacturer and model, Android version and API level, screen size, text size, language, light or dark theme, the app's style (your style guide's colours, corner shape and font, or PUB's default style), which hardware features are available, the capabilities you blocked for all apps, and the features PUB supports
  - for an edit: the app's current code and graphics definitions (not photo pixels), and its saved original request, research and behavior checks
- **Redesign icon:** when you choose **Redesign icon** for a saved app and tap **Design icon**, PUB sends the app's name and description, the category and summary of its saved research if it has some, and PUB's icon instructions. Nothing else about the app or your phone is sent.
- **Checks and repairs:** a screenshot of the new app's first screen, rendered privately with empty storage and no hardware access. It's sent with what you asked for in this conversation, the research and the app's code so the model can check and fix the result. When a check fails, the failing checks are sent with the repair request.

### Apps that use AI

Some apps use ChatGPT for part of their work, for example to sort what you enter into categories or to name what is in a photo. PUB asks for your permission before an app first does this, and you can choose to allow it every time that app is open. After that, the app's own code decides when to send a request and what is in it, without asking you each time. This happens only while the app is open on your screen, never in the background. A request contains:

- the text the app puts in it: what you typed or saved in that app, or anything else you let the app read, such as a sensor reading, your location or a file you picked for it
- the app's own instructions for the result
- at most one photo taken in that app, as a smaller copy without its metadata

PUB does not check what an app writes in a request, so allow this only for apps you would trust with OpenAI. The app gets the result. It never sees your ChatGPT sign-in and has no internet access of its own. PUB does not keep a copy of requests or results; the app may save them in its own data on your phone. PUB keeps only today's number of requests per app, on your phone, and shows it above the app.

Apps can't send audio recordings, video, or pictures you didn't take in the app. You can set a daily limit, deny one app or block this for all apps in **Settings → Access → AI (ChatGPT)**.

### What PUB does not send

Apart from requests of an app you allowed to use AI, PUB never sends OpenAI:

- the data an app has saved
- an app's private files, or files you picked on your phone
- photos you captured
- audio recordings
- location coordinates
- sensor readings
- names of, or data from, Bluetooth, USB or NFC devices
- unique device identifiers

OpenAI handles these requests as part of your ChatGPT account, under OpenAI's own terms and privacy policy. Builds and apps' AI requests use your ChatGPT plan's usage.

## Information that stays on your phone

PUB stores the following privately on your phone:

- your saved apps, with their saved data, private files and photos
- each app's saved research, behavior checks and builder conversation (your messages and PUB's replies)
- prompt history and build drafts
- what PUB remembers about you: short notes, made only from things you said in the builder, such as your preferred units. They are sent to OpenAI with your messages in the builder. You can read and delete them, or turn memory off, in **Settings → What PUB remembers**
- how often each ChatGPT model worked and how long it took
- the number of AI requests each app made today
- your settings and permission rules
- your ChatGPT sign-in tokens, encrypted with a key held in Android Keystore, and the account email shown in Settings

PUB turns off Android cloud backup and device-to-device transfer for its data.

- **Hardware.** Apps you build can use the camera, location, sensors, Bluetooth, NFC, USB, infrared, the flashlight and vibration only when you allow them. Readings go only to that app on your phone. If you also allowed that app to use AI, it can include them in a request.
- **Microphone.** When you let an app listen, PUB analyses the sound on the phone and gives that app live measurements: pitch, loudness, the strongest frequency and the levels of 22 frequency bands, about 20 times a second. The app never receives the sound itself, nothing is recorded, and the measurements stay on your phone unless the app saves them to a file you choose or, if you allowed it to use AI, includes them in a request.
- **Dictation.** Speak your idea, and dictation inside apps, use your phone's speech service, which may process audio online under its own provider's policy. PUB receives only the recognised text.
- **Files.** Apps can use files elsewhere on your phone only after you pick them in Android's file picker. PUB has no permission to browse your storage.

Generated apps run in an isolated Android process with no internet access. AI requests are sent by PUB, as described above.

## Files you export and import

Nothing in this section is sent anywhere by PUB: it writes or reads one file that you choose, and what happens to the file afterwards is up to you.

- **Exporting an app** writes its code, graphics, icon and behavior checks to a file you place with Android's file picker. The file does not contain anything you entered or saved in the app, its files or photos, its permissions, or what you asked PUB while building it.
- **Importing an app** reads one file you pick, or the clipboard when you tap Paste from clipboard. An imported app runs under the same limits as an app PUB built, and your access rules in Settings apply to it: unless you changed them, PUB asks before an app uses the microphone, camera, location, files, other hardware or your ChatGPT account.
- **The authoring guide** (Settings, Build on a computer) is a text file for an assistant on your computer. It contains PUB's app-building instructions and a description of your phone: maker, model, Android version, processor type and memory size, screen size, text size, language, style guide colours, the hardware Android reports, and which kinds of access you have blocked or allowed for all apps. It has no account, location, files, photos or app data. If you give the file to an AI service, that service's own policy applies.

## Content reports

You can report a build, its research or a saved app from inside PUB. A report sends us:

- the reason you choose
- any details you write
- PUB's version
- the reported content, only if you leave the **Include** option checked. For an app, that's its name, description and code. For research, it's the research summary and source links.

Reports never include your phone details, your ChatGPT account, an app's saved data, files or photos.

We use reports to review content PUB produced and to improve its safeguards. Reports are stored in a Google spreadsheet in our Google account, where Google processes them for us. We keep a report for as long as we need it to review and act on it, and no longer than two years.

## Android permissions

| Permission | Used for |
|---|---|
| Internet | Signing in to ChatGPT, building apps, AI requests of apps you allow, and sending reports. Generated apps can't use the internet themselves. |
| Notifications, foreground service (data sync), wake lock | Keeping a build running while you use other apps, and telling you when it's done |
| Microphone | Live sound measurements (pitch, loudness, frequencies) for apps you allow; no recording |
| Camera | Still photos for apps you allow |
| Approximate and precise location | Current position for apps you allow, only while PUB is open |
| Physical activity | Step sensors for apps you allow |
| Nearby devices (Bluetooth) | Connecting to devices you choose. Bluetooth scanning isn't used to find your location. |
| NFC, infrared, vibration, audio settings | The matching features in apps you allow |

You can block any capability for all apps or for one app in **Settings → Access**, and revoke Android permissions in Android's settings.

## Children

PUB is meant for adults and isn't directed at children. We don't knowingly collect information from children.

## Your choices

- **Delete an app** to remove its data, files, photos, research and checks from your phone. Files you picked elsewhere are never deleted; the app only loses access to them.
- **Forget** a note, clear all of them or turn memory off in **Settings → What PUB remembers**. Deleting an app doesn't delete these notes.
- **Disconnect** in Settings to revoke the ChatGPT session and clear its tokens from your phone.
- **Uninstall PUB** to remove all of its data from your phone.
- Manage information that OpenAI holds in your ChatGPT settings, or contact OpenAI.
- Reports contain no account or contact details, so to ask us to delete a report you sent, contact us with roughly when you sent it and what it was about.

## Security

PUB uses HTTPS for every request it sends. It encrypts your ChatGPT tokens with Android Keystore and runs generated apps in an isolated process. No method of storage or transmission is perfectly secure.

## Changes

We'll post changes on this page and update the date at the top. Significant changes will also appear in PUB's release notes on Google Play.

## Contact

LTTL LLC. Use the developer email address on PUB's Google Play listing, or open an issue at https://github.com/zeniazenin/PUB/issues.
