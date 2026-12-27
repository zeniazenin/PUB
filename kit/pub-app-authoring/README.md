# Build PUB apps on a computer

Write apps for PUB (Personal Utility Builder) on a computer with the assistant you already use, then import them on
your phone. This kit gives the assistant the same instructions PUB's own builder gets, a description of your phone, and
a tool that checks an app in the engine the phone runs.

## Pick a route

| You use | How it works | You need |
|---|---|---|
| A coding agent that reads files and runs commands: Claude Code, Codex, Gemini CLI, Antigravity, Cursor | Install this folder as a skill. The agent writes the app, checks it with `pub-kit` and packs one `.pubapp` file | This kit and Java 17 or newer |
| A chat that takes an attached file: ChatGPT, Claude, Gemini, in a browser or on the phone | Attach the guide and ask for the app as one package file | Only the guide |

Both routes end the same way: **Import** in PUB. Steps 1 and 6 are for everyone, steps 2 to 4 for the agent route,
step 5 for the chat route.

## 1. Save the guide from your phone

In PUB open **Settings**, **Build on a computer**, **Save authoring guide**. PUB tells you what the file contains
before you save it: the phone's model, screen, text size, style, hardware and your global access settings, and no
account, location, files or app data. Save it to Downloads or a cloud drive, then move `pub-authoring-guide.md` to the
computer: over a USB cable (the phone appears in the file manager; the file is in `Download`), through the cloud
drive, or by email to yourself.

This step is optional. Without it the assistant uses `reference/pub-app-guide.md`, the same guide with a typical
phone, and the app may fit your screen and style less well.

## 2. Check Java

```
java -version
```

`pub-kit` needs version 17 or newer. If the command is not found or the version is older, install a JDK and open a
new terminal:

- Windows: `winget install EclipseAdoptium.Temurin.21.JDK`
- macOS: `brew install --cask temurin@21`
- Linux: the OpenJDK package of your distribution, version 17 or newer

`pub-kit` uses `JAVA_HOME` when it is set, otherwise the `java` on the PATH. Without Java the skill still works: the
assistant writes the package by hand, and PUB runs the checks when you import it. Mistakes then show up on the phone
instead of on the computer.

## 3. Make a workspace and install the kit

Make one folder for your PUB apps. It will look like this:

```
my-pub-apps/
  pub-authoring-guide.md                 from your phone (step 1)
  .claude/skills/pub-app-authoring/      this kit; the folder differs per tool, see the table
  water-tracker/                         the app's files, written by the assistant
  water-tracker.pubapp                   the file you import on the phone
```

The zip holds one folder, `pub-app-authoring`. Unzip it into your tool's skills folder inside the workspace. If
your download holds another zip instead of that folder (GitHub wraps build artifacts this way), unzip it once first.

Windows (PowerShell), for Claude Code:

```powershell
mkdir my-pub-apps; cd my-pub-apps
Expand-Archive $HOME\Downloads\pub-app-authoring.zip -DestinationPath .claude\skills
```

macOS or Linux:

```
mkdir my-pub-apps && cd my-pub-apps
unzip ~/Downloads/pub-app-authoring.zip -d .claude/skills
```

For another tool, replace `.claude/skills` with its folder:

| Tool | In the workspace | For every project | How to see that it loaded |
|---|---|---|---|
| Claude Code (terminal, IDE, desktop app) | `.claude/skills/` | `~/.claude/skills/` | Ask "which skills do you have?" |
| Codex (CLI, IDE extension, app) | `.agents/skills/` | `~/.agents/skills/` | Restart Codex if it does not appear |
| Gemini CLI | `.agents/skills/` or `.gemini/skills/` | `~/.agents/skills/` or `~/.gemini/skills/` | `gemini skills list` |
| Antigravity | `.agents/skills/` | See its documentation; the location has changed between versions | Customizations in the agent panel |
| Cursor | `.agents/skills/` or `.cursor/skills/` | See its documentation | Type `/` in Agent chat and search for the skill |

These locations come from each tool's documentation in December 2026. They change between versions; if the skill is
not picked up, search your tool's documentation for "skills".

Other setups:

- **Claude desktop app or claude.ai, in a chat.** Upload the zip as it is under Customize, Skills, add a skill,
  Upload a skill, and turn on code execution in Settings, Capabilities. Menu names change; search Claude's help for
  "skills". `pub-kit` runs only if that environment has Java; otherwise the skill writes the package by hand. We have
  not tried this route.
- **A tool that reads `AGENTS.md` but has no skills.** Keep the `pub-app-authoring` folder anywhere in the workspace
  and add one line to your own `AGENTS.md`: `For PUB apps follow pub-app-authoring/AGENTS.md.`
- **Any agent, without setup.** Say: "Read `pub-app-authoring/SKILL.md` and follow it."

Put `pub-authoring-guide.md` from step 1 in the workspace folder. The assistant and `pub-kit` both look for it there.

## 4. Ask for the app

Start the tool in the workspace folder and say what you want:

> Make a PUB app that tracks how much water I drink each day.

The agent reads the guide, copies the template, writes the app with its behavior checks and icon, runs
`pub-kit check` until there are no errors, and runs `pub-kit pack`. You get a folder with the app's files and, beside
it, the package named after the app: `water-tracker.pubapp` for an app called Water Tracker.

The checker cannot change the date, bring back data saved in an earlier run or use hardware, and it answers AI requests with fixed sample results. For an app that depends
on those, such as a daily total that starts again at midnight, try exactly that on the phone.

It helps to say what the first screen should show and what the app should remember. PUB apps have no network, timers,
notifications or background work, but their code can use AI (the phone owner's ChatGPT, through PUB) to understand text or
a photo; ask the agent what PUB cannot do if you are unsure, and expect it to tell you when
part of a request is impossible. If the skill is not used, name it: "Use the pub-app-authoring skill."

## 5. Or use a chat

Attach `pub-authoring-guide.md` (or `reference/pub-app-guide.md` from this kit) and ask:

> Read the attached guide completely before answering. Make a PUB app that tracks how much water I drink each day.
> Answer with one package file, as the guide's section "The package file" describes, in a single code block.

Then either:

- on the phone, copy the code block, open PUB, tap **Import** and **Paste from clipboard**; or
- on a computer, save the code block as a plain text file named `water-tracker.pubapp` and move it to the phone
  (step 6). With this kit and Java you can check it first: `tools\pub-kit.cmd check water-tracker.pubapp`.

If PUB refuses the package or one of its checks fails, paste PUB's message into the chat and ask for a corrected
package. The clipboard carries about 1 MB, which is enough for apps without pictures.

## 6. Put the app on the phone

Move the `.pubapp` file to the phone by USB cable, a cloud drive, email or a message to yourself. In PUB tap
**Import** on the home screen, then **Choose file**. Android has no file type for `.pubapp`, so the picker shows every
document; pick the file by its name.

PUB validates the package, runs its behavior checks and shows what the app will ask to use. **Try it** opens a
preview; nothing is saved until you tap **Save locally**. An imported app can do only what any PUB app can, and your
access rules in PUB's Settings apply to it: unless you changed them, PUB asks before an app uses the microphone,
camera, location, files, other hardware or AI. If you already have exactly one app with the same name, you can replace it
and keep its data.

## Change an app you already have

Long-press the app in PUB, choose **Export app** and move the file to the computer. It holds the app's code, graphics,
icon and checks, never what you entered or saved in it. Put it in the workspace and ask:

> Unpack tip-calculator.pubapp and add a button that splits the bill by the number of people.

The agent runs `pub-kit unpack`, edits, checks and packs. Import the new file and choose to replace the existing app;
its data, files, photos and access rules stay. In a chat, attach the exported file together with the guide.

## Use the tool yourself

In cmd or PowerShell use `tools\pub-kit.cmd`; in sh, bash or Git Bash use `tools/pub-kit`. Put the path to this folder
in front. In PowerShell a quoted path needs the call operator: `& "C:\my folder\tools\pub-kit.cmd" check my-app`.

```
pub-kit check my-app            check a project folder or a .pubapp file
pub-kit pack my-app             check, then write the package beside the folder, named after the app's name
pub-kit pack my-app -o out.pubapp   the same, to a file you choose
pub-kit unpack app.pubapp dir   turn a package file back into a project folder
pub-kit check my-app --device pub-authoring-guide.md
```

`check` prints the first screen as text, the result of each behavior check, and numbered errors and warnings. Exit code
0 means no errors, 1 means the app has errors, 2 means the tool could not run. It cannot test hardware, permissions or
how the screen looks; try those in PUB's preview.

## When something goes wrong

| What you see | What to do |
|---|---|
| "pub-kit needs Java 17 or newer and found none", or `java` is not recognized | Install a JDK (step 2) and open a new terminal |
| `UnsupportedClassVersionError` | The Java found is older than 17. Install a newer one or point `JAVA_HOME` at it |
| The agent writes a web page, an Android project or uses `npm` | The skill was not loaded. Check the folder (step 3), then say "Read pub-app-authoring/SKILL.md and follow it" |
| `check` reports a syntax error in code that looks correct | The engine is not a browser: default parameters, spread, classes, `?.`, `??` and `async` do not parse. The guide's "JavaScript the runtime supports" lists what does |
| PUB says the file is not a PUB app | The file is not the package: a chat answer saved with extra text around it, or the wrong file picked. Save only the JSON |
| PUB shows a failed check on import | The app does not do what its own check expects. Give the message to the assistant, or try the app and decide yourself |
| PUB does not offer to replace the existing app | The package's name must equal the name of exactly one saved app, and PUB's builder must not be working on that app |
| The app looks cramped or the colours are off | It was written for a typical phone. Save your own guide (step 1) and ask the assistant to revise the app with it |

## What is in the kit

| Path | What it is |
|---|---|
| `SKILL.md` | The steps, in the Agent Skills format that Claude, Codex, Gemini CLI, Cursor and Antigravity load |
| `AGENTS.md` | A pointer to the same steps for tools that read `AGENTS.md` |
| `reference/pub-app-guide.md` | The authoring guide: what an app can do, every contract and limit, and a typical phone |
| `LICENSE`, `licenses/` | The kit's license and the notices for the libraries inside `pub-kit.jar` |
| `template/tip-calculator/` | A complete small app to copy: source, behavior checks and icon |
| `tools/pub-kit`, `tools/pub-kit.cmd`, `tools/pub-kit.jar` | The checker and packer |

## License

The kit is part of PUB and is released by LTTL LLC under the BSD Zero Clause License (0BSD, in `LICENSE`): use, change and share it
freely, without conditions on the apps you make with it. `pub-kit.jar` contains the Rhino JavaScript engine (Mozilla Public License
2.0) and Gson and Error Prone annotations (Apache License 2.0), which keep their own licenses; see
`licenses/THIRD-PARTY-NOTICES.md`. Keep these files with the kit when you share it.
