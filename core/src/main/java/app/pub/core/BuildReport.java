package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The builder's own account of one build, returned beside the package: what it did for the user's instructions and,
 * for each one it could not do or could only partly do, what and why. PUB shows it to the user as its reply, so an
 * instruction is never dropped silently.
 *
 * <p>The report travels as an optional top-level "report" field of the generation response and is removed before the
 * package is parsed, like "tests". It is read leniently (long strings shortened, extra entries dropped); a missing or
 * unusable report is simply absent and never fails a build.
 *
 * <pre>"report":{"summary":"…","done":["…"],"notDone":[{"what":"…","why":"…"}]}</pre>
 */
public final class BuildReport {
    public static final int MAX_SUMMARY = 600;
    public static final int MAX_DONE = 10;
    public static final int MAX_NOT_DONE = 8;
    public static final int MAX_ITEM = 300;
    /** A report larger than this is ignored. */
    public static final int MAX_JSON_CHARS = 20_000;

    /** One instruction the build could not carry out, or only in part. */
    public static final class Gap {
        public final String what, why;
        private Gap(String what, String why) { this.what = what; this.why = why; }
    }

    public final String summary;
    public final List<String> done;
    public final List<Gap> notDone;

    private BuildReport(String summary, List<String> done, List<Gap> notDone) {
        this.summary = summary; this.done = Collections.unmodifiableList(done); this.notDone = Collections.unmodifiableList(notDone);
    }

    /**
     * What PUB tells the user after the build: the summary, what was done, and what could not be done with the reason.
     */
    public String toText() {
        StringBuilder out = new StringBuilder(summary);
        if (!done.isEmpty()) {
            if (out.length() > 0) out.append("\n\n");
            out.append("Done:");
            for (String item : done) out.append("\n• ").append(item);
        }
        if (!notDone.isEmpty()) {
            if (out.length() > 0) out.append("\n\n");
            out.append("Couldn't do:");
            for (Gap gap : notDone) out.append("\n• ").append(gap.what).append(gap.why.isEmpty() ? "" : ": " + gap.why);
        }
        return out.toString();
    }

    /** A generation response without its report, and the report when it had a usable one. */
    public static final class Extracted {
        public final String packageJson;
        /** Null when the response had no report or its report was unusable. */
        public final BuildReport report;
        private Extracted(String packageJson, BuildReport report) { this.packageJson = packageJson; this.report = report; }
    }

    /**
     * Removes the optional top-level "report" field from a generation response so the package keeps its own fixed
     * field set. Text that is not a JSON object is returned unchanged for the package parser to reject.
     */
    public static Extracted extract(String generationJson) {
        if (generationJson == null || generationJson.length() > ProjectBundle.MAX_PACKAGE_CHARS + AppTestSuite.MAX_JSON_CHARS + MAX_JSON_CHARS) {
            return new Extracted(generationJson, null);
        }
        JsonElement root;
        try {
            UiPacket.checkJsonDepth(generationJson);
            root = JsonParser.parseString(generationJson);
        } catch (RuntimeException error) {
            return new Extracted(generationJson, null);
        }
        if (!root.isJsonObject() || !root.getAsJsonObject().has("report")) return new Extracted(generationJson, null);
        JsonObject object = root.getAsJsonObject();
        JsonElement report = object.remove("report");
        return new Extracted(object.toString(), read(report));
    }

    /** The report in {@code value}, or null when it says nothing usable. */
    private static BuildReport read(JsonElement value) {
        try {
            if (value == null || !value.isJsonObject() || value.toString().length() > MAX_JSON_CHARS) return null;
            JsonObject o = value.getAsJsonObject();
            String summary = string(o.get("summary"), MAX_SUMMARY);
            List<String> done = new ArrayList<>();
            JsonElement doneList = o.get("done");
            if (doneList != null && doneList.isJsonArray()) {
                for (JsonElement element : doneList.getAsJsonArray()) {
                    if (done.size() >= MAX_DONE) break;
                    String item = string(element, MAX_ITEM);
                    if (!item.isEmpty()) done.add(item);
                }
            }
            List<Gap> gaps = new ArrayList<>();
            JsonElement gapList = o.get("notDone");
            if (gapList != null && gapList.isJsonArray()) {
                for (JsonElement element : gapList.getAsJsonArray()) {
                    if (gaps.size() >= MAX_NOT_DONE) break;
                    if (element.isJsonObject()) {
                        String what = string(element.getAsJsonObject().get("what"), MAX_ITEM);
                        if (!what.isEmpty()) gaps.add(new Gap(what, string(element.getAsJsonObject().get("why"), MAX_ITEM)));
                    } else {
                        String what = string(element, MAX_ITEM);
                        if (!what.isEmpty()) gaps.add(new Gap(what, ""));
                    }
                }
            }
            if (summary.isEmpty() && done.isEmpty() && gaps.isEmpty()) return null;
            return new BuildReport(summary, done, gaps);
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** A report made by the host, for example in tests. Blank entries are left out. */
    public static BuildReport of(String summary, List<String> done, List<String[]> notDone) {
        JsonObject o = new JsonObject();
        o.addProperty("summary", summary == null ? "" : summary);
        JsonArray doneList = new JsonArray();
        for (String item : done) doneList.add(item);
        o.add("done", doneList);
        JsonArray gapList = new JsonArray();
        for (String[] gap : notDone) {
            JsonObject item = new JsonObject();
            item.addProperty("what", gap[0]);
            item.addProperty("why", gap.length > 1 ? gap[1] : "");
            gapList.add(item);
        }
        o.add("notDone", gapList);
        BuildReport report = read(o);
        if (report == null) throw new IllegalArgumentException("Empty build report.");
        return report;
    }

    private static String string(JsonElement value, int limit) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return "";
        String cleaned = Conversation.clean(value.getAsString());
        return cleaned.isEmpty() ? "" : ChecksReport.clip(cleaned, limit);
    }
}
