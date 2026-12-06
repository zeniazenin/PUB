package app.pub.kit;

import app.pub.core.AppIcon;
import app.pub.core.AppPackage;
import app.pub.core.DeviceProfile;
import com.google.gson.JsonObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

/** pub-kit end to end, on real folders: what it accepts, what it refuses, and what it writes. */
public class MainTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private static final Path TEMPLATE = Path.of("kit/pub-app-authoring/template/tip-calculator");
    private String output = "";

    private int run(Path cwd, String... args) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int code = Main.run(args, new PrintStream(bytes, true, StandardCharsets.UTF_8), cwd);
        output = bytes.toString(StandardCharsets.UTF_8);
        return code;
    }

    /** A project folder with the given source, capabilities and optional tests. */
    private Path project(String name, String capabilities, String source, String tests) throws IOException {
        Path folder = temp.getRoot().toPath().resolve(name);
        Files.createDirectories(folder);
        Files.writeString(folder.resolve("app.json"), "{\"name\":\"" + name + "\",\"description\":\"A test app.\",\"capabilities\":" + capabilities + "}");
        Files.writeString(folder.resolve("main.js"), source);
        if (tests != null) Files.writeString(folder.resolve("tests.json"), tests);
        return folder;
    }

    private static final String COUNTER = String.join("\r\n",
        "var n = 0;",
        "function dispatch(raw) {",
        "  var e = JSON.parse(raw);",
        "  if (e.type === 'action' && e.action === 'add') n++;",
        "  return JSON.stringify({ui: {type: 'column', children: [{type: 'text', text: 'Count: ' + n}, {type: 'button', label: 'Add', action: 'add'}]}, effects: []});",
        "}");
    private static final String COUNTS = "[{\"name\":\"Adds one\",\"steps\":[{\"type\":\"action\",\"action\":\"add\"}],\"expect\":[\"Count: 1\"],\"expectAbsent\":[]}]";

    @Test public void theTemplateIsACleanProject() {
        assertEquals(0, run(Path.of("").toAbsolutePath(), "check", TEMPLATE.toString()));
        assertTrue(output, output.contains("Behavior checks: 7 of 7 passed"));
        assertTrue(output, output.contains("| Total: $120.00"));
        assertTrue(output, output.contains("RESULT: OK"));
        // The example has nothing an author should not imitate (a timing warning would only say this computer is busy).
        for (String warning : new String[]{"No launcher icon", "No behavior checks", "The source mentions", "but its source never mentions"}) assertFalse(output, output.contains(warning));
        assertFalse(output.contains("Errors"));
    }

    @Test public void packWritesAFileThatReadsBackAndUnpacksToTheSameProject() throws IOException {
        Path work = temp.getRoot().toPath();
        Path file = work.resolve("out/tips.pubapp");
        assertEquals(0, run(Path.of("").toAbsolutePath(), "pack", TEMPLATE.toString(), "-o", file.toString()));
        assertTrue(output, output.contains("Wrote " + file));
        AppPackage pkg = AppPackage.parse(Files.readString(file));
        assertEquals("Tip Calculator", pkg.app.name);
        assertEquals(7, pkg.tests.tests.size());
        assertNotNull("icon.json became the launcher icon", AppIcon.pictogram(pkg.app));
        assertTrue(pkg.request.startsWith("A tip calculator"));
        assertTrue(pkg.madeWith.startsWith("pub-kit"));
        assertTrue(pkg.notes.isEmpty());

        assertEquals(0, run(work, "unpack", "out/tips.pubapp", "again"));
        for (String name : new String[]{"app.json", "main.js", "tests.json", "icon.json"}) assertTrue(name, Files.isRegularFile(work.resolve("again").resolve(name)));
        assertFalse("The launcher icon is icon.json, not an asset", Files.exists(work.resolve("again/assets")));
        assertEquals(0, run(work, "pack", "again", "-o", "out/again.pubapp"));
        assertEquals(Files.readString(file), Files.readString(work.resolve("out/again.pubapp")));
        // The package file checks like the folder it came from.
        assertEquals(0, run(work, "check", "out/again.pubapp"));
        assertTrue(output.contains("7 of 7 passed"));
        assertEquals("unpack never overwrites a project", 2, run(work, "unpack", "out/tips.pubapp", "again"));
    }

    @Test public void packNamesTheFileAfterTheAppAndKeepsOneLineEnding() throws IOException {
        Path folder = project("Tap Counter", "[]", COUNTER, COUNTS);
        assertEquals(0, run(temp.getRoot().toPath(), "pack", "Tap Counter"));
        Path file = folder.getParent().resolve("tap-counter.pubapp");
        assertTrue(output, Files.isRegularFile(file));
        assertFalse("Windows line endings do not reach the phone", AppPackage.parse(Files.readString(file)).app.source.contains("\r"));
        assertTrue(output.contains("1 of 1 passed"));
        assertTrue(output, output.contains("No launcher icon"));
    }

    @Test public void syntaxTheEngineLacksStopsThePack() throws IOException {
        project("classy", "[]", "class App { }\nfunction dispatch(e) { return '{}'; }", null);
        assertEquals(1, run(temp.getRoot().toPath(), "pack", "classy"));
        assertTrue(output, output.contains("The source does not load"));
        assertTrue(output, output.contains("RESULT: FAILED"));
        assertTrue(output.contains("Nothing was written."));
        assertFalse(Files.exists(temp.getRoot().toPath().resolve("classy.pubapp")));
    }

    @Test public void aFailingCheckIsAnErrorWithItsReason() throws IOException {
        project("off-by-one", "[]", COUNTER.replace("n++", "n += 2"), COUNTS);
        assertEquals(1, run(temp.getRoot().toPath(), "check", "off-by-one"));
        assertTrue(output, output.contains("Behavior checks: 0 of 1 passed"));
        assertTrue(output, output.contains("FAIL  Adds one"));
        assertTrue(output, output.contains("Check \"Adds one\" failed"));
        assertTrue("The reason shows what was on screen", output.contains("Count: 2"));
    }

    @Test public void usingACapabilityWithoutDeclaringItIsAnError() throws IOException {
        String saving = COUNTER.replace("effects: []", "effects: e.type === 'action' ? [{type: 'storage.save', data: {n: n}}] : []");
        project("saver", "[]", saving, COUNTS);
        assertEquals(1, run(temp.getRoot().toPath(), "check", "saver"));
        assertTrue(output, output.contains("without declaring the capability storage.project"));
        project("declared", "[\"storage.project\"]", saving, COUNTS);
        assertEquals(0, run(temp.getRoot().toPath(), "check", "declared"));
        project("unused", "[\"camera\"]", COUNTER, COUNTS);
        assertEquals(0, run(temp.getRoot().toPath(), "check", "unused"));
        assertTrue(output, output.contains("declares camera but its source never mentions it"));
    }

    @Test public void aScreenPubWouldRejectIsAnError() throws IOException {
        project("fancy", "[]", COUNTER.replace("type: 'text', text:", "type: 'marquee', text:"), null);
        assertEquals(1, run(temp.getRoot().toPath(), "check", "fancy"));
        assertTrue(output, output.contains("returned a screen PUB rejects: Unsupported UI component"));
        project("picture", "[]", COUNTER.replace("{type: 'button', label: 'Add', action: 'add'}", "{type: 'graphic', asset: 'chart', description: 'A chart'}"), null);
        assertEquals(1, run(temp.getRoot().toPath(), "check", "picture"));
        assertTrue(output, output.contains("no asset with that id"));
    }

    @Test public void anEventTheAppDoesNotKnowMustStillDrawAScreen() throws IOException {
        String brittle = "function dispatch(raw) { var e = JSON.parse(raw); if (e.type !== 'init' && e.type !== 'action') throw new Error('unexpected ' + e.type);"
            + " return JSON.stringify({ui: {type: 'column', children: [{type: 'text', text: 'Hello'}]}, effects: []}); }";
        project("brittle", "[]", brittle, null);
        assertEquals(1, run(temp.getRoot().toPath(), "check", "brittle"));
        assertTrue(output, output.contains("The resume event failed"));
        assertTrue(output, output.contains("must return a complete screen"));
    }

    @Test public void browserFeaturesInTheSourceAreFlagged() throws IOException {
        project("timer", "[]", COUNTER.replace("n++;", "{ n++; if (n > 100) setTimeout(function() {}, 10); }"), COUNTS);
        assertEquals(0, run(temp.getRoot().toPath(), "check", "timer"));
        assertTrue(output, output.contains("The source mentions setTimeout"));
        // A name the app defines itself is not the browser's.
        project("own", "[]", "var document = {title: 'x'};\n" + COUNTER.replace("'Count: '", "document.title + ': '"), null);
        assertEquals(0, run(temp.getRoot().toPath(), "check", "own"));
        assertFalse(output, output.contains("The source mentions"));
    }

    @Test public void theUsersPhoneIsUsedWhenItsGuideIsBesideTheProject() throws IOException {
        String showsModel = "function dispatch(raw) { var e = JSON.parse(raw); if (e.type === 'init') model = e.device.model; return JSON.stringify({ui: {type: 'column', children: [{type: 'text', text: 'Phone: ' + model}]}, effects: []}); }\nvar model = '';";
        project("phone", "[]", showsModel, null);
        assertEquals(0, run(temp.getRoot().toPath(), "check", "phone"));
        assertTrue(output, output.contains("Phone: a typical phone"));
        assertTrue(output, output.contains("| Phone: Android phone"));

        JsonObject profile = DeviceProfile.generic();
        profile.addProperty("manufacturer", "Acme");
        profile.addProperty("model", "Fold 9");
        Files.writeString(temp.getRoot().toPath().resolve("pub-authoring-guide.md"), "# Guide\n\nText before.\n\n" + DeviceProfile.embed(profile.toString()) + "\n\nText after.\n");
        assertEquals(0, run(temp.getRoot().toPath(), "check", "phone"));
        assertTrue(output, output.contains("Phone: Acme Fold 9, 411 x 891 dp (from pub-authoring-guide.md)"));
        assertTrue(output, output.contains("| Phone: Fold 9"));

        Files.writeString(temp.getRoot().toPath().resolve("other.json"), "{\"manufacturer\":\"Other\",\"model\":\"One\"}");
        assertEquals(0, run(temp.getRoot().toPath(), "check", "phone", "--device", "other.json"));
        assertTrue(output, output.contains("| Phone: One"));
        Files.writeString(temp.getRoot().toPath().resolve("notes.txt"), "no profile here");
        assertEquals(2, run(temp.getRoot().toPath(), "check", "phone", "--device", "notes.txt"));
    }

    @Test public void theAppGetsOnlyTheDeviceFieldsARunningAppGets() throws IOException {
        // The profile also tells the author the language and layout; a running app is not given those.
        String reads = "function dispatch(raw) { var e = JSON.parse(raw); if (e.type === 'init') seen = 'locale ' + e.device.locale + ', layout ' + typeof e.device.layoutContext + ', width ' + e.device.screenWidthDp + ', uid ' + typeof e.device.hostUid; return JSON.stringify({ui: {type: 'column', children: [{type: 'text', text: seen}]}, effects: []}); }\nvar seen = '';";
        project("fields", "[]", reads, null);
        assertEquals(0, run(temp.getRoot().toPath(), "check", "fields"));
        assertTrue(output, output.contains("| locale undefined, layout undefined, width 411, uid number"));
        assertTrue(DeviceProfile.generic().has("locale"));
        assertEquals(DeviceProfile.APP_FIELDS.size(), DeviceProfile.forApp(DeviceProfile.generic()).size());
    }

    @Test public void whatCannotBeReadSaysWhy() throws IOException {
        Path work = temp.getRoot().toPath();
        assertEquals(1, run(work, "check", "missing.pubapp"));
        assertTrue(output, output.contains("does not exist"));
        Files.createDirectories(work.resolve("empty"));
        assertEquals(1, run(work, "check", "empty"));
        assertTrue(output, output.contains("No app.json"));
        Files.writeString(work.resolve("junk.pubapp"), "hello");
        assertEquals(1, run(work, "check", "junk.pubapp"));
        assertTrue(output, output.contains("not valid JSON"));
        Path bad = project("bad-tests", "[]", COUNTER, "[{\"name\":\"\"}]");
        assertEquals(1, run(work, "check", bad.getFileName().toString()));
        assertTrue(output, output.contains("behavior checks are not valid"));
        Files.writeString(project("bad-icon", "[]", COUNTER, null).resolve("icon.json"), "{\"shapes\":[{\"id\":\"t\",\"type\":\"text\",\"x\":1,\"y\":1,\"text\":\"A\",\"size\":10}]}");
        assertEquals(1, run(work, "check", "bad-icon"));
        assertTrue(output, output.contains("icon.json"));
        assertEquals(0, run(work));
        assertTrue(output.contains("pub-kit unpack"));
        assertEquals(0, run(work, "help"));
        assertTrue(output.contains("pub-kit check"));
        assertEquals(2, run(work, "frobnicate"));
        assertEquals(2, run(work, "check", "empty", "--bogus"));
    }
}
