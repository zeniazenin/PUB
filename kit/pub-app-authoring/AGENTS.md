# PUB app authoring

This folder is a kit for writing apps for PUB (Personal Utility Builder), an Android app that runs small private apps
on a phone. It works with any assistant that can read files and run a command.

When the user asks for a PUB app, a `.pubapp` file or an app to import into PUB:

1. Read `SKILL.md` in this folder and follow its steps.
2. Read the authoring guide it points to in full before writing code: `pub-authoring-guide.md` if the user saved one
   from their phone, otherwise `reference/pub-app-guide.md`.
3. Start from `template/tip-calculator`, check with `tools/pub-kit check <folder>` and pack with
   `tools/pub-kit pack <folder>` (`tools\pub-kit.cmd` in cmd or PowerShell; Java 17 or newer). These paths are
   inside this folder; the app itself goes in the user's workspace.

A PUB app is not an Android, web or Node project. Do not add build files, packages, HTML or Kotlin.
