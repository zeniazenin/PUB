package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.Map;

/**
 * Answers an app's ai requests while its behavior checks run: nothing is sent and no plan usage is spent. The answers are
 * fixed, so a check can expect them, and the host's rules hold: a request the host would refuse is refused here too.
 */
public final class SimulatedAi {
    public static final String TEXT = "Simulated answer.", FIELD_TEXT = "Simulated text", LIST_ITEM = "Simulated item";
    public static final int NUMBER = 42;
    private static final int MAX_REPLIES_PER_STEP = 8;

    private final ArrayDeque<JsonObject> waiting = new ArrayDeque<>();
    private int delivered;

    /** Queues the replies to the ai requests among a packet's effects. */
    public void accept(JsonArray effects) {
        for (JsonElement item : effects) {
            JsonObject effect = item.getAsJsonObject();
            if (!"hardware.request".equals(effect.get("type").getAsString()) || !AiContract.CAPABILITY.equals(effect.get("capability").getAsString())) continue;
            // A request is answered at once here, so there is never one left to cancel.
            if (AiContract.CANCEL.equals(effect.get("operation").getAsString())) continue;
            waiting.add(reply(effect));
        }
    }

    /** The next reply to send, or null when none waits or this step's replies are used up. */
    public JsonObject next() {
        if (waiting.isEmpty() || delivered >= MAX_REPLIES_PER_STEP) return null;
        delivered++;
        return waiting.poll();
    }

    public void beginStep() { delivered = 0; waiting.clear(); }

    private JsonObject reply(JsonObject effect) {
        if (waiting.size() >= AiContract.MAX_OPEN) return event(effect, AiContract.ERROR, AiContract.error("busy", "Wait for the open requests to finish."));
        AiContract.Request request;
        try { request = AiContract.parse(effect.getAsJsonObject("args")); }
        catch (AiContract.Failure failure) { return event(effect, AiContract.ERROR, AiContract.error(failure.code, failure.getMessage())); }
        return event(effect, AiContract.ANSWER, AiContract.answer(request, raw(request)));
    }

    private static String raw(AiContract.Request request) {
        if (request.fields.isEmpty()) return TEXT;
        JsonObject fields = new JsonObject();
        for (Map.Entry<String, String> field : request.fields.entrySet()) switch (field.getValue()) {
            case "number" -> fields.addProperty(field.getKey(), NUMBER);
            case "boolean" -> fields.addProperty(field.getKey(), true);
            case "list" -> { JsonArray list = new JsonArray(); list.add(LIST_ITEM); fields.add(field.getKey(), list); }
            case AiContract.RECORDS -> {
                JsonObject record = new JsonObject();
                for (Map.Entry<String, String> column : request.records.get(field.getKey()).entrySet()) switch (column.getValue()) {
                    case "number" -> record.addProperty(column.getKey(), NUMBER);
                    case "boolean" -> record.addProperty(column.getKey(), true);
                    default -> record.addProperty(column.getKey(), LIST_ITEM);
                }
                JsonArray list = new JsonArray(); list.add(record); fields.add(field.getKey(), list);
            }
            default -> fields.addProperty(field.getKey(), FIELD_TEXT);
        }
        return fields.toString();
    }

    private static JsonObject event(JsonObject effect, String event, JsonObject data) {
        JsonObject reply = new JsonObject();
        reply.addProperty("type", "hardware");
        reply.addProperty("id", effect.get("id").getAsString());
        reply.addProperty("capability", AiContract.CAPABILITY);
        reply.addProperty("event", event);
        reply.add("data", data);
        return reply;
    }
}
