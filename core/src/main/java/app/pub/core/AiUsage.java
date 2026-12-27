package app.pub.core;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** How many questions each app asked ChatGPT today. Immutable; a new day starts empty. */
public final class AiUsage {
    /** What a day's limit per app can be; the user picks one in Settings. */
    public static final List<Integer> LIMITS = List.of(20, 50, 100, 200);
    public static final int DEFAULT_LIMIT = 50;
    /** Every new-app preview counts here: each gets a fresh identity, so its own count would never fill up. */
    public static final String PREVIEW = "preview";

    private final String day;
    private final TreeMap<String, Integer> counts;

    private AiUsage(String day, Map<String, Integer> counts) { this.day = day; this.counts = new TreeMap<>(counts); }

    /** The counts stored by {@link #toJson()} if they are of [day]; empty for another day or unreadable data. */
    public static AiUsage read(String json, String day) {
        Map<String, Integer> counts = new TreeMap<>();
        try {
            if (json != null && json.length() <= 200_000) {
                JsonObject root = JsonParser.parseString(json).getAsJsonObject();
                if (day.equals(root.get("day").getAsString())) {
                    for (Map.Entry<String, JsonElement> entry : root.getAsJsonObject("counts").entrySet()) counts.put(entry.getKey(), Math.max(0, entry.getValue().getAsInt()));
                }
            }
        } catch (RuntimeException unreadable) { counts.clear(); }
        return new AiUsage(day, counts);
    }
    public int used(String app) { return counts.getOrDefault(app, 0); }
    /** The counts after [change] more (or, for a question that was never sent, fewer) questions from [app]. */
    public AiUsage plus(String app, int change) {
        AiUsage next = new AiUsage(day, counts);
        int count = Math.max(0, used(app) + change);
        if (count == 0) next.counts.remove(app); else next.counts.put(app, count);
        return next;
    }
    public AiUsage without(String app) {
        AiUsage next = new AiUsage(day, counts);
        next.counts.remove(app);
        return next;
    }
    /** A stored limit, or the default when it is not one of {@link #LIMITS}. */
    public static int limit(int stored) { return LIMITS.contains(stored) ? stored : DEFAULT_LIMIT; }
    public String toJson() {
        JsonObject root = new JsonObject(), all = new JsonObject();
        counts.forEach(all::addProperty);
        root.addProperty("day", day);
        root.add("counts", all);
        return root.toString();
    }
}
