package app.pub.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A PUB app as one file a person can keep, send or write on a computer and import on a phone: the app's package
 * ({@link ProjectBundle}: name, description, capabilities, source, graphics and icon) and, beside it, its behavior
 * checks and the request it was made from.
 *
 * <pre>{"format":"pub-app","formatVersion":1,"runtime":"pub/1","app":{…},"tests":[…],"request":"…","madeWith":"…"}</pre>
 *
 * Only format, formatVersion and app are required. A file never carries an app's saved data, files, photos, access
 * rules, research, UI plan or builder conversation. Everything in it is untrusted data: the package is validated by
 * {@link ProjectBundle#parse}, exactly like a package a model wrote, and the host assigns the app's identity when it
 * saves it. {@link #parse} also accepts the package as PUB's builder model returns it (the bundle's fields at the top
 * level, with optional tests and report beside them) and a Markdown code fence around either form, so the answer of any
 * assistant that follows the builder contract can be imported as it is.
 *
 * <p>Error messages are short, say what is wrong and never quote the file.
 */
public final class AppPackage {
    public static final String FORMAT = "pub-app";
    public static final int FORMAT_VERSION = 1;
    /** The runtime contract the app was written for; a file may omit it. */
    public static final String RUNTIME = "pub/1";
    public static final String EXTENSION = ".pubapp";
    /** The type the file is saved as: Android has no type of its own for the extension. */
    public static final String MIME = "application/octet-stream";
    /** A file's characters: a full package, a full suite and the envelope. */
    public static final int MAX_CHARS = ProjectBundle.MAX_PACKAGE_CHARS + AppTestSuite.MAX_JSON_CHARS + 100_000;
    /** A file's bytes; read no more than this before parsing. */
    public static final int MAX_BYTES = 20_000_000;
    public static final int MAX_REQUEST = AppSpec.MAX_REQUEST;
    public static final int MAX_MADE_WITH = 80;

    private static final Set<String> ENVELOPE = Set.of("format", "formatVersion", "runtime", "app", "tests", "request", "madeWith");

    public final ProjectBundle app;
    /** The app's behavior checks; never null, {@link AppTestSuite#EMPTY} when the file has none or they were invalid. */
    public final AppTestSuite tests;
    /** What the app was asked to be, in the words of whoever asked; null when the file does not say. */
    public final String request;
    /** What wrote the file (a PUB version, a tool); informational, null when absent. */
    public final String madeWith;
    /** What was left out or changed while reading the file, as plain sentences for the user. Empty when nothing was. */
    public final List<String> notes;

    private AppPackage(ProjectBundle app, AppTestSuite tests, String request, String madeWith, List<String> notes) {
        this.app = app; this.tests = tests == null ? AppTestSuite.EMPTY : tests; this.request = request; this.madeWith = madeWith;
        this.notes = List.copyOf(notes);
    }

    /** A package to write. The app's pictures must be complete; request and madeWith may be null. */
    public static AppPackage of(ProjectBundle app, AppTestSuite tests, String request, String madeWith) {
        if (app == null) throw invalid("There is no app to package.");
        requireReady(app);
        return new AppPackage(app, tests, clean(request, MAX_REQUEST), clean(madeWith, MAX_MADE_WITH), List.of());
    }

    /** Reads a package file's text. Throws IllegalArgumentException with a message for the user when it cannot be used. */
    public static AppPackage parse(String file) {
        if (file == null || file.isBlank()) throw invalid("The file is empty.");
        if (file.length() > MAX_CHARS) throw invalid("The file is too large to be a PUB app.");
        String text = unwrap(file);
        JsonObject root;
        try {
            UiPacket.checkJsonDepth(text);
            JsonElement parsed = strictTree(text);
            if (!parsed.isJsonObject()) throw invalid("This is not a PUB app: the file must hold one JSON object.");
            root = parsed.getAsJsonObject();
        } catch (IllegalArgumentException error) {
            throw error.getMessage() != null && error.getMessage().startsWith("This is not") ? error : invalid("This is not a PUB app: the file is not valid JSON.");
        } catch (IOException | RuntimeException error) {
            throw invalid("This is not a PUB app: the file is not valid JSON.");
        }
        List<String> notes = new ArrayList<>();
        JsonObject app;
        JsonElement tests;
        String request = null, madeWith = null;
        if (root.has("format") || root.has("app")) {
            if (!FORMAT.equals(string(root.get("format")))) throw invalid("This is not a PUB app: its format is not \"" + FORMAT + "\".");
            for (String key : root.keySet()) if (!ENVELOPE.contains(key)) throw invalid("This PUB app file has a field PUB does not know: " + clip(key));
            JsonElement version = root.get("formatVersion");
            if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber()) throw invalid("This PUB app file does not say which format version it is.");
            double number = version.getAsDouble();
            if (number != Math.rint(number) || number < 1) throw invalid("This PUB app file does not say which format version it is.");
            if (number > FORMAT_VERSION) throw invalid("This app was packaged for a newer PUB. Update PUB to import it.");
            if (root.has("runtime") && !RUNTIME.equals(string(root.get("runtime")))) throw invalid("This app was written for a runtime this PUB does not have.");
            if (!root.has("app") || !root.get("app").isJsonObject()) throw invalid("This PUB app file holds no app.");
            app = root.getAsJsonObject("app");
            tests = root.get("tests");
            request = optionalText(root, "request", MAX_REQUEST);
            madeWith = optionalText(root, "madeWith", MAX_MADE_WITH);
        } else {
            // The builder's own answer shape: the package fields at the top level, tests and report beside them.
            if (!root.has("source")) throw invalid("This is not a PUB app: it has no \"app\" and no \"source\".");
            app = root.deepCopy();
            tests = app.remove("tests");
            app.remove("report");
        }
        ProjectBundle bundle;
        try { bundle = ProjectBundle.parse(app.toString()); }
        catch (RuntimeException error) { throw invalid("The app in this file is not valid: " + reason(error)); }
        requireReady(bundle);
        if (bundle.icon != null && AppIcon.pictogram(bundle) == null) {
            // As in a build: an icon that is not a pictogram is not used; its asset stays, since the app may show it.
            bundle = AppIcon.withoutIcon(bundle);
            notes.add("Its launcher icon is not a PUB pictogram, so the app has no icon.");
        }
        AppTestSuite suite = AppTestSuite.EMPTY;
        if (tests != null && !tests.isJsonNull()) {
            try { suite = AppTestSuite.parse(tests.toString()); }
            catch (RuntimeException error) { notes.add("Its behavior checks are not valid and were left out."); }
        }
        return new AppPackage(bundle, suite, request, madeWith, notes);
    }

    /**
     * This package with the launcher icon of [existing] when it has none of its own: what a build does when a change
     * returns an app without its icon. Used when an import replaces a saved app.
     */
    public AppPackage keepingIconOf(ProjectBundle existing) {
        if (existing == null || app.icon != null) return this;
        JsonObject icon = AppIcon.pictogram(existing);
        ProjectBundle with = icon == null ? null : AppIcon.withIcon(app, icon);
        return with == null ? this : new AppPackage(with, tests, request, madeWith, notes);
    }

    /** The file's text: indented JSON in a fixed field order, readable in any editor. Round-trips through {@link #parse}. */
    public String toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("formatVersion", FORMAT_VERSION);
        root.addProperty("runtime", RUNTIME);
        if (madeWith != null) root.addProperty("madeWith", madeWith);
        if (request != null) root.addProperty("request", request);
        root.add("app", orderedApp());
        if (!tests.isEmpty()) root.add("tests", com.google.gson.JsonParser.parseString(tests.toJson()));
        return PRETTY.toJson(root) + "\n";
    }

    /** The package with the fields a reader looks for first (name, description, capabilities) before the long ones. */
    private JsonObject orderedApp() {
        JsonObject source = com.google.gson.JsonParser.parseString(app.toJson()).getAsJsonObject();
        JsonObject ordered = new JsonObject();
        for (String key : new String[]{"name", "description", "capabilities", "icon", "source", "assets"}) if (source.has(key)) ordered.add(key, source.get(key));
        return ordered;
    }

    /** A file name for an app called [name]: lowercase ASCII words joined by '-', then {@link #EXTENSION}. */
    public static String fileName(String name) {
        StringBuilder slug = new StringBuilder();
        for (char c : (name == null ? "" : name).toLowerCase(Locale.ROOT).toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) slug.append(c);
            else if (slug.length() > 0 && slug.charAt(slug.length() - 1) != '-') slug.append('-');
            if (slug.length() >= 40) break;
        }
        while (slug.length() > 0 && slug.charAt(slug.length() - 1) == '-') slug.setLength(slug.length() - 1);
        return (slug.length() == 0 ? "app" : slug.toString()) + EXTENSION;
    }

    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** Without a byte-order mark, surrounding space and one Markdown code fence. */
    private static String unwrap(String file) {
        String text = file.charAt(0) == '﻿' ? file.substring(1) : file;
        text = text.strip();
        if (text.startsWith("```")) {
            int line = text.indexOf('\n');
            text = line < 0 ? "" : text.substring(line + 1);
            int fence = text.lastIndexOf("```");
            if (fence >= 0) text = text.substring(0, fence);
        }
        return text.strip();
    }

    /** Every picture must come with its pixels: a file cannot ask PUB to generate one. */
    private static void requireReady(ProjectBundle bundle) {
        for (var entry : bundle.assets.entrySet()) {
            JsonObject asset = entry.getValue().getAsJsonObject();
            if ("image".equals(asset.get("type").getAsString()) && !asset.has("data")) {
                throw invalid("The picture \"" + entry.getKey() + "\" has no image data. A package must contain its pictures as PNG data; "
                    + "draw it as a vector graphic instead, or add the PNG.");
            }
        }
    }

    private static String reason(RuntimeException error) {
        String message = error instanceof IllegalArgumentException || error instanceof IllegalStateException ? error.getMessage() : null;
        // Messages of the package validators are short and never quote the package; anything else is a shape error.
        return message == null || message.isBlank() || message.length() > 160 ? "a field is missing or has the wrong type." : clip(message) + ".";
    }

    private static String string(JsonElement value) {
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static String optionalText(JsonObject root, String key, int max) {
        JsonElement value = root.get(key);
        if (value == null || value.isJsonNull()) return null;
        String text = string(value);
        if (text == null || text.length() > max) throw invalid("This PUB app file's " + key + " is not text of at most " + max + " characters.");
        return clean(text, max);
    }

    private static String clean(String text, int max) {
        if (text == null || text.isBlank()) return null;
        if (text.length() > max) throw invalid("Text is longer than " + max + " characters.");
        return text.strip();
    }

    private static String clip(String text) {
        String line = text.replaceAll("[\\p{Cntrl}]", " ");
        return line.length() > 80 ? line.substring(0, 80) + "…" : line;
    }

    /** The whole text as a tree, rejecting duplicate fields (which a tree would otherwise silently merge) and trailing content. */
    private static JsonElement strictTree(String text) throws IOException {
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.STRICT);
            JsonElement value = tree(reader);
            if (reader.peek() != JsonToken.END_DOCUMENT) throw new IOException("Trailing content");
            return value;
        }
    }

    private static JsonElement tree(JsonReader reader) throws IOException {
        switch (reader.peek()) {
            case BEGIN_OBJECT: {
                JsonObject object = new JsonObject();
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if (object.has(key)) throw new IOException("Duplicate field");
                    object.add(key, tree(reader));
                }
                reader.endObject();
                return object;
            }
            case BEGIN_ARRAY: {
                JsonArray array = new JsonArray();
                reader.beginArray();
                while (reader.hasNext()) array.add(tree(reader));
                reader.endArray();
                return array;
            }
            case STRING: return new JsonPrimitive(reader.nextString());
            case NUMBER: return new JsonPrimitive(new BigDecimal(reader.nextString()));
            case BOOLEAN: return new JsonPrimitive(reader.nextBoolean());
            case NULL: reader.nextNull(); return JsonNull.INSTANCE;
            default: throw new IOException("Unexpected token");
        }
    }

    private static IllegalArgumentException invalid(String message) { return new IllegalArgumentException(message); }
}
