package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * What PUB's lead agent remembers about the user across all their apps: short notes such as "Uses metric units" or "Wants
 * big buttons". What was said about one app is that app's {@link Conversation} instead. The user can read and delete every
 * note, and turn memory off.
 *
 * <p>A note is only added with a quote that really occurs in the user's own messages ({@link #quoted}), so app source, web
 * pages and other tool results cannot plant one on their own. Immutable and bounded; when it is full nothing is
 * deleted silently, the agent has to forget a note first.
 *
 * <pre>{"version":1,"notes":[{"id":"m1","text":"Uses metric units","created":1766800000000}]}</pre>
 */
public final class AgentMemory {
    public static final int VERSION = 1;
    public static final int MAX_NOTES = 40;
    public static final int MAX_TEXT = 240;
    /** The shortest quote that counts as the user having said something. */
    public static final int MIN_QUOTE = 4;
    /** Every note at its bounds, with JSON escaping, stays below this. */
    public static final int MAX_JSON_CHARS = MAX_NOTES * (6 * MAX_TEXT + 100) + 64;
    public static final AgentMemory EMPTY = new AgentMemory(List.of());

    public static final class Note {
        public final String id, text;
        public final long created;
        private Note(String id, String text, long created) { this.id = id; this.text = text; this.created = created; }
    }

    /** Oldest first. */
    public final List<Note> notes;

    private AgentMemory(List<Note> notes) { this.notes = Collections.unmodifiableList(notes); }

    public boolean isEmpty() { return notes.isEmpty(); }

    /**
     * This memory with one more note. A note that says the same (ignoring case, spacing and punctuation) is not added again.
     * Throws IllegalArgumentException, with a message for the agent, for a blank or too long note and when memory is full.
     */
    public AgentMemory plus(String text, long now) {
        String cleaned = Conversation.clean(text).replace('\n', ' ');
        if (cleaned.isEmpty() || cleaned.length() > MAX_TEXT) throw new IllegalArgumentException("a note needs 1 to " + MAX_TEXT + " characters.");
        for (Note note : notes) if (normalized(note.text).equals(normalized(cleaned))) return this;
        if (notes.size() >= MAX_NOTES) throw new IllegalArgumentException("memory is full; forget a note that no longer matters first.");
        int next = 0;
        for (Note note : notes) next = Math.max(next, Integer.parseInt(note.id.substring(1)));
        List<Note> all = new ArrayList<>(notes);
        all.add(new Note("m" + (next + 1), cleaned, Math.max(0, now)));
        return new AgentMemory(all);
    }

    /** This memory without the note {@code id}; the same object when there is no such note. */
    public AgentMemory without(String id) {
        List<Note> kept = new ArrayList<>();
        for (Note note : notes) if (!note.id.equals(id)) kept.add(note);
        return kept.size() == notes.size() ? this : new AgentMemory(kept);
    }

    /** Whether {@code quote} occurs in one of the user's {@code messages}, ignoring case, spacing and punctuation. */
    public static boolean quoted(String quote, List<String> messages) {
        String wanted = normalized(Conversation.clean(quote));
        if (wanted.length() < MIN_QUOTE) return false;
        for (String message : messages) if ((" " + normalized(message) + " ").contains(" " + wanted + " ")) return true;
        return false;
    }

    private static String normalized(String text) {
        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", " ").strip();
    }

    /** The notes for the agent, one per line with their IDs; empty without notes. */
    public String toPromptText() {
        StringBuilder out = new StringBuilder();
        for (Note note : notes) out.append(out.length() > 0 ? "\n" : "").append("- [").append(note.id).append("] ").append(note.text);
        return out.toString();
    }

    public String toJson() {
        JsonArray array = new JsonArray();
        for (Note note : notes) {
            JsonObject o = new JsonObject();
            o.addProperty("id", note.id); o.addProperty("text", note.text); o.addProperty("created", note.created);
            array.add(o);
        }
        JsonObject root = new JsonObject();
        root.addProperty("version", VERSION);
        root.add("notes", array);
        return root.toString();
    }

    /** Reads the stored form written by {@link #toJson()}; anything else is rejected as a whole. */
    public static AgentMemory parse(String json) {
        if (json == null || json.length() > MAX_JSON_CHARS) throw invalid();
        try {
            UiPacket.checkJsonDepth(json);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.keySet().equals(Set.of("version", "notes")) || root.get("version").getAsInt() != VERSION) throw invalid();
            JsonArray array = root.getAsJsonArray("notes");
            if (array.size() > MAX_NOTES) throw invalid();
            List<Note> notes = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (JsonElement element : array) {
                JsonObject o = element.getAsJsonObject();
                if (!o.keySet().equals(Set.of("id", "text", "created"))) throw invalid();
                String id = o.get("id").getAsString(), text = o.get("text").getAsString();
                long created = o.get("created").getAsLong();
                if (!id.matches("m[1-9][0-9]{0,8}") || !ids.add(id) || text.isEmpty() || text.length() > MAX_TEXT
                        || !text.equals(Conversation.clean(text)) || created < 0) throw invalid();
                notes.add(new Note(id, text, created));
            }
            return notes.isEmpty() ? EMPTY : new AgentMemory(notes);
        } catch (RuntimeException error) {
            throw invalid();
        }
    }

    private static IllegalArgumentException invalid() { return new IllegalArgumentException("Saved assistant memory is invalid."); }
}
