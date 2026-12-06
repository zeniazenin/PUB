# App packages: import, export and building on a computer

An app can leave PUB as one file and come back in as one file. That file is also what an assistant outside PUB writes,
so an app can be built on a computer with any model or coding harness and then imported on the phone.

## The file

`core/AppPackage` defines it. One UTF-8 JSON file, extension `.pubapp`, at most 20 MB:

```json
{
  "format": "pub-app",
  "formatVersion": 1,
  "runtime": "pub/1",
  "madeWith": "PUB 0.7.0",
  "request": "what the app was asked to be",
  "app": { "name": "", "description": "", "capabilities": [], "icon": "app-icon", "source": "", "assets": {} },
  "tests": []
}
```

Only `format`, `formatVersion` and `app` are required. `app` is a `ProjectBundle` and is validated by
`ProjectBundle.parse`, exactly like a package a model wrote during a build; `tests` is an `AppTestSuite`
(`docs/behavior-checks.md`). It is plain JSON rather than an archive so that a chat model can write it, a person can
read it and a diff shows what changed. `AppPackage.parse` also accepts:

- the builder's own answer shape (the bundle's fields at the top level, with optional `tests` and `report`), so the
  reply of any assistant that follows the builder contract imports as it is;
- a Markdown code fence or a byte-order mark around either form.

Parsing is strict: duplicate fields, unknown envelope fields, a newer `formatVersion` or another `runtime` are refused,
and messages say what is wrong without quoting the file. Three things are repaired instead of refused, each with a note
shown to the user: invalid behavior checks are dropped, an icon that is not a pictogram (text, too many shapes, another
grid) is dropped, and an unknown `report` is ignored. A picture asset without its PNG data is refused, because nothing
on import can generate it.

A package never contains the app's saved data, private files, photos, access rules, research brief, UI plan or builder
conversation. Identity is not in the file either: the host assigns a new ID when it saves the app.

## Export

Long-press an app, **Export app**. A dialog says what the file holds, then Android's "create document" picker asks where
to put it; PUB writes only that document and keeps no access to it. The file has the app's code, graphics, icon and
its stored behavior checks. It leaves out the original request (the user's own words) along with everything listed
above. `HostModel.exportPackage` reads the package and spec from disk off the main thread.

## Import

**Import** on the home screen, or Settings, Build on a computer, Import an app. The source is a file from Android's
"open document" picker, or the clipboard (read only when the user taps **Paste from clipboard**), which is how an app
written in a chat on the phone gets in.

1. `AppPackages.read` reads at most 20 MB and requires UTF-8; `AppPackage.parse` validates the package.
2. The package's behavior checks run through `BehaviorChecks.run`: the isolated runtime with no permissions, hardware
   or saved data, as for a build. A package without checks says so.
3. A review dialog shows the name, description, the access the app will ask for, the check result, any notes and a
   plain statement that PUB did not write or review the app. Nothing is saved yet.
4. **Try it** opens the ordinary preview (`HostModel.previewProject`). **Save locally** there stores the app with a new
   ID, like any preview.
5. If exactly one saved app has the same name, the dialog also offers to try it as a replacement. That is an edit
   preview of the saved app: saving it replaces the code and keeps the app's data, files, photos, access rules and,
   when the package has none, its icon. It is not offered while the builder is working on that app.

On save, the package's checks and request go to the app's spec (`AppSpecStore`), so later edits in PUB's builder keep
and update those checks. A replaced app keeps its original request; its research brief and UI plan described the old
code and are dropped. The builder's own draft and conversation are not touched by an import.

An imported app is as untrusted as a generated one and gets no more: the same package validation, the same isolated
runtime and the same access rules (`PermissionPolicy`). With the default rule PUB asks the first time the app wants a
capability; a user who set a kind of access to "allow" for all apps is not asked, and a replaced app keeps the rules of
the app it replaces, which the review dialog says. What import does not have is the builder's research,
visual review and automatic repair, which is why the review dialog reports the checks and asks the user to test it.

## Building on a computer

Three pieces, all generated from or built on the code the phone runs:

- **The authoring guide** (`app/builder/AuthoringGuide`). One Markdown document assembled from the builder's own
  prompt constants (`BuildEnvironment`, `Generator.CONTRACT`, the UI, hardware, file and graphics guides,
  `IconDesigner.CONTRACT`), the measured JavaScript support table (`core/JsSupport`), the limits, the package format
  and a section on what differs outside PUB (no research or UI plan, no `report`, no automatic repair, the icon and
  picture pixels are the author's job). Settings, Build on a computer, **Save authoring guide** writes it with this
  phone's device context, the same JSON the builder gets, between `<!-- pub-device:begin -->` and
  `<!-- pub-device:end -->` markers (`core/DeviceProfile`). The dialog lists what that context contains before saving.
  A context that cannot be embedded fails the save; the phone's guide never falls back to a typical phone.
- **pub-kit** (`kit/`, `java -jar pub-kit.jar`, Java 17+). `check` loads an app with `ScriptEngine`, validates the
  first screen with `UiPacket`, checks effects against declared capabilities, sends the events a phone sends, runs the
  behavior checks with `AppTestSuite.Run` and prints the first screen as text. `pack` writes the `.pubapp` only when
  the check has no errors; `unpack` turns a package back into a project folder (`app.json`, `main.js`, `tests.json`,
  `icon.json`, `assets/`). It reads the device from a saved guide or `--device`, else uses a typical phone, and gives the
  app only the fields a running app receives (`DeviceProfile.APP_FIELDS`, the host's `deviceContext`), so source that
  reads an author-only field such as `device.locale` fails on the computer rather than on the phone.
- **The authoring kit** (`kit/pub-app-authoring/`, zipped by `:kit:authoringKit` with the jar inside). `SKILL.md` in
  the Agent Skills format, an `AGENTS.md` pointer, a README with per-harness setup, the guide for a typical phone
  (`reference/pub-app-guide.md`) and a template project. A chat without file access needs only the guide.

`JsSupport` exists because the engine is Rhino 1.7.15.1, not a browser: default parameters, spread, classes, `?.`, `??`
and async do not parse, and a closure over a `for (let ...)` variable sees the last value. `JsSupportTest` runs every
entry against the engine, so the table cannot drift from what the phone does.

`AuthoringGuideTest` (a JVM test in `app`) compares the generated guide for a typical phone with the checked-in
`reference/pub-app-guide.md`. When a contract, limit or version changes, regenerate it and commit the result:

```powershell
$env:PUB_UPDATE_GUIDE = "1"; .\tools\dev.ps1 :app:testDebugUnitTest; Remove-Item Env:PUB_UPDATE_GUIDE
```

## Tests

- `core`: `AppPackageTest` (round trip, accepted shapes, refusals, notes, file names, the bundled sample imports),
  `JsSupportTest`.
- `kit`: `MainTest` runs `check`, `pack` and `unpack` end to end, including refused apps and device selection.
- `app` (JVM): `AuthoringGuideTest`, `AppPackagesTest` (size cap, non-text files, export text reads back).
- `app` (phone): `AppPackageDeviceTest` imports a package as text, saves it from the preview, exports it and replaces
  it keeping its data. It does not drive Android's file picker.

## Limits

- Android has no file type for `.pubapp`, so the import picker shows every document and PUB does not open a package
  from another app's "Open with".
- The clipboard carries about 1 MB, enough for apps without pictures.
- The checker cannot test hardware, permissions or how a screen looks.
- A file from someone else is code that person wrote. PUB limits what it can do, not what it claims to calculate.
