# PUB app authoring kit

Write apps for PUB (Personal Utility Builder) on a computer with the assistant you already use, then import them on
your phone. The kit gives the assistant the same instructions PUB's own builder gets, a description of your phone, and
a tool that checks an app in the engine the phone runs.

## What is in it

| Path | What it is |
|---|---|
| `SKILL.md` | The steps, in the Agent Skills format that Claude, Codex, Gemini CLI, Cursor and Antigravity load |
| `AGENTS.md` | A pointer to the same steps for tools that read `AGENTS.md` |
| `reference/pub-app-guide.md` | The authoring guide: what an app can do, every contract and limit, and a typical phone |
| `template/tip-calculator/` | A complete small app to copy: source, behavior checks and icon |
| `tools/pub-kit`, `tools/pub-kit.cmd`, `tools/pub-kit.jar` | The checker and packer. Needs Java 17 or newer |

## Describe your own phone

In PUB open Settings, Build on a computer, Save authoring guide, and move the saved `pub-authoring-guide.md` to your
computer. Put it in the folder where you will work (or in this kit's folder). It is the same guide with your phone's
screen, text size, style and hardware in place of the typical phone, and both the assistant and `pub-kit` pick it up.
PUB tells you what the file contains before you save it: the phone's model, screen, hardware and your global access
settings, and no account, location, files or app data.

## Set it up

Unzip the kit so that the folder is named `pub-app-authoring`, then put it where your tool looks for skills. The
locations below were collected from each tool's documentation and from articles about the Agent Skills format; they
change between versions, so if one does not work, check your tool's documentation for "skills".

| Tool | Where |
|---|---|
| Claude Code | `.claude/skills/pub-app-authoring/` in a project, or `~/.claude/skills/pub-app-authoring/` for every project |
| Claude desktop and web apps | Settings, Capabilities, Skills, upload the zip. `pub-kit` runs only where the app can run Java; otherwise the skill writes the package by hand |
| Codex, Gemini CLI, Cursor, Antigravity | `.agents/skills/pub-app-authoring/` in the project |
| Any tool that reads `AGENTS.md` | Keep the folder in the project and add one line to your own `AGENTS.md`: `For PUB apps follow pub-app-authoring/AGENTS.md.` |
| A chat without file access (ChatGPT, Claude, Gemini in a browser or on the phone) | Attach `pub-authoring-guide.md` (or `reference/pub-app-guide.md`) and ask for the app as one package file |

Then ask for what you want, for example: "Make a PUB app that tracks my water intake for the day."

## Get the app onto the phone

- From a computer: `pub-kit pack` writes `<name>.pubapp`. Move it to the phone by USB, a cloud drive, email or a
  message to yourself. In PUB tap Import on the home screen, then Choose file.
- From a chat on the phone: copy the package text the assistant wrote, then in PUB tap Import, Paste from clipboard.

PUB validates the package, runs its behavior checks, and shows a preview. Nothing is saved until you tap Save. An
imported app can do only what any PUB app can, and your access rules in PUB's Settings apply to it: unless you changed
them, PUB asks before an app uses the microphone, camera, location, files or other hardware. If you already have an app
with the same name, you can replace it and keep its data.

To change an app you already have, long-press it in PUB, choose Export app, and give the file to your assistant.
An exported file holds the app's code, graphics, icon and checks, never what you entered or saved in it.

## Use the tool yourself

```
tools/pub-kit check my-app            check a project folder or a .pubapp file
tools/pub-kit pack my-app             check, then write my-app's package file
tools/pub-kit unpack app.pubapp dir   turn a package file back into a project folder
tools/pub-kit check my-app --device pub-authoring-guide.md
```

`check` prints the first screen as text, the result of each behavior check, and numbered errors and warnings. Exit code
0 means no errors, 1 means the app has errors, 2 means the tool could not run. It cannot test hardware, permissions or
how the screen looks; try those in PUB's preview.
