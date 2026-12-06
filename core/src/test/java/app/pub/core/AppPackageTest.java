package app.pub.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Test;
import static org.junit.Assert.*;

public class AppPackageTest {
    private static final String SOURCE = "var n=0;function dispatch(raw){var e=JSON.parse(raw);if(e.type==='action')n++;return JSON.stringify({ui:{type:'column',children:[{type:'text',text:'Count: '+n},{type:'button',label:'Add',action:'add'}]},effects:[]});}";
    private static final String TESTS = "[{\"name\":\"Adds one\",\"steps\":[{\"type\":\"action\",\"action\":\"add\"}],\"expect\":[\"Count: 1\"],\"expectAbsent\":[]}]";
    private static final String ICON = "{\"type\":\"vector\",\"width\":48,\"height\":48,\"shapes\":[{\"id\":\"dot\",\"type\":\"ellipse\",\"cx\":24,\"cy\":24,\"rx\":12,\"ry\":12,\"fill\":\"primaryContainer\",\"stroke\":\"primary\"}]}";

    private static JsonObject app() {
        JsonObject app = new JsonObject();
        app.addProperty("name", "Counter");
        app.addProperty("description", "Counts taps.");
        app.add("capabilities", JsonParser.parseString("[\"storage.project\"]"));
        app.addProperty("source", SOURCE);
        return app;
    }

    private static JsonObject envelope(JsonObject app) {
        JsonObject root = new JsonObject();
        root.addProperty("format", "pub-app");
        root.addProperty("formatVersion", 1);
        root.add("app", app);
        return root;
    }

    private static String message(String file) {
        return assertThrows(IllegalArgumentException.class, () -> AppPackage.parse(file)).getMessage();
    }

    @Test public void aWrittenPackageReadsBackTheSame() {
        JsonObject withIcon = app();
        withIcon.add("assets", JsonParser.parseString("{\"app-icon\":" + ICON + "}"));
        withIcon.addProperty("icon", "app-icon");
        AppPackage written = AppPackage.of(ProjectBundle.parse(withIcon.toString()), AppTestSuite.parse(TESTS), "  A tap counter  ", "PUB 0.7.0");
        String file = written.toJson();
        assertTrue("Readable in an editor: indented, one field per line", file.startsWith("{\n  \"format\": \"pub-app\",\n  \"formatVersion\": 1,\n  \"runtime\": \"pub/1\","));
        assertTrue("The source is not HTML-escaped", file.contains("e.type==='action'"));
        assertTrue("The name comes before the long source", file.indexOf("\"name\"") < file.indexOf("\"source\""));
        AppPackage read = AppPackage.parse(file);
        assertEquals(written.app.toJson(), read.app.toJson());
        assertEquals(written.tests.toJson(), read.tests.toJson());
        assertEquals("A tap counter", read.request);
        assertEquals("PUB 0.7.0", read.madeWith);
        assertEquals("app-icon", read.app.icon);
        assertTrue(read.notes.isEmpty());
        assertEquals(file, read.toJson());
    }

    @Test public void onlyFormatVersionAndAppAreRequired() {
        AppPackage read = AppPackage.parse(envelope(app()).toString());
        assertEquals("Counter", read.app.name);
        assertTrue(read.tests.isEmpty());
        assertNull(read.request);
        assertNull(read.madeWith);
        assertFalse(read.toJson().contains("\"tests\""));
    }

    @Test public void theBuildersOwnAnswerShapeIsAccepted() {
        JsonObject answer = app();
        answer.add("tests", JsonParser.parseString(TESTS));
        answer.add("report", JsonParser.parseString("{\"summary\":\"Built a counter.\",\"done\":[],\"notDone\":[]}"));
        AppPackage read = AppPackage.parse("﻿  ```json\n" + answer + "\n```\n");
        assertEquals("Counter", read.app.name);
        assertEquals(1, read.tests.tests.size());
        assertTrue(read.notes.isEmpty());
    }

    @Test public void invalidChecksAreLeftOutAndSaid() {
        JsonObject root = envelope(app());
        root.add("tests", JsonParser.parseString("[{\"name\":\"\",\"steps\":[],\"expect\":[]}]"));
        AppPackage read = AppPackage.parse(root.toString());
        assertTrue(read.tests.isEmpty());
        assertEquals(1, read.notes.size());
        assertTrue(read.notes.get(0).contains("behavior checks"));
    }

    @Test public void anIconThatIsNotAPictogramIsNotUsed() {
        JsonObject app = app();
        app.add("assets", JsonParser.parseString("{\"logo\":{\"type\":\"vector\",\"width\":320,\"height\":200,\"shapes\":[{\"id\":\"a\",\"type\":\"rect\",\"x\":0,\"y\":0,\"width\":10,\"height\":10}]}}"));
        app.addProperty("icon", "logo");
        AppPackage read = AppPackage.parse(envelope(app).toString());
        assertNull(read.app.icon);
        assertTrue("The asset stays: the app may show it", read.app.assets.has("logo"));
        assertEquals(1, read.notes.size());
    }

    @Test public void aReplacementKeepsTheSavedAppsIconWhenItBringsNone() {
        JsonObject saved = app();
        saved.add("assets", JsonParser.parseString("{\"app-icon\":" + ICON + "}"));
        saved.addProperty("icon", "app-icon");
        ProjectBundle existing = ProjectBundle.parse(saved.toString());
        AppPackage imported = AppPackage.parse(envelope(app()).toString()).keepingIconOf(existing);
        assertNotNull(AppIcon.pictogram(imported.app));
        AppPackage own = AppPackage.parse(envelope(saved).toString());
        assertSame("An app with its own icon keeps it", own, own.keepingIconOf(existing));
        AppPackage none = AppPackage.parse(envelope(app()).toString());
        assertSame(none, none.keepingIconOf(null));
    }

    @Test public void aPictureMustComeWithItsPixels() {
        JsonObject app = app();
        app.add("assets", JsonParser.parseString("{\"photo\":{\"type\":\"image\",\"prompt\":\"A bird on a branch\"}}"));
        String message = message(envelope(app).toString());
        assertTrue(message, message.contains("\"photo\"") && message.contains("no image data"));
        ProjectBundle unfinished = ProjectBundle.parse(app.toString());
        assertThrows(IllegalArgumentException.class, () -> AppPackage.of(unfinished, null, null, null));
    }

    @Test public void whatIsNotAPackageIsRefusedWithAReason() {
        assertTrue(message("").contains("empty"));
        assertTrue(message("   ").contains("empty"));
        assertTrue(message("not json").contains("not valid JSON"));
        assertTrue(message("[1,2]").contains("one JSON object"));
        assertTrue(message("{\"hello\":1}").contains("no \"app\""));
        assertTrue(message("{".repeat(30)).contains("not valid JSON"));
        assertTrue(message(envelope(app()).toString() + " trailing").contains("not valid JSON"));
        // A duplicate field cannot replace an earlier one.
        assertTrue(message("{\"format\":\"pub-app\",\"formatVersion\":1,\"app\":" + app() + ",\"app\":" + app() + "}").contains("not valid JSON"));
        JsonObject other = envelope(app()); other.addProperty("format", "something-else");
        assertTrue(message(other.toString()).contains("format"));
        JsonObject extra = envelope(app()); extra.addProperty("id", "../../x");
        assertTrue(message(extra.toString()).contains("does not know"));
        JsonObject noApp = envelope(app()); noApp.remove("app"); noApp.addProperty("runtime", "pub/1");
        assertTrue(message(noApp.toString()).contains("no app"));
    }

    @Test public void versionsAndRuntimesItCannotRunAreRefused() {
        JsonObject newer = envelope(app()); newer.addProperty("formatVersion", 2);
        assertTrue(message(newer.toString()).contains("newer PUB"));
        JsonObject missing = envelope(app()); missing.remove("formatVersion");
        assertTrue(message(missing.toString()).contains("format version"));
        JsonObject text = envelope(app()); text.addProperty("formatVersion", "1");
        assertTrue(message(text.toString()).contains("format version"));
        JsonObject fraction = envelope(app()); fraction.addProperty("formatVersion", 1.5);
        assertTrue(message(fraction.toString()).contains("format version"));
        JsonObject runtime = envelope(app()); runtime.addProperty("runtime", "pub/2");
        assertTrue(message(runtime.toString()).contains("runtime"));
    }

    @Test public void theAppIsValidatedLikeAnyPackage() {
        JsonObject network = app(); network.add("capabilities", JsonParser.parseString("[\"network\"]"));
        assertTrue(message(envelope(network).toString()).contains("Unsupported capability"));
        JsonObject identity = app(); identity.addProperty("id", "11111111-1111-1111-1111-111111111111");
        assertTrue("A file cannot choose the app's identity", message(envelope(identity).toString()).contains("not valid"));
        JsonObject long_ = app(); long_.add("source", new JsonPrimitive("x".repeat(ScriptEngine.MAX_SOURCE + 1)));
        assertTrue(message(envelope(long_).toString()).contains("not valid"));
        JsonObject request = envelope(app()); request.addProperty("request", "x".repeat(AppPackage.MAX_REQUEST + 1));
        assertTrue(message(request.toString()).contains("request"));
        assertTrue(message("x".repeat(AppPackage.MAX_CHARS + 1)).contains("too large"));
        // Errors never quote the file.
        JsonObject secret = app(); secret.add("capabilities", JsonParser.parseString("[\"SECRET-CAPABILITY\"]"));
        assertFalse(message(envelope(secret).toString()).contains("SECRET"));
    }

    @Test public void fileNamesAreSafeEverywhere() {
        assertEquals("tip-calculator.pubapp", AppPackage.fileName("Tip Calculator"));
        assertEquals("caf-notes-2.pubapp", AppPackage.fileName("  Café / notes #2  "));
        assertEquals("app.pubapp", AppPackage.fileName("日本語"));
        assertEquals("app.pubapp", AppPackage.fileName(null));
        assertEquals("x.pubapp", AppPackage.fileName("../../x"));
        assertTrue(AppPackage.fileName("a".repeat(200)).length() <= 40 + AppPackage.EXTENSION.length());
    }

    /** The sample app PUB ships is importable as it is, and exports to a file that reads back. */
    @Test public void theBundledSampleIsAPackage() throws Exception {
        String sample = Files.readString(Path.of("app/src/main/assets/samples/tip-calculator.json"));
        AppPackage read = AppPackage.parse(sample);
        assertEquals("Tip Calculator", read.app.name);
        assertEquals(read.app.toJson(), AppPackage.parse(read.toJson()).app.toJson());
    }
}
