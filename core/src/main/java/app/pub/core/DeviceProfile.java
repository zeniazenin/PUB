package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * The phone an app is written for, as it travels outside PUB: the same context PUB gives its own builder (model, screen,
 * text size, style, hardware), placed in the authoring guide a user saves from Settings and read back by the desktop
 * tools, which pass it to the app as init's device and to the behavior checks. It is data: no accounts, locations,
 * identifiers or app data are in it.
 */
public final class DeviceProfile {
    private DeviceProfile() {}

    /** Markers around the profile in the authoring guide, so tools find it without understanding the rest. */
    public static final String BEGIN = "<!-- pub-device:begin -->", END = "<!-- pub-device:end -->";
    public static final int MAX_CHARS = 400_000;

    /**
     * The fields of the profile a running app receives as init's device (what the host's device context holds). The
     * rest of the profile (layout, language, access settings, build environment) informs whoever writes the app and
     * is never given to it, so an app must not read it.
     */
    public static final java.util.List<String> APP_FIELDS = java.util.List.of("schemaVersion", "hardware", "manufacturer", "model",
        "androidVersion", "apiLevel", "runtime", "javascriptEngine", "microphonePresent", "microphoneGloballyBlocked", "fontScale",
        "screenWidthDp", "screenHeightDp", "uiTheme", "styleGuide", "hostUid", "cloudConnection");

    /** The device a running app would receive on the phone [profile] describes: its {@link #APP_FIELDS} only. */
    public static JsonObject forApp(JsonObject profile) {
        JsonObject device = new JsonObject();
        if (profile != null) for (String field : APP_FIELDS) if (profile.has(field)) device.add(field, profile.get(field).deepCopy());
        // The profile leaves these two out; a running app always has them.
        if (!device.has("hostUid")) device.addProperty("hostUid", 10_000);
        if (!device.has("cloudConnection")) device.addProperty("cloudConnection", false);
        return device;
    }

    /** The profile as a block of the authoring guide: the markers around one fenced JSON object. */
    public static String embed(String json) {
        JsonObject profile = parse(json);
        return BEGIN + "\n```json\n" + profile + "\n```\n" + END;
    }

    /**
     * The profile in [text]: a JSON object on its own, or the block {@link #embed} wrote somewhere in a document. Null
     * when there is none or it is not a JSON object.
     */
    public static JsonObject extract(String text) {
        if (text == null || text.length() > 4_000_000) return null;
        String candidate = text.strip();
        int begin = candidate.indexOf(BEGIN);
        if (begin >= 0) {
            int end = candidate.indexOf(END, begin);
            if (end < 0) return null;
            candidate = candidate.substring(begin + BEGIN.length(), end).strip();
            if (candidate.startsWith("```")) {
                int line = candidate.indexOf('\n');
                int fence = candidate.lastIndexOf("```");
                if (line < 0 || fence <= line) return null;
                candidate = candidate.substring(line + 1, fence).strip();
            }
        }
        try { return parse(candidate); } catch (RuntimeException invalid) { return null; }
    }

    private static JsonObject parse(String json) {
        if (json == null || json.length() > MAX_CHARS) throw new IllegalArgumentException("Device profile is missing or too large");
        UiPacket.checkJsonDepth(json);
        JsonElement parsed = JsonParser.parseString(json);
        if (!parsed.isJsonObject()) throw new IllegalArgumentException("Device profile must be a JSON object");
        return parsed.getAsJsonObject();
    }

    /**
     * A typical phone, for writing and checking an app when the user's own profile is not at hand: a 6.3 inch screen,
     * default text size, PUB's default style, light theme, and the common hardware. An app must still check
     * device.hardware and handle what is missing, since the real phone may differ.
     */
    public static JsonObject generic() {
        JsonObject device = new JsonObject();
        device.addProperty("schemaVersion", 1);
        device.addProperty("profile", "generic");
        device.addProperty("profileNote", "Not a real phone: typical values. Save the authoring guide from PUB (Settings, Build on a computer) for the user's own phone.");
        device.addProperty("manufacturer", "Generic");
        device.addProperty("model", "Android phone");
        device.addProperty("androidVersion", "15");
        device.addProperty("apiLevel", 35);
        device.addProperty("runtime", AppPackage.RUNTIME);
        device.addProperty("javascriptEngine", "Rhino interpreter");
        device.addProperty("locale", "en-US");
        device.addProperty("fontScale", 1.0);
        device.addProperty("screenWidthDp", 411);
        device.addProperty("screenHeightDp", 891);
        // As the host reports it: the theme the style guide resolves to, so the two fields never disagree.
        device.addProperty("uiTheme", StyleGuide.DEFAULT.dark(false) ? "dark" : "light");
        device.add("styleGuide", StyleGuide.DEFAULT.toJsonObject());
        device.addProperty("microphonePresent", true);
        device.addProperty("microphoneGloballyBlocked", false);
        device.addProperty("cameraPresent", true);
        device.addProperty("gpsPresent", true);
        JsonObject layout = new JsonObject();
        layout.addProperty("density", 2.625);
        layout.addProperty("orientation", "portrait");
        layout.addProperty("fontScale", 1.0);
        layout.addProperty("layoutDirection", "ltr");
        layout.addProperty("measuredBuilderViewportWidthDp", 411);
        layout.addProperty("measuredBuilderViewportHeightDp", 760);
        layout.addProperty("contentPaddingDp", 20);
        layout.addProperty("columnSpacingDp", 12);
        device.add("layoutContext", layout);
        JsonObject hardware = new JsonObject();
        hardware.addProperty("inventoryScope", "Typical values, not measured. Detection does not imply PUB support or a user grant.");
        JsonArray sensors = new JsonArray();
        for (String sensor : new String[]{"accelerometer", "gyroscope", "magnetic_field", "gravity", "linear_acceleration", "rotation_vector", "light", "proximity", "step_counter", "step_detector"}) sensors.add(sensor);
        hardware.add("sensors", sensors);
        JsonObject cameras = new JsonObject();
        cameras.addProperty("present", true);
        cameras.addProperty("cameraCount", 2);
        hardware.add("cameras", cameras);
        device.add("hardware", hardware);
        device.addProperty("supportedCapabilities", String.join(", ", new java.util.TreeSet<>(HardwareContract.CAPABILITIES)));
        return device;
    }
}
