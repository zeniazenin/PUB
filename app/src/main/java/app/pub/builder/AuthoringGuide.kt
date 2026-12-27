package app.pub.builder

import app.pub.core.AppIcon
import app.pub.core.AppPackage
import app.pub.core.DeviceProfile
import app.pub.core.JsSupport

/**
 * The authoring guide: everything PUB's own builder is told about writing an app, as one Markdown document for an
 * assistant working outside PUB (any chat model or coding harness). It is assembled from the same constants the builder
 * prompt uses, so it cannot describe a different platform than the phone runs; the copy checked into the desktop kit is
 * compared with [markdown] by a test.
 *
 * With a device context (the JSON [app.pub.HostModel.generationContext] gives the builder) the guide describes that
 * phone; without one it carries [DeviceProfile.generic]. The device block is data the desktop tools read back.
 */
object AuthoringGuide {
    const val FILE_NAME = "pub-authoring-guide.md"
    const val MIME = "text/markdown"

    /** What the saved guide tells whoever reads it about the phone, in the words shown before saving. */
    const val DISCLOSURE = "The guide includes this phone's maker, model, Android version, processor type and memory size, screen and " +
        "text size, language, style guide colours, the hardware Android reports (cameras, sensors, displays and hardware features) and " +
        "which kinds of access you have blocked or allowed for all apps. It has no account, location, files, photos, app data or names " +
        "of paired devices."

    /** Throws IllegalArgumentException when a device context is given that is not one: a phone's guide never silently describes another phone. */
    fun markdown(deviceContext: String? = null): String {
        val device = deviceContext?.let { DeviceProfile.embed(it) }
        val own = device != null
        val appFields = DeviceProfile.APP_FIELDS.joinToString(", ") { "`$it`" }
        return listOf(
            HEADER,
            WORKFLOW,
            DIFFERENCES,
            PACKAGE,
            "## JavaScript the runtime supports\n\n" +
                "The app runs in Rhino ${rhinoVersion()}, an interpreter, not a browser engine. This table was measured against that engine; " +
                "anything under \"Does not work\" fails to load or, where noted, runs wrongly without an error.\n\n" + JsSupport.markdown(),
            "## What a PUB app can and cannot do\n\n" + fenced(BuildEnvironment.capabilitySheet()),
            "## Limits\n\nThe host enforces these numbers; a package beyond them is refused.\n\n" + limits(),
            "## Build environment\n\nPUB's builder instructions, word for word.\n\n" + fenced(BuildEnvironment.CONTRACT),
            "## App contract: package, events, effects, UI components, hardware, files, graphics, behavior checks\n\n" +
                "PUB's builder instructions, word for word. Read with the differences above in mind.\n\n" + fenced(Generator.CONTRACT),
            "## Launcher icon\n\n" +
                "On the phone a separate step designs the icon; outside PUB you write it. In a project folder put the answer this contract asks for " +
                "(`{\"shapes\":[...]}`) in `icon.json`. In a single package file, add the same shapes as a vector asset with the id `${AppIcon.ASSET_ID}` " +
                "(`{\"type\":\"vector\",\"alt\":\"<app name> icon\",\"viewBox\":[0,0,${AppIcon.GRID},${AppIcon.GRID}],\"shapes\":[...]}`) and set `\"icon\":\"${AppIcon.ASSET_ID}\"`. " +
                "An icon with text, with more than ${AppIcon.MAX_SHAPES} shapes or on another grid is dropped when the package is imported, and the app then shows its initial.\n\n" +
                fenced(IconDesigner.CONTRACT),
            "## The phone\n\n" + (if (own)
                "This is the phone the guide was saved from, exactly as PUB describes it to its own builder. Design for this screen, text size " +
                    "and hardware, and still handle hardware that is missing or refused."
            else
                "This copy of the guide was not saved from a phone, so it describes a typical one. Ask the user to save their own guide in PUB " +
                    "(Settings, Build on a computer, Save authoring guide) and use that file instead: it replaces this block with their phone. " +
                    "Until then, check `device.hardware` in the app and handle what is missing.") +
                "\n\nA running app receives only part of this as `device` in its `init` event: $appFields. Everything else in the block " +
                "(layout, language, access settings, build environment) is for you while writing and is not given to the app, so the source " +
                "must not read it. `pub-kit check` gives the app the same reduced object." +
                "\n\n" + (device ?: DeviceProfile.embed(DeviceProfile.generic().toString()))
        ).joinToString("\n\n") + "\n"
    }

    private fun rhinoVersion() = BuildEnvironment.metadata()["runtime"].asString.substringAfter("Rhino ").substringBefore(' ')

    /** Prompt text as a literal block, so Markdown never reinterprets braces, asterisks or underscores in it. */
    private fun fenced(text: String) = "~~~text\n" + text.trim() + "\n~~~"

    private fun limits(): String {
        val limits = BuildEnvironment.metadata().getAsJsonObject("limits")
        return "| Limit | Value |\n|---|---|\n" + limits.entrySet().joinToString("\n") { (name, value) -> "| $name | ${if (value.isJsonPrimitive) value.asString else value.toString()} |" }
    }

    private val HEADER = """
        # PUB app authoring guide

        PUB (Personal Utility Builder) is an Android app that runs small private apps on the user's phone. A PUB app is not an
        Android app, a web page or a script with libraries: it is one JSON package holding synchronous JavaScript that
        answers events with a description of a native screen. PUB draws the screen, owns every permission and keeps the app's
        data on the phone.

        This guide is what PUB tells its own on-phone builder, written out for an assistant working anywhere else: a chat
        model, or a coding agent on a computer. Follow it exactly. Everything not described here does not exist in the
        runtime, and a package that uses it is refused or fails when it runs.

        Guide for PUB ${BuildEnvironment.metadata()["hostVersion"].asString}, package format ${AppPackage.FORMAT} version ${AppPackage.FORMAT_VERSION}, runtime ${AppPackage.RUNTIME}.
    """.trimIndent()

    private val WORKFLOW = """
        ## How to work

        1. Read the user's request, then the capability and limit sections below. If part of the request is impossible in
           PUB, say so before writing code and build the largest real part.
        2. Write the app. With file access, use a project folder (below) and the `pub-kit` tool from the authoring kit.
           Without file access, answer with one package file (below) in a single code block and nothing else in it.
        3. Check it. `pub-kit check <folder>` loads the app in the same engine the phone uses, validates the first screen,
           sends it the events a phone sends and runs the behavior checks. Fix every error it reports. Without the tool,
           reread your source against "JavaScript the runtime supports" and trace each behavior check by hand.
        4. Pack it: `pub-kit pack <folder>` writes `<name>${AppPackage.EXTENSION}`. It writes nothing while the check fails.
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
    """.trimIndent()

    private val DIFFERENCES = """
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
    """.trimIndent()

    private val PACKAGE = """
        ## The package file

        One UTF-8 JSON file named `<app>${AppPackage.EXTENSION}`, at most ${AppPackage.MAX_BYTES / 1_000_000} MB:

        ~~~json
        {
          "format": "${AppPackage.FORMAT}",
          "formatVersion": ${AppPackage.FORMAT_VERSION},
          "runtime": "${AppPackage.RUNTIME}",
          "madeWith": "the tool or assistant that wrote it (optional, at most ${AppPackage.MAX_MADE_WITH} characters)",
          "request": "what the user asked for (optional)",
          "app": {
            "name": "Short name",
            "description": "What it does and its limits",
            "capabilities": [],
            "icon": "${AppIcon.ASSET_ID}",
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
    """.trimIndent()
}
