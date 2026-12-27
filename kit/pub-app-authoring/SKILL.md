---
name: pub-app-authoring
description: Write, check and package apps for PUB (Personal Utility Builder), the Android app that runs small private apps on a phone. Use when the user asks for a PUB app, a .pubapp file, an app "for my phone" to import into PUB, or wants to change, check or unpack an existing PUB app.
---

# Writing PUB apps

A PUB app is one JSON package: synchronous JavaScript that answers events with a description of a native screen. It is
not an Android app, a web page or a Node script. The runtime is a Rhino interpreter with no DOM, network, timers,
modules or libraries, so most habits from web development produce a package the phone refuses.

Everything you may use is in the authoring guide. Do not rely on memory of other platforms.

Paths below such as `reference/`, `template/` and `tools/` are inside this skill's folder, the one that holds this
file. The app you write goes in the user's workspace, not in the skill folder; run the tool by its full path from there.

## Before writing anything

1. Find the guide. If the workspace (or this folder) has `pub-authoring-guide.md`, the user saved it from their phone:
   read that file, because it describes their actual screen, text size, style and hardware. Otherwise read
   `reference/pub-app-guide.md`, which is the same guide with a typical phone, and tell the user once that they can save
   their own in PUB under Settings, Build on a computer.
2. Read the whole guide, including "What is different outside PUB" and "JavaScript the runtime supports". The second
   lists syntax that fails in this engine (default parameters, spread, classes, `?.`, `??`, async) and one trap that
   fails silently (closures over a `for (let ...)` variable).
3. If part of the request cannot be done in PUB (network, timers, notifications, background work, video and the rest
   of the guide's "cannot do" list), tell the user before writing code and build the largest part that can. In a run
   with no conversation, put it first in your final reply.
4. The guide's contracts are the builder's own text from the phone. Where they differ from "What is different outside
   PUB" (the icon, picture pixels, `report`, research and the UI plan), that section wins.

## Steps

1. Copy `template/tip-calculator` to a new folder in the user's workspace, named after the app in lowercase with
   hyphens (for example `water-tracker`), and replace its contents. The tool accepts a folder without `tests.json` or
   `icon.json`; write both anyway. The folder holds:
   - `app.json`: name, description, capabilities (only those the source uses), and the user's request.
   - `main.js`: the whole source. It defines `dispatch(jsonText)` and returns a complete screen for every event,
     including events it does not know.
   - `tests.json`: 3 to 8 behavior checks, as the guide's app contract describes. They are the only proof the app works
     before it reaches the phone, so cover the main result, empty input and invalid input.
   - `icon.json`: the launcher icon, `{"shapes": [...]}`, following the guide's icon contract. No letters or digits.
   - `assets/<id>.json`: optional graphics. Prefer vector assets; a picture needs its PNG beside it as `assets/<id>.png`.
2. Check it:

   ```
   <this skill's folder>/tools/pub-kit check <folder>
   ```

   Choose the launcher by shell, not by system: in cmd or PowerShell run `tools\pub-kit.cmd`; in sh, bash or Git Bash
   on Windows run `tools/pub-kit` with forward slashes. In PowerShell a quoted path needs the call operator:
   `& "C:\path with spaces\tools\pub-kit.cmd" check <folder>`. The tool needs Java 17 or newer (`JAVA_HOME`, else
   `java` on the PATH). It loads the app in the engine the phone uses, prints the first screen as text, sends the
   events a phone sends and runs the behavior checks. Exit code 0 means no errors; 1 means the app has errors, listed
   with what to change; 2 means the tool could not run.
3. Fix every error and rerun until the result is OK. Read the printed first screen as the user would see it: the most
   important control near the top, short labels, nothing cut off by the 60-node limit. Treat warnings as work to do
   unless one plainly does not apply.
4. Pack it:

   ```
   <this skill's folder>/tools/pub-kit pack <folder>
   ```

   This writes the package beside the folder, named after the app's name in `app.json` in lowercase with hyphens
   (`Water Tracker` gives `water-tracker.pubapp`), and writes nothing while the check fails. `-o <file>` chooses
   another place.
5. Tell the user what you built, what you could not build and why, which behavior you could verify only by reading
   the code (the tool cannot change the date, restore saved data from an earlier run, use hardware or get real AI results), and how to get
   the file onto the phone: move it
   there (USB, a cloud drive, email or a message to themselves), open PUB, tap Import on the home screen and choose
   the file. PUB validates it, runs the checks again, shows a preview and saves it only when they choose to.

## When something is missing

- No Java, or the tool cannot run: say so, write the package by hand in the single-file form the guide describes
  ("The package file"), and trace each behavior check against your source yourself. PUB still validates the file and
  runs its checks on import.
- Changing an app the user already has: ask them to export it from PUB (long-press the app, Export app), then
  `tools/pub-kit unpack <file> <folder>`, edit, check and pack. Keep its storage keys, file paths and asset ids so the
  data on the phone still fits; on import the user can choose to replace the existing app and keep its data.
- A different phone than the guide describes: pass `--device <file>` with another saved guide or a device JSON.

## Rules that are easy to break

- Declare a capability only if the source uses it, and use nothing the app did not declare.
- No effects during `init` except `storage.save`, `files.request` and `ai` requests; hardware and the microphone start only
  from a user's tap.
- AI (`ai`) is a function the app's code calls, with fields or records as its result, not a chat for the user. Keep the app
  usable when a request fails, and do in code what code can do exactly.
- Never fake a feature PUB lacks. Say in the app's screen and in your reply what it cannot do.
- Do not edit a `.pubapp` produced by `pack` by hand afterwards; change the folder and pack again.
