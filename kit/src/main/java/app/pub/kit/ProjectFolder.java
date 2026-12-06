package app.pub.kit;

import app.pub.core.AppIcon;
import app.pub.core.AppPackage;
import app.pub.core.GraphicAsset;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * An app as a folder of ordinary files, which is how it is written on a computer:
 *
 * <pre>
 * app.json     {"name":"…","description":"…","capabilities":[…],"request":"…"}   request is optional
 * main.js      the source
 * tests.json   the behavior checks, an array                                       optional
 * icon.json    the launcher icon, {"shapes":[…]} on the 48-unit grid               optional
 * assets/      one file per graphic, named by its asset id: guitar.json            optional
 *              a picture is guitar.json {"type":"image","prompt":"…"} with guitar.png beside it
 * </pre>
 *
 * {@link #read} turns the folder into the text of a package file, which {@link AppPackage#parse} then validates like any
 * other; {@link #write} is the reverse.
 */
final class ProjectFolder {
    private ProjectFolder() {}

    static final String APP = "app.json", SOURCE = "main.js", TESTS = "tests.json", ICON = "icon.json", ASSETS = "assets";
    private static final Set<String> APP_FIELDS = Set.of("name", "description", "capabilities", "request", "icon");
    private static final Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** A problem with the folder that the author can fix; the message says how. */
    static final class Problem extends RuntimeException {
        Problem(String message) { super(message); }
    }

    static boolean isProject(Path path) { return Files.isDirectory(path); }

    /** The folder as the text of a package file. Throws {@link Problem} when a file is missing or malformed. */
    static String read(Path folder) throws IOException {
        Path appFile = folder.resolve(APP), sourceFile = folder.resolve(SOURCE);
        if (!Files.isRegularFile(appFile)) throw new Problem("No " + APP + " in " + folder + ". A project folder holds " + APP + " and " + SOURCE + ".");
        if (!Files.isRegularFile(sourceFile)) throw new Problem("No " + SOURCE + " in " + folder + ".");
        JsonObject described = object(appFile);
        for (String key : described.keySet()) if (!APP_FIELDS.contains(key)) throw new Problem(APP + " has an unknown field \"" + key + "\". Its fields are name, description, capabilities and, optionally, request and icon.");
        for (String key : new String[]{"name", "description", "capabilities"}) if (!described.has(key)) throw new Problem(APP + " needs \"" + key + "\".");

        JsonObject app = new JsonObject();
        app.add("name", described.get("name"));
        app.add("description", described.get("description"));
        app.add("capabilities", described.get("capabilities"));
        // Editors on Windows save CRLF; the phone would count and run the same text either way, so keep one form.
        app.addProperty("source", text(sourceFile).replace("\r\n", "\n"));

        JsonObject assets = new JsonObject();
        Path assetFolder = folder.resolve(ASSETS);
        if (Files.isDirectory(assetFolder)) {
            List<Path> files = new ArrayList<>();
            try (Stream<Path> listing = Files.list(assetFolder)) { listing.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().forEach(files::add); }
            for (Path file : files) {
                String id = file.getFileName().toString().replaceFirst("\\.json$", "");
                if (!GraphicAsset.validId(id)) throw new Problem("assets/" + file.getFileName() + ": an asset id is 1-40 letters, digits, '_' or '-'.");
                JsonObject asset = object(file);
                Path png = assetFolder.resolve(id + ".png");
                if (Files.isRegularFile(png)) {
                    if (Files.size(png) > GraphicAsset.MAX_PNG_BYTES) throw new Problem("assets/" + id + ".png is larger than " + GraphicAsset.MAX_PNG_BYTES / (1024 * 1024) + " MiB.");
                    asset.addProperty("data", Base64.getEncoder().encodeToString(Files.readAllBytes(png)));
                }
                assets.add(id, asset);
            }
        }
        if (described.has("icon")) app.add("icon", described.get("icon"));
        Path iconFile = folder.resolve(ICON);
        if (Files.isRegularFile(iconFile)) {
            if (described.has("icon")) throw new Problem("Give the icon once: either " + ICON + ", or \"icon\" in " + APP + " naming a file in assets.");
            if (assets.has(AppIcon.ASSET_ID)) throw new Problem("assets/" + AppIcon.ASSET_ID + ".json is the id " + ICON + " is stored under. Rename that asset or remove " + ICON + ".");
            JsonObject icon;
            try { icon = AppIcon.fromDesign(text(iconFile)); }
            catch (IllegalArgumentException error) {
                throw new Problem(ICON + ": " + error.getMessage() + ". It is {\"shapes\":[…]} on a " + AppIcon.GRID + "-unit grid: at most " + AppIcon.MAX_SHAPES
                    + " rect, ellipse, line or path shapes with unique ids, no text.");
            }
            assets.add(AppIcon.ASSET_ID, icon);
            app.addProperty("icon", AppIcon.ASSET_ID);
        }
        if (assets.size() > 0) app.add("assets", assets);

        JsonObject root = new JsonObject();
        root.addProperty("format", AppPackage.FORMAT);
        root.addProperty("formatVersion", AppPackage.FORMAT_VERSION);
        root.addProperty("runtime", AppPackage.RUNTIME);
        root.addProperty("madeWith", Main.NAME + " " + Main.version());
        if (described.has("request")) root.add("request", described.get("request"));
        root.add("app", app);
        Path testsFile = folder.resolve(TESTS);
        if (Files.isRegularFile(testsFile)) {
            JsonElement tests = json(testsFile);
            if (!tests.isJsonArray()) throw new Problem(TESTS + " must be a JSON array of checks.");
            root.add("tests", tests);
        }
        return root.toString();
    }

    /** Writes [pkg] as a project folder. Refuses a folder that already holds a project. */
    static void write(AppPackage pkg, Path folder) throws IOException {
        if (Files.exists(folder.resolve(APP)) || Files.exists(folder.resolve(SOURCE))) throw new Problem(folder + " already holds a project. Choose another folder.");
        Files.createDirectories(folder);
        JsonObject bundle = JsonParser.parseString(pkg.app.toJson()).getAsJsonObject();
        JsonObject described = new JsonObject();
        described.add("name", bundle.get("name"));
        described.add("description", bundle.get("description"));
        described.add("capabilities", bundle.get("capabilities"));
        if (pkg.request != null) described.addProperty("request", pkg.request);

        JsonObject assets = bundle.has("assets") ? bundle.getAsJsonObject("assets") : new JsonObject();
        String iconId = pkg.app.icon;
        if (iconId != null) {
            boolean shown = pkg.app.source.contains("'" + iconId + "'") || pkg.app.source.contains("\"" + iconId + "\"") || pkg.app.source.contains("`" + iconId + "`");
            JsonObject icon = AppIcon.pictogram(pkg.app);
            if (icon != null && !shown) {
                // The usual case: the icon is only the launcher's, so it lives in its own file.
                JsonObject design = new JsonObject();
                design.add("shapes", icon.getAsJsonArray("shapes"));
                Files.writeString(folder.resolve(ICON), PRETTY.toJson(design) + "\n");
                assets.remove(iconId);
            } else described.addProperty("icon", iconId);
        }
        Files.writeString(folder.resolve(APP), PRETTY.toJson(described) + "\n");
        Files.writeString(folder.resolve(SOURCE), pkg.app.source);
        if (!pkg.tests.isEmpty()) Files.writeString(folder.resolve(TESTS), PRETTY.toJson(JsonParser.parseString(pkg.tests.toJson())) + "\n");
        if (assets.size() > 0) {
            Path assetFolder = Files.createDirectories(folder.resolve(ASSETS));
            for (var entry : assets.entrySet()) {
                JsonObject asset = entry.getValue().getAsJsonObject().deepCopy();
                if (asset.has("data")) {
                    Files.write(assetFolder.resolve(entry.getKey() + ".png"), GraphicAsset.decodePng(asset.get("data").getAsString()));
                    asset.remove("data");
                }
                Files.writeString(assetFolder.resolve(entry.getKey() + ".json"), compactShapes(asset) + "\n");
            }
        }
    }

    /** A vector asset with one shape per line, which is how people read and edit them; anything else indented. */
    private static String compactShapes(JsonObject asset) {
        if (!asset.has("shapes") || !asset.get("shapes").isJsonArray()) return PRETTY.toJson(asset);
        JsonArray shapes = asset.getAsJsonArray("shapes");
        JsonObject head = asset.deepCopy();
        head.remove("shapes");
        StringBuilder text = new StringBuilder(head.toString());
        text.setLength(text.length() - 1);
        text.append(head.size() > 0 ? "," : "").append("\"shapes\":[\n");
        for (int i = 0; i < shapes.size(); i++) text.append("  ").append(shapes.get(i)).append(i + 1 < shapes.size() ? ",\n" : "\n");
        return text.append("]}").toString();
    }

    private static String text(Path file) throws IOException {
        String content = Files.readString(file, StandardCharsets.UTF_8);
        return content.startsWith("﻿") ? content.substring(1) : content;
    }

    private static JsonElement json(Path file) throws IOException {
        try { return JsonParser.parseString(text(file)); }
        catch (RuntimeException error) { throw new Problem(file.getFileName() + " is not valid JSON: " + firstLine(error.getMessage())); }
    }

    private static JsonObject object(Path file) throws IOException {
        JsonElement value = json(file);
        if (!value.isJsonObject()) throw new Problem(file.getFileName() + " must be a JSON object.");
        return value.getAsJsonObject();
    }

    static String firstLine(String message) {
        if (message == null) return "unknown error";
        String line = message.strip().split("\\R", 2)[0];
        return line.length() > 200 ? line.substring(0, 200) + "…" : line;
    }
}
