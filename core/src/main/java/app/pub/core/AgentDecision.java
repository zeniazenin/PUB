package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * What PUB's lead agent decided to do with one message from the user: answer it, ask something first, or build. For a
 * build it also says which specialists to run (research, UI planning), gives them a brief, and lists every instruction
 * in the message with an honest verdict on whether PUB can do it.
 *
 * <p>Model output is read leniently, because a decision that cannot be read must never stop the user: unknown fields
 * are ignored, long strings are shortened and extra requirements dropped. Only output that is not a JSON object, has no
 * known action, or answers without saying anything is rejected; the caller then builds as if there were no lead agent
 * ({@link #defaultBuild()}).
 *
 * <p>A question may come with a form ({@link AskSurface}) for the user to answer by tapping. A form that is JSON but
 * not a valid form is left out and the question stays. (Output that is not JSON at all, in the form or anywhere else, is
 * an unreadable decision as before.)
 *
 * <pre>{"action":"build","reply":"…","requirements":[{"text":"…","verdict":"partial","note":"…"}],
 *  "research":true,"planUi":true,"directive":"…","models":{"build":"a model ID"}}</pre>
 */
public final class AgentDecision {
    public static final String BUILD = "build";
    public static final String ANSWER = "answer";
    public static final String ASK = "ask";

    /** PUB can do all of it. */
    public static final String FULL = "full";
    /** PUB can do a real, smaller version; the note says what is left out and why. */
    public static final String PARTIAL = "partial";
    /** No part of it can be done in PUB; the note says why. */
    public static final String IMPOSSIBLE = "impossible";
    /** The app already does it; the note says where. */
    public static final String PRESENT = "present";

    public static final int MAX_REPLY = 2000;
    public static final int MAX_DIRECTIVE = 2000;
    public static final int MAX_REQUIREMENTS = 12;
    public static final int MAX_REQUIREMENT_TEXT = 300;
    public static final int MAX_REQUIREMENT_NOTE = 400;
    public static final int MAX_OUTPUT_CHARS = 60_000;

    private static final Set<String> ACTIONS = Set.of(BUILD, ANSWER, ASK);
    private static final Set<String> VERDICTS = Set.of(FULL, PARTIAL, IMPOSSIBLE, PRESENT);

    /** One instruction from the user's message, with the lead agent's verdict. */
    public static final class Requirement {
        public final String text, verdict, note;
        private Requirement(String text, String verdict, String note) { this.text = text; this.verdict = verdict; this.note = note; }
        /** True when a build has something to do for it. */
        public boolean buildable() { return FULL.equals(verdict) || PARTIAL.equals(verdict); }
    }

    public final String action;
    /** What PUB says to the user now; may be empty for a build. */
    public final String reply;
    public final List<Requirement> requirements;
    /** Whether the build should research first; meaningful for a change (a new app is always researched). */
    public final boolean research;
    /** Whether the build should plan its screens first; meaningful for a change (a new app is always planned). */
    public final boolean planUi;
    /** The lead agent's brief for the specialists: what to build or change now, in one self-contained statement. */
    public final String directive;
    /** The form sent with a question, or null: without one, or when the one sent was not a valid form. */
    public final AskSurface form;
    /**
     * The models the lead agent chose for this build's jobs, by {@link ModelRouting.Role} ID. Only a wish: the host uses one
     * when the account has it and the user leaves the choice to PUB ({@link ModelRouting#resolve}).
     */
    public final Map<String, String> models;

    private AgentDecision(String action, String reply, List<Requirement> requirements, boolean research, boolean planUi, String directive, AskSurface form,
                          Map<String, String> models) {
        this.action = action; this.reply = reply; this.requirements = Collections.unmodifiableList(requirements);
        this.research = research; this.planUi = planUi; this.directive = directive; this.form = form;
        this.models = Collections.unmodifiableMap(models);
    }

    /** The decision used when there is no lead agent or its answer could not be read: build, with every specialist. */
    public static AgentDecision defaultBuild() {
        return new AgentDecision(BUILD, "", List.of(), true, true, "", null, Map.of());
    }

    public boolean builds() { return BUILD.equals(action); }

    /**
     * This decision turned into a build, for when the user tells PUB to build anyway. The verdicts and the brief are
     * kept; the reply is not, because it was the answer the user has already read.
     */
    public AgentDecision asBuild() {
        return builds() ? this : new AgentDecision(BUILD, "", requirements, true, true, directive, null, models);
    }

    /** The requirements PUB can only partly do or cannot do, one per line as "text: note"; empty when there are none. */
    public String limitsText() {
        StringBuilder out = new StringBuilder();
        for (Requirement requirement : requirements) {
            if (!PARTIAL.equals(requirement.verdict) && !IMPOSSIBLE.equals(requirement.verdict)) continue;
            if (out.length() > 0) out.append('\n');
            out.append(IMPOSSIBLE.equals(requirement.verdict) ? "Can't do: " : "Only partly: ").append(requirement.text);
            if (!requirement.note.isEmpty()) out.append(". ").append(requirement.note);
        }
        return out.toString();
    }

    /**
     * The part of the decision the specialists receive: the brief and the requirements with their verdicts. Null when
     * the decision carries neither.
     */
    public String toPromptJson() {
        if (directive.isEmpty() && requirements.isEmpty()) return null;
        JsonObject o = new JsonObject();
        if (!directive.isEmpty()) o.addProperty("task", directive);
        if (!requirements.isEmpty()) {
            JsonArray list = new JsonArray();
            for (Requirement requirement : requirements) {
                JsonObject item = new JsonObject();
                item.addProperty("instruction", requirement.text);
                item.addProperty("verdict", requirement.verdict);
                if (!requirement.note.isEmpty()) item.addProperty("note", requirement.note);
                list.add(item);
            }
            o.add("userInstructions", list);
        }
        return o.toString();
    }

    /** Reads the lead agent's answer; see the class comment for what is tolerated and what is rejected. */
    public static AgentDecision parseModelOutput(String text) {
        if (text == null || text.length() > MAX_OUTPUT_CHARS) throw invalid();
        try {
            String json = stripFence(text.strip());
            UiPacket.checkJsonDepth(json);
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) throw invalid();
            JsonObject o = root.getAsJsonObject();
            String action = string(o, "action", 20).toLowerCase(java.util.Locale.ROOT);
            if (!ACTIONS.contains(action)) throw invalid();
            String reply = string(o, "reply", MAX_REPLY);
            List<Requirement> requirements = new ArrayList<>();
            JsonElement list = o.get("requirements");
            if (list != null && list.isJsonArray()) {
                for (JsonElement element : list.getAsJsonArray()) {
                    if (requirements.size() >= MAX_REQUIREMENTS) break;
                    if (!element.isJsonObject()) continue;
                    JsonObject item = element.getAsJsonObject();
                    String requirement = string(item, "text", MAX_REQUIREMENT_TEXT);
                    String verdict = string(item, "verdict", 20).toLowerCase(java.util.Locale.ROOT);
                    if (requirement.isEmpty() || !VERDICTS.contains(verdict)) continue;
                    requirements.add(new Requirement(requirement, verdict, string(item, "note", MAX_REQUIREMENT_NOTE)));
                }
            }
            if (!BUILD.equals(action) && reply.isEmpty()) throw invalid();
            // A build with nothing it can do for any instruction is an answer: PUB says why instead of building nothing.
            if (BUILD.equals(action) && !requirements.isEmpty() && !reply.isEmpty()) {
                boolean buildable = false;
                for (Requirement requirement : requirements) buildable |= requirement.buildable();
                if (!buildable) action = ANSWER;
            }
            // Only a question has a form. One that is not a valid form is dropped here instead of rejecting the decision.
            AskSurface form = ASK.equals(action) ? AskSurface.fromModel(o.get("form")) : null;
            return new AgentDecision(action, reply, requirements, flag(o, "research"), flag(o, "planUi"), string(o, "directive", MAX_DIRECTIVE), form, models(o.get("models")));
        } catch (RuntimeException error) {
            // Do not include raw output or exception causes in UI/logs.
            throw invalid();
        }
    }

    /** The usable entries of the "models" field; the lead agent itself is already running, so it cannot be moved. */
    private static Map<String, String> models(JsonElement value) {
        Map<String, String> chosen = new TreeMap<>();
        if (value == null || !value.isJsonObject()) return chosen;
        for (ModelRouting.Role role : ModelRouting.Role.values()) {
            if (role == ModelRouting.Role.LEAD || role == ModelRouting.Role.APPS) continue;
            JsonElement id = value.getAsJsonObject().get(role.id);
            if (id != null && id.isJsonPrimitive() && !id.getAsString().isBlank() && id.getAsString().length() <= 200) chosen.put(role.id, id.getAsString());
        }
        return chosen;
    }

    /** A missing or non-boolean flag means the specialist runs. */
    private static boolean flag(JsonObject o, String name) {
        JsonElement value = o.get(name);
        return value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean() || value.getAsBoolean();
    }

    /** The cleaned, shortened string field, or "" when it is missing or not a string. */
    private static String string(JsonObject o, String name, int limit) {
        JsonElement value = o.get(name);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) return "";
        String cleaned = Conversation.clean(value.getAsString());
        return cleaned.isEmpty() ? "" : ChecksReport.clip(cleaned, limit);
    }

    static String stripFence(String text) {
        if (!text.startsWith("```")) return text;
        int firstLine = text.indexOf('\n');
        int end = text.lastIndexOf("```");
        if (firstLine < 0 || end <= firstLine) return text;
        return text.substring(firstLine + 1, end).strip();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("The assistant's decision could not be read.");
    }
}
