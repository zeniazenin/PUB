package app.pub.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Which model does which job in the builder. The connected account's catalog gives only IDs and names, so nothing here
 * guesses what a name means. The order is: the user's own choice for the job, then (only while the user leaves model
 * selection automatic) the lead agent's choice for this turn, then the selected model. The agent chooses from the names
 * and from this phone's own {@link Record} of how each model did.
 */
public final class ModelRouting {
    private ModelRouting() {}

    public enum Role {
        LEAD("lead", "Conversation"), RESEARCH("research", "Research"), PLAN("plan", "Screen plan"), BUILD("build", "Building and fixes"),
        REVIEW("review", "Screen check"),
        /** Questions the user's apps ask ({@link AiContract}); not a job of a build, so the lead agent never chooses it. */
        APPS("apps", "AI inside apps");
        public final String id, label;
        Role(String id, String label) { this.id = id; this.label = label; }
        /** The role with this ID, or null. */
        public static Role of(String id) {
            for (Role role : values()) if (role.id.equals(id)) return role;
            return null;
        }
    }

    /**
     * The model for {@code role}. {@code pins} are the user's choices by role ID; {@code chosen} is the lead agent's
     * choice, or null. A model that is not in {@code available} is never used, except {@code selected} itself.
     */
    public static String resolve(Role role, Map<String, String> pins, String chosen, String selected, boolean automatic, Collection<String> available) {
        String pinned = pins.get(role.id);
        if (pinned != null && available.contains(pinned)) return pinned;
        if (automatic && chosen != null && available.contains(chosen)) return chosen;
        return selected;
    }

    /**
     * The model to try once after ChatGPT refused {@code used} for {@code role}: the selected one, or else the next in
     * the server's order that has not failed. Null when there is none, and whenever the user chose the model themself.
     */
    public static String fallback(Role role, Map<String, String> pins, String used, String selected, boolean automatic,
                                  Collection<String> available, Collection<String> failed) {
        if (!automatic || used.equals(pins.get(role.id))) return null;
        if (!selected.equals(used) && !failed.contains(selected) && available.contains(selected)) return selected;
        for (String id : available) if (!id.equals(used) && !failed.contains(id)) return id;
        return null;
    }

    /**
     * How each model did on this phone, per job (a build naturally takes longer than a screen check): jobs that worked or were
     * refused, their time, and builds that passed every check at once.
     */
    public static final class Record {
        public static final int MAX_ENTRIES = 150;
        private static final int MAX_JSON_CHARS = 60_000;
        private static final int MAX_COUNT = 1_000_000;

        private static final class Stats { int ok, failed, checked, clean; long millis; }
        private final TreeMap<String, Stats> stats = new TreeMap<>();

        private Stats of(String key) {
            Stats s = stats.get(key);
            if (s == null && stats.size() < MAX_ENTRIES && key.length() <= 220) stats.put(key, s = new Stats());
            return s;
        }
        private static String key(Role role, String model) { return role.id + " " + model; }
        private static int plus(int value) { return Math.min(MAX_COUNT, value + 1); }

        public synchronized void request(Role role, String model, boolean ok, long millis) {
            Stats s = of(key(role, model));
            if (s == null) return;
            if (ok) {
                if (s.ok < MAX_COUNT) s.millis += Math.max(0, Math.min(millis, 3_600_000));
                s.ok = plus(s.ok);
            } else s.failed = plus(s.failed);
        }

        /** The behavior checks of a build by {@code model}, before any repair. */
        public synchronized void build(String model, boolean allPassed) {
            Stats s = of(key(Role.BUILD, model));
            if (s == null) return;
            s.checked = plus(s.checked);
            if (allPassed) s.clean = plus(s.clean);
        }

        /** What is known per job, such as "build: 6 done, 94 s on average, 5 of 6 passed every check at once"; empty when unused. */
        public synchronized String describe(String model) {
            StringBuilder all = new StringBuilder();
            for (Role role : Role.values()) {
                Stats s = stats.get(key(role, model));
                if (s != null) all.append(all.length() > 0 ? "; " : "").append(role.id).append(": ").append(describe(s));
            }
            return all.toString();
        }

        private static String describe(Stats s) {
            StringBuilder out = new StringBuilder();
            if (s.ok > 0) out.append(s.ok).append(" done, ").append(Math.round(s.millis / 1000.0 / s.ok)).append(" s on average");
            if (s.failed > 0) out.append(out.length() > 0 ? ", " : "").append(s.failed).append(" refused");
            if (s.checked > 0) out.append(out.length() > 0 ? ", " : "").append(String.format(Locale.ROOT, "%d of %d passed every check at once", s.clean, s.checked));
            return out.toString();
        }

        public synchronized String toJson() {
            JsonObject root = new JsonObject();
            for (Map.Entry<String, Stats> entry : stats.entrySet()) {
                Stats s = entry.getValue();
                JsonObject o = new JsonObject();
                o.addProperty("ok", s.ok); o.addProperty("failed", s.failed); o.addProperty("millis", s.millis);
                o.addProperty("checked", s.checked); o.addProperty("clean", s.clean);
                root.add(entry.getKey(), o);
            }
            return root.toString();
        }

        /** Reads {@link #toJson()}. The record is only a hint, so one that cannot be read starts again empty. */
        public static Record parse(String json) {
            Record record = new Record();
            if (json == null || json.length() > MAX_JSON_CHARS) return record;
            try {
                for (Map.Entry<String, JsonElement> entry : JsonParser.parseString(json).getAsJsonObject().entrySet()) {
                    JsonObject o = entry.getValue().getAsJsonObject();
                    Stats read = new Stats();
                    read.ok = count(o, "ok"); read.failed = count(o, "failed"); read.checked = count(o, "checked"); read.clean = count(o, "clean");
                    read.millis = Math.max(0, o.get("millis").getAsLong());
                    Stats s = record.of(entry.getKey());
                    if (s != null) { s.ok = read.ok; s.failed = read.failed; s.checked = read.checked; s.clean = Math.min(read.clean, read.checked); s.millis = read.millis; }
                }
                return record;
            } catch (RuntimeException error) {
                return new Record();
            }
        }
        private static int count(JsonObject o, String name) { return Math.max(0, Math.min(MAX_COUNT, o.get(name).getAsInt())); }
    }
}
