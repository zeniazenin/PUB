package app.pub.kit;

import app.pub.core.AppIcon;
import app.pub.core.AppPackage;
import app.pub.core.AppTestSuite;
import app.pub.core.ChecksReport;
import app.pub.core.DeviceProfile;
import app.pub.core.FilesContract;
import app.pub.core.HardwareContract;
import app.pub.core.PhoneFilesContract;
import app.pub.core.ProjectBundle;
import app.pub.core.ScriptEngine;
import app.pub.core.UiPacket;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks an app the way the phone would meet it, without a phone: the package is already validated by
 * {@link AppPackage#parse}; this loads the source into the same engine ({@link ScriptEngine}), starts it with the
 * device profile, validates every screen it returns ({@link UiPacket}), sends the events PUB sends on its own, and runs
 * the app's behavior checks ({@link AppTestSuite.Run}) exactly as PUB's builder runs them.
 *
 * <p>What it cannot show: how the screen looks, real hardware, permissions, saved data from earlier sessions, and the
 * phone's speed. An error means the app would fail on the phone; a warning is something to look at.
 */
final class Checker {
    /** A desktop is several times faster than a phone, where an event is stopped at 150 ms. */
    static final long SLOW_MILLIS = 25;

    static final class Result {
        final List<String> info = new ArrayList<>(), errors = new ArrayList<>(), warnings = new ArrayList<>(), screen = new ArrayList<>();
        ChecksReport checks;
        boolean ok() { return errors.isEmpty(); }
    }

    /** The app failed in a way the author must fix. */
    private static final class Failure extends RuntimeException {
        Failure(String message) { super(message); }
    }

    private final ProjectBundle app;
    private final JsonObject device;
    private final Result result = new Result();
    private final Set<String> problems = new LinkedHashSet<>(), cautions = new LinkedHashSet<>();
    private double slowestMillis;

    private Checker(ProjectBundle app, JsonObject device) { this.app = app; this.device = device; }

    static Result check(AppPackage pkg, JsonObject profile) {
        // What a running app gets of the profile, so an app that reads an author-only field fails here, not on the phone.
        JsonObject device = DeviceProfile.forApp(profile);
        // Once without keeping anything: Java loads the engine's classes as they are first used, and that start-up cost
        // must not be mistaken for a slow app.
        new Checker(pkg.app, device).run(pkg);
        Checker checker = new Checker(pkg.app, device);
        checker.run(pkg);
        return checker.result;
    }

    private void run(AppPackage pkg) {
        result.info.add(app.name + ": " + app.description);
        result.info.add("Capabilities: " + (app.capabilities.isEmpty() ? "none" : String.join(", ", new java.util.TreeSet<>(app.capabilities))));
        result.info.add("Source: " + app.source.length() + " of " + ScriptEngine.MAX_SOURCE + " characters. Graphics: " + app.assets.size() + " of 8. Package: "
            + pkg.toJson().getBytes(StandardCharsets.UTF_8).length + " bytes.");
        for (String note : pkg.notes) problems.add(note);
        lint();
        try {
            UiPacket first = start(new ScriptEngine(), true);
            result.screen.addAll(AppTestSuite.visibleLines(first.ui));
            result.info.add("First screen: " + countNodes(first.ui) + " of 60 nodes, " + first.ui.toString().length() + " characters of a packet's " + ScriptEngine.MAX_MESSAGE + ".");
            if (result.screen.isEmpty()) cautions.add("The first screen shows no text at all.");
            hostEvents();
        } catch (Failure failure) {
            problems.add(failure.getMessage());
        }
        if (problems.isEmpty() || !pkg.tests.isEmpty()) behaviorChecks(pkg.tests);
        if (pkg.tests.isEmpty()) cautions.add("No behavior checks. Add tests.json with 3-8 checks: PUB keeps them with the app and uses them when it is edited on the phone.");
        if (AppIcon.pictogram(app) == null) cautions.add("No launcher icon, so PUB shows a neutral symbol. Add icon.json.");
        else if (AppIcon.tooBusy(AppIcon.pictogram(app))) cautions.add("The launcher icon is busier than PUB's style: aim for at most " + AppIcon.SIMPLE_SHAPES + " shapes.");
        if (slowestMillis > SLOW_MILLIS) cautions.add(String.format(java.util.Locale.ROOT,
            "The slowest event took %.0f ms on this computer. A phone is several times slower and stops an event at 150 ms: do less work per event.", slowestMillis));
        result.errors.addAll(problems);
        result.warnings.addAll(cautions);
    }

    /** Words in the source that name things PUB's runtime does not have. They may sit in a string, so this only warns. */
    private static final Pattern ABSENT = Pattern.compile("(?<![.\\w$])(setTimeout|setInterval|requestAnimationFrame|console|fetch|XMLHttpRequest|localStorage|sessionStorage|document|window|require|Intl|importPackage)\\s*[.(]");

    private void lint() {
        Set<String> seen = new LinkedHashSet<>();
        Matcher matcher = ABSENT.matcher(app.source);
        while (matcher.find()) {
            String word = matcher.group(1);
            // A name the app defines itself is the app's own.
            if (!Pattern.compile("\\b(var|let|const|function)\\s+" + word + "\\b").matcher(app.source).find()) seen.add(word);
        }
        if (!seen.isEmpty()) cautions.add("The source mentions " + String.join(", ", seen) + ". If that is the browser or Node feature, PUB's runtime does not have it and the line fails when it runs.");
        for (String capability : new java.util.TreeSet<>(app.capabilities)) {
            String needs = switch (capability) {
                case "storage.project" -> "storage.save";
                case FilesContract.CAPABILITY -> FilesContract.EFFECT;
                case "microphone.pitch" -> "microphone.start";
                default -> capability;
            };
            if (!app.source.contains(needs)) cautions.add("The app declares " + capability + " but its source never mentions " + (needs.equals(capability) ? "it" : needs)
                + ". Declare only what the app uses: PUB shows people what an app asks for.");
        }
    }

    private UiPacket start(ScriptEngine engine, boolean report) {
        try { engine.load(app.source); }
        catch (ScriptEngine.BudgetExceeded slow) { throw new Failure("Loading the source took longer than 150 ms. Do no work at the top level of the script."); }
        catch (RuntimeException error) { throw new Failure("The source does not load: " + ProjectFolder.firstLine(error.getMessage()) + ". If the line looks correct, it probably uses syntax this engine lacks (default parameters, spread, classes, ?., ??, async); see \"JavaScript the runtime supports\" in the guide."); }
        UiPacket packet = dispatch(engine, AppTestSuite.Run.initEvent(device), "init");
        if (report) for (JsonElement item : packet.effects) {
            JsonObject effect = item.getAsJsonObject();
            String type = effect.get("type").getAsString();
            if (type.equals("microphone.start")) cautions.add("init starts the microphone. PUB ignores that: listening must start from a button.");
            if (type.equals("hardware.request") && !PhoneFilesContract.CAPABILITY.equals(effect.get("capability").getAsString())) {
                if (!"ai".equals(effect.get("capability").getAsString())) cautions.add("init sends a hardware request (" + effect.get("capability").getAsString() + "). Hardware access must start from a button the user taps.");
            }
        }
        return packet;
    }

    /** One event through the engine, validated like the host validates it, with the things only the host would notice. */
    private UiPacket dispatch(ScriptEngine engine, JsonObject event, String during) {
        String answer;
        long started = System.nanoTime();
        try { answer = engine.dispatch(event.toString()); }
        catch (ScriptEngine.BudgetExceeded slow) { throw new Failure("The " + during + " event ran longer than 150 ms and was stopped."); }
        catch (RuntimeException error) { throw new Failure("The " + during + " event failed: " + ProjectFolder.firstLine(error.getMessage())); }
        slowestMillis = Math.max(slowestMillis, (System.nanoTime() - started) / 1_000_000.0);
        UiPacket packet;
        try { packet = UiPacket.parse(answer); }
        catch (RuntimeException error) { throw new Failure("The " + during + " event returned a screen PUB rejects: " + ProjectFolder.firstLine(error.getMessage())); }
        inspect(packet, during);
        return packet;
    }

    private void inspect(UiPacket packet, String during) {
        for (JsonElement item : packet.effects) {
            JsonObject effect = item.getAsJsonObject();
            String type = effect.get("type").getAsString();
            String needs = switch (type) {
                case "storage.save" -> "storage.project";
                case "microphone.start" -> "microphone.pitch";
                case "hardware.request" -> effect.get("capability").getAsString();
                default -> FilesContract.EFFECT.equals(type) ? FilesContract.CAPABILITY : null;
            };
            if (needs != null && !app.capabilities.contains(needs)) problems.add("The app sends " + type + " (during " + during + ") without declaring the capability " + needs + ". PUB stops the app for that.");
            if (type.equals("storage.save")) {
                JsonElement data = effect.get("data");
                if (data == null || !data.isJsonObject()) problems.add("storage.save needs data: {…} (during " + during + ").");
                else if (data.toString().length() > 8192) problems.add("storage.save holds " + data.toString().length() + " characters (during " + during + "); the limit is 8192. Keep larger data in files (storage.files).");
            }
        }
        graphics(packet.ui, during, 0);
    }

    private void graphics(JsonElement element, String during, int depth) {
        if (element == null || !element.isJsonObject() || depth > 16) return;
        JsonObject node = element.getAsJsonObject();
        if ("graphic".equals(text(node, "type"))) {
            String id = text(node, "asset");
            JsonElement asset = app.assets.get(id);
            if (asset == null) problems.add("The screen shows the graphic \"" + id + "\" (during " + during + "), but the package has no asset with that id.");
            else if (node.has("highlight") && asset.getAsJsonObject().has("shapes")) {
                Set<String> shapes = new LinkedHashSet<>();
                for (JsonElement shape : asset.getAsJsonObject().getAsJsonArray("shapes")) shapes.add(text(shape.getAsJsonObject(), "id"));
                for (JsonElement highlight : node.getAsJsonArray("highlight")) {
                    if (!shapes.contains(highlight.getAsString())) cautions.add("The graphic \"" + id + "\" highlights \"" + highlight.getAsString() + "\", which is not one of its shapes.");
                }
            }
        }
        JsonElement children = node.get("children");
        if (children != null && children.isJsonArray()) for (JsonElement child : children.getAsJsonArray()) graphics(child, during, depth + 1);
    }

    /** Events PUB sends without the user doing anything in the app, and events from a future PUB: all must still draw a screen. */
    private void hostEvents() {
        ScriptEngine engine = new ScriptEngine();
        start(engine, false);
        String[] events = {
            "{\"type\":\"resume\"}",
            "{\"type\":\"hardwareStopped\"}",
            "{\"type\":\"status\",\"listening\":false,\"message\":\"Microphone off\"}",
            "{\"type\":\"files\",\"id\":\"unknown-request\",\"operation\":\"read\",\"ok\":false,\"code\":\"not_found\",\"message\":\"Not found\"}",
            "{\"type\":\"hardware\",\"id\":\"unknown-request\",\"capability\":\"camera\",\"event\":\"error\",\"data\":{\"code\":\"cancelled\",\"message\":\"Cancelled\"}}",
            "{\"type\":\"hardware\",\"id\":\"unknown-request\",\"capability\":\"ai\",\"event\":\"error\",\"data\":{\"code\":\"offline\",\"message\":\"Could not reach ChatGPT\"}}",
            "{\"type\":\"action\",\"action\":\"an-action-this-app-does-not-have\"}",
            "{\"type\":\"input\",\"action\":\"a-field-this-app-does-not-have\",\"value\":\"x\"}",
            "{\"type\":\"an-event-a-later-pub-might-send\"}",
            "{}"
        };
        for (String event : events) {
            JsonObject parsed = com.google.gson.JsonParser.parseString(event).getAsJsonObject();
            String name = parsed.has("type") ? parsed.get("type").getAsString() : "empty";
            try { dispatch(engine, parsed, name); }
            catch (Failure failure) {
                problems.add(failure.getMessage() + " Every event, also one the app does not know, must return a complete screen.");
                return; // The engine's state is unknown after a failure; one report is enough.
            }
        }
    }

    private void behaviorChecks(AppTestSuite suite) {
        if (suite.isEmpty()) return;
        List<ChecksReport.Entry> entries = new ArrayList<>();
        for (AppTestSuite.TestCase test : suite.tests) {
            AppTestSuite.Run run = new AppTestSuite.Run(test);
            try {
                ScriptEngine engine = new ScriptEngine();
                engine.load(app.source);
                JsonObject event = AppTestSuite.Run.initEvent(device);
                int guard = 0;
                while (event != null) {
                    if (++guard > 2_000) throw new Failure("the app kept answering file requests without settling");
                    String type = event.has("type") ? event.get("type").getAsString() : "event";
                    event = run.next(dispatch(engine, event, type));
                }
            } catch (Failure failure) {
                run.fail(failure.getMessage());
            } catch (RuntimeException | ScriptEngine.BudgetExceeded error) {
                run.fail(ProjectFolder.firstLine(error.getMessage()));
            }
            entries.add(run.entry());
        }
        result.checks = ChecksReport.of(entries);
        for (ChecksReport.Entry entry : result.checks.failures()) problems.add("Check \"" + entry.name + "\" failed: " + entry.detail);
    }

    private static int countNodes(JsonElement element) {
        if (element == null || !element.isJsonObject()) return 0;
        int count = 1;
        JsonElement children = element.getAsJsonObject().get("children");
        if (children != null && children.isJsonArray()) for (JsonElement child : children.getAsJsonArray()) count += countNodes(child);
        return count;
    }

    private static String text(JsonObject node, String key) {
        JsonElement value = node.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }
}
