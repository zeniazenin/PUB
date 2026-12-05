package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The builder's memory of one app: what the user said and what PUB said back, oldest first. It is shown to the user
 * as the conversation, kept with the build draft and with a saved app's spec, and given to the lead agent and to every
 * sub-agent so a later turn knows what was asked, built, refused and why.
 *
 * <p>User turns are the user's own words. PUB turns are PUB's replies: an answer to a question, a clarifying question,
 * a report of what a build did and could not do, or the notice that a build changed nothing. The stored form is strict
 * and bounded; text is cleaned of control characters. Past the bounds the first turn (the idea) and the latest turns
 * are kept.
 *
 * <p>A question PUB asked may carry the form it came with ({@link AskSurface}), for as long as it is the latest turn:
 * the form is how that question is answered, and once anything follows it only its text is kept. A stored form that
 * can no longer be read is dropped and the question stays.
 *
 * <pre>[{"role":"user","kind":"message","text":"…"},{"role":"pub","kind":"ask","text":"…","form":"{…}"}]</pre>
 */
public final class Conversation {
    public static final String USER = "user";
    public static final String PUB = "pub";
    /** The only kind of user turn. */
    public static final String MESSAGE = "message";
    /** PUB answered a question without building. */
    public static final String ANSWER = "answer";
    /** PUB asked the user something it needs to know before building. */
    public static final String ASK = "ask";
    /** PUB built or changed the app; the text reports what it did and what it could not do. */
    public static final String BUILT = "built";
    /** A build ran but returned the app without any change; the text says why. */
    public static final String UNCHANGED = "unchanged";

    public static final int MAX_TURNS = 60;
    public static final int MAX_USER_TEXT = 8000;
    public static final int MAX_PUB_TEXT = 4000;
    /** All turn texts together. */
    public static final int MAX_TOTAL_CHARS = 48_000;
    /** Every turn at its bounds, with JSON escaping (at most six characters per character), stays below this. */
    public static final int MAX_JSON_CHARS = 6 * MAX_TOTAL_CHARS + MAX_TURNS * 64 + 6 * AskSurface.MAX_JSON_CHARS + 32;

    private static final Set<String> PUB_KINDS = Set.of(ANSWER, ASK, BUILT, UNCHANGED);
    public static final Conversation EMPTY = new Conversation(List.of());

    public static final class Turn {
        public final String role, kind, text;
        /** The form a question came with, as {@link AskSurface#toJson()} wrote it; null for every other turn. */
        public final String form;
        private Turn(String role, String kind, String text, String form) { this.role = role; this.kind = kind; this.text = text; this.form = form; }
        public boolean fromUser() { return USER.equals(role); }
    }

    public final List<Turn> turns;

    private Conversation(List<Turn> turns) { this.turns = Collections.unmodifiableList(turns); }

    public boolean isEmpty() { return turns.isEmpty(); }
    public int size() { return turns.size(); }

    /** This conversation followed by what the user said. Blank text adds nothing. */
    public Conversation plusUser(String text) { return plus(USER, MESSAGE, text, MAX_USER_TEXT, null); }

    /** This conversation followed by PUB's question and the form to answer it with (null without one). */
    public Conversation plusAsk(String text, AskSurface form) {
        return plus(PUB, ASK, text, MAX_PUB_TEXT, form == null ? null : form.toJson());
    }

    /** This conversation followed by PUB's reply of the given kind. Blank text adds nothing. */
    public Conversation plusPub(String kind, String text) {
        if (!PUB_KINDS.contains(kind)) throw new IllegalArgumentException("Unknown reply kind.");
        return plus(PUB, kind, text, MAX_PUB_TEXT, null);
    }

    private Conversation plus(String role, String kind, String text, int limit, String form) {
        String cleaned = clean(text);
        if (cleaned.isEmpty()) return this;
        // A form belongs to the latest turn only: once something follows a question, its text is what is remembered.
        List<Turn> next = new ArrayList<>();
        for (Turn turn : turns) next.add(turn.form == null ? turn : new Turn(turn.role, turn.kind, turn.text, null));
        next.add(new Turn(role, kind, ChecksReport.clip(cleaned, limit), form));
        // The idea the app started from and the latest turns matter most; the middle goes first.
        while (next.size() > MAX_TURNS || total(next) > MAX_TOTAL_CHARS) next.remove(next.size() > 2 ? 1 : 0);
        return new Conversation(next);
    }

    private static int total(List<Turn> turns) {
        int total = 0;
        for (Turn turn : turns) total += turn.text.length();
        return total;
    }

    /** What the user said, oldest first. */
    public List<String> userMessages() {
        List<String> messages = new ArrayList<>();
        for (Turn turn : turns) if (turn.fromUser()) messages.add(turn.text);
        return messages;
    }

    /** PUB's latest reply, or null when the conversation is empty or ends with the user's turn. */
    public Turn lastReply() {
        if (turns.isEmpty()) return null;
        Turn last = turns.get(turns.size() - 1);
        return last.fromUser() ? null : last;
    }

    /** The user's latest message, or null without one. */
    public String lastUserMessage() {
        for (int i = turns.size() - 1; i >= 0; i--) if (turns.get(i).fromUser()) return turns.get(i).text;
        return null;
    }

    /**
     * The conversation as plain text for a model request, oldest first, in at most {@code maxChars} characters. Long
     * turns are shortened, and when it still does not fit the first turn and the latest turns are kept with a line
     * saying how many were left out. Empty for an empty conversation.
     */
    public String toPromptText(int maxChars) {
        if (maxChars < 200) throw new IllegalArgumentException("Prompt limit too small");
        if (turns.isEmpty()) return "";
        int perTurn = Math.max(120, maxChars / 4);
        List<String> lines = new ArrayList<>();
        for (Turn turn : turns) lines.add(label(turn) + ": " + ChecksReport.clip(turn.text, perTurn));
        int omitted = 0;
        while (length(lines, omitted) > maxChars && lines.size() > 2) { lines.remove(1); omitted++; }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) out.append('\n');
            if (i == 1 && omitted > 0) out.append(omittedLine(omitted)).append('\n');
            out.append(lines.get(i));
        }
        return ChecksReport.clip(out.toString(), maxChars);
    }

    private static int length(List<String> lines, int omitted) {
        int total = omitted > 0 ? omittedLine(omitted).length() + 1 : 0;
        for (String line : lines) total += line.length() + 1;
        return total;
    }

    private static String omittedLine(int count) {
        return "[" + count + (count == 1 ? " earlier turn" : " earlier turns") + " left out]";
    }

    private static String label(Turn turn) {
        if (turn.fromUser()) return "User";
        switch (turn.kind) {
            case ASK: return "PUB asked";
            case BUILT: return "PUB built";
            case UNCHANGED: return "PUB changed nothing";
            default: return "PUB answered";
        }
    }

    /** Stored form. Round-trips through {@link #parse}. */
    public String toJson() {
        JsonArray array = new JsonArray();
        for (Turn turn : turns) {
            JsonObject o = new JsonObject();
            o.addProperty("role", turn.role);
            o.addProperty("kind", turn.kind);
            o.addProperty("text", turn.text);
            if (turn.form != null) o.addProperty("form", turn.form);
            array.add(o);
        }
        return array.toString();
    }

    /** Parses the stored form written by {@link #toJson()}; anything else is rejected as a whole. */
    public static Conversation parse(String json) {
        if (json == null || json.length() > MAX_JSON_CHARS) throw invalid();
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            UiPacket.checkJsonDepth(json);
            reader.setStrictness(Strictness.STRICT);
            if (reader.peek() != JsonToken.BEGIN_ARRAY) throw invalid();
            reader.beginArray();
            List<Turn> turns = new ArrayList<>();
            while (reader.hasNext()) {
                if (turns.size() >= MAX_TURNS || reader.peek() != JsonToken.BEGIN_OBJECT) throw invalid();
                reader.beginObject();
                Set<String> fields = new HashSet<>();
                String role = null, kind = null, text = null, form = null;
                while (reader.hasNext()) {
                    String field = reader.nextName();
                    if (!fields.add(field) || reader.peek() != JsonToken.STRING) throw invalid();
                    String value = reader.nextString();
                    switch (field) {
                        case "role": role = value; break;
                        case "kind": kind = value; break;
                        case "text": text = value; break;
                        case "form": form = value; break;
                        default: throw invalid();
                    }
                }
                reader.endObject();
                if (role == null || kind == null || text == null) throw invalid();
                boolean user = USER.equals(role) && MESSAGE.equals(kind);
                boolean pub = PUB.equals(role) && PUB_KINDS.contains(kind);
                if (!user && !pub) throw invalid();
                if (text.isBlank() || text.length() > (user ? MAX_USER_TEXT : MAX_PUB_TEXT) || !text.equals(clean(text))) throw invalid();
                turns.add(new Turn(role, kind, text, pub && ASK.equals(kind) ? form : null));
            }
            reader.endArray();
            // A form is kept with the latest turn only, and only while it is still a valid form; the question stays either way.
            for (int i = 0; i < turns.size(); i++) {
                Turn turn = turns.get(i);
                if (turn.form == null) continue;
                AskSurface surface = i == turns.size() - 1 ? AskSurface.parseStored(turn.form) : null;
                turns.set(i, new Turn(turn.role, turn.kind, turn.text, surface == null ? null : surface.toJson()));
            }
            if (reader.peek() != JsonToken.END_DOCUMENT || total(turns) > MAX_TOTAL_CHARS) throw invalid();
            return turns.isEmpty() ? EMPTY : new Conversation(turns);
        } catch (IOException | RuntimeException error) {
            // Do not include stored content or exception causes in UI/logs.
            throw invalid();
        }
    }

    /** Trimmed text with control and invisible format characters (other than line breaks) turned into spaces. */
    static String clean(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); ) {
            int c = value.codePointAt(i);
            int type = Character.getType(c);
            boolean unsafe = (Character.isISOControl(c) && c != '\n') || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR || type == Character.FORMAT || type == Character.SURROGATE;
            if (unsafe) out.append(' '); else out.appendCodePoint(c);
            i += Character.charCount(c);
        }
        return out.toString().strip();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Saved conversation is invalid.");
    }
}
