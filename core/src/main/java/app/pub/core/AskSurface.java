package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A form PUB's lead agent sends with a question, so the user answers by tapping instead of typing: an
 * <a href="https://a2ui.org">A2UI</a> v1.0 surface, restricted to PUB's own catalog of input components
 * ({@link #CATALOG_ID}). The agent sends one {@code createSurface} message with the components and the starting values;
 * PUB validates it here, draws it with its own controls, keeps what the user enters in the surface's data model, and
 * turns a tap on one of its buttons into the user's next message ({@link #answer}).
 *
 * <p>What is accepted is an allowlist. A component, function or property outside the catalog rejects the whole form, and
 * PUB then shows the question as text only. The same goes for a value no control could take (a slider range beyond what
 * a slider works with); a date outside the years a date picker shows is treated as no date. So the controls that draw a
 * form only ever get values this class has accepted; the basic catalog's layout hints ({@code weight}, {@code justify},
 * {@code align}, {@code @accessibility}) are accepted and ignored. Nothing in a form can load anything or run code: there
 * are no images, media, links, Markdown or functions other than the four checks.
 *
 * <p>The form is one vertical list ({@link #items}): nested Columns are flattened, and a Button's label Text is part of
 * the Button. {@link #toJson()} writes that normal form as a valid v1.0 message, which is what PUB stores.
 *
 * <pre>{"version":"1.0","createSurface":{"surfaceId":"ask","catalogId":"app.pub:ask/v1","dataModel":{"log":true},
 *  "components":[{"id":"root","component":"Column","children":["log","go"]},
 *   {"id":"log","component":"CheckBox","label":"Keep a log","value":{"@path":"/log"}},
 *   {"id":"go","component":"Button","child":"goText","action":{"event":{"name":"answer"}}},
 *   {"id":"goText","component":"Text","text":"Build it"}]}}</pre>
 */
public final class AskSurface {
    public static final String VERSION = "1.0";
    /** PUB's catalog. It is PUB's own (named after the application id), because it is a part of A2UI's basic catalog, not all of it. */
    public static final String CATALOG_ID = "app.pub:ask/v1";

    public static final String COLUMN = "Column", TEXT = "Text", TEXT_FIELD = "TextField", CHECK_BOX = "CheckBox",
            CHOICE_PICKER = "ChoicePicker", SLIDER = "Slider", DATE_TIME = "DateTimeInput", BUTTON = "Button";
    /** Every component of the catalog. */
    public static final List<String> COMPONENTS = List.of(COLUMN, TEXT, TEXT_FIELD, CHECK_BOX, CHOICE_PICKER, SLIDER, DATE_TIME, BUTTON);
    /** Every function of the catalog; all four are checks. */
    public static final List<String> FUNCTIONS = List.of("required", "length", "numeric", "email");

    /** The normal form ({@link #toJson()}), which is what is stored. */
    public static final int MAX_JSON_CHARS = 12_000;
    /** What a model may send before it is normalised. */
    public static final int MAX_INPUT_CHARS = 30_000;
    public static final int MAX_COMPONENTS = 48;
    /** Texts, inputs and buttons together. */
    public static final int MAX_ITEMS = 16;
    public static final int MAX_INPUTS = 8;
    public static final int MAX_BUTTONS = 3;
    public static final int MAX_OPTIONS = 12;
    public static final int MAX_TEXT = 600;
    public static final int MAX_LABEL = 120;
    public static final int MAX_OPTION_LABEL = 60;
    public static final int MAX_BUTTON_LABEL = 40;
    /** Characters the user may type into one text field, and the most a starting value keeps. */
    public static final int MAX_VALUE = 600;
    /** Characters the user may type or paste into a longText field: a list, a few paragraphs. */
    public static final int MAX_LONG_VALUE = 6000;
    /**
     * The longest message a form's answers make ({@link Answer#summary}). An answer is one user message, so this leaves
     * room in it for what the user also types in the message box. Text fields share it: see {@link #limit}.
     */
    public static final int MAX_ANSWER = Conversation.MAX_USER_TEXT - 1000;
    public static final int MAX_CHECKS = 4;
    public static final int MAX_CONTEXT = 12;
    private static final int MAX_ID = 40, MAX_NAME = 80, MAX_PATH_DEPTH = 4, MAX_NESTING = 6, MAX_MESSAGES = 4, MAX_STEPS = 1000;
    /** The years a date picker shows. A date outside them is not a date here, so no control is ever handed one. */
    public static final int MIN_YEAR = 1900, MAX_YEAR = 2100;
    /** The largest end of a Slider's range; its two ends must also differ as the 32-bit numbers a slider control works with. */
    public static final double MAX_NUMBER = 1e9;

    private static final Set<String> COMMON = Set.of("id", "component", "weight", "@accessibility", "@metadata", "@catalogId");
    private static final Map<String, Set<String>> FIELDS = Map.of(
            COLUMN, Set.of("children", "justify", "align"),
            TEXT, Set.of("text", "variant"),
            TEXT_FIELD, Set.of("label", "value", "placeholder", "variant", "@checks"),
            CHECK_BOX, Set.of("label", "value", "@checks"),
            CHOICE_PICKER, Set.of("label", "options", "value", "variant", "displayStyle", "filterable", "@checks"),
            SLIDER, Set.of("label", "value", "min", "max", "steps", "@checks"),
            DATE_TIME, Set.of("label", "value", "enableDate", "enableTime", "min", "max", "@checks"),
            BUTTON, Set.of("child", "variant", "action", "@checks"));
    private static final Set<String> SURFACE_FIELDS = Set.of("surfaceId", "catalogId", "sendDataModel", "components", "dataModel", "metadata");

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_AND_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    /** One choice of a ChoicePicker. */
    public static final class Option {
        public final String label, value;
        private Option(String label, String value) { this.label = label; this.value = value; }
    }

    /** One check: {@link #function} applied to the value at {@link #path}; {@link #message} is shown while it fails. */
    public static final class Check {
        public final String function, path, message;
        /** The range of a length or numeric check; null where it has no such end. */
        public final Double min, max;
        private Check(String function, String path, Double min, Double max, String message) {
            this.function = function; this.path = path; this.min = min; this.max = max; this.message = message;
        }
    }

    /** One thing drawn in the form: a Text, an input or a Button. Fields a type does not use are null, empty or 0. */
    public static final class Component {
        public final String id, type;
        /** A Text's content. */
        public final String text;
        /** An input's label, or a Button's (the text of its child). Never blank. */
        public final String label;
        /** A TextField's hint; "" without one. */
        public final String placeholder;
        /**
         * Text: body or caption. TextField: shortText, longText or number. ChoicePicker: mutuallyExclusive or
         * multipleSelection. Button: default, primary or borderless.
         */
        public final String variant;
        /** Where an input's value lives in the data model, as a JSON Pointer such as "/range". */
        public final String path;
        public final List<Option> options;
        /** A ChoicePicker shown as chips instead of a list. */
        public final boolean chips;
        /** A Slider's range, and the number of equal steps in it (0: continuous). */
        public final double min, max;
        public final int steps;
        /** What a DateTimeInput asks for. At least one is true. */
        public final boolean date, time;
        /** The earliest and latest value a DateTimeInput accepts, in the form of its value; "" without one. */
        public final String earliest, latest;
        public final List<Check> checks;
        /** A Button's event name. */
        public final String action;
        private final JsonObject context;
        private final String childId;

        private Component(Draft d) {
            id = d.id; type = d.type; text = d.text; label = d.label; placeholder = d.placeholder; variant = d.variant; path = d.path;
            options = Collections.unmodifiableList(d.options); chips = d.chips; min = d.min; max = d.max; steps = d.steps;
            date = d.date; time = d.time; earliest = d.earliest; latest = d.latest; checks = Collections.unmodifiableList(d.checks);
            action = d.action; context = d.context; childId = d.childId;
        }

        public boolean isInput() { return path != null; }
        public boolean isButton() { return BUTTON.equals(type); }
        /** A ChoicePicker that allows several choices. */
        public boolean multiple() { return "multipleSelection".equals(variant); }
    }

    private static final class Draft {
        String id, type, text, label = "", placeholder = "", variant = "", path, earliest = "", latest = "", action, childId;
        List<Option> options = List.of(); List<Check> checks = List.of();
        boolean chips, date, time; double min, max; int steps; JsonObject context;
    }

    /** What a tap on a button becomes. */
    public static final class Answer {
        /** The answers in words, one "label: value" line per input: the user's next message. Never blank. */
        public final String summary;
        /** The A2UI v1.0 {@code action} message a renderer sends to its agent, with the button's context resolved. */
        public final String actionJson;
        /** The surface's whole data model when the button was tapped. */
        public final String dataJson;
        private Answer(String summary, String actionJson, String dataJson) { this.summary = summary; this.actionJson = actionJson; this.dataJson = dataJson; }
    }

    public final String surfaceId;
    /** What is drawn, top to bottom. */
    public final List<Component> items;
    private final JsonObject data;

    private AskSurface(String surfaceId, List<Component> items, JsonObject data) {
        this.surfaceId = surfaceId; this.items = Collections.unmodifiableList(items); this.data = data;
    }

    // ---- Reading

    /** Reads a form; anything outside the catalog or its limits is rejected as a whole. */
    public static AskSurface parse(String json) {
        if (json == null || json.length() > MAX_INPUT_CHARS) throw invalid();
        try {
            UiPacket.checkJsonDepth(json);
            return read(JsonParser.parseString(json));
        } catch (RuntimeException error) {
            // Do not include raw output or exception causes in UI/logs.
            throw invalid();
        }
    }

    /** The form in a model's answer, or null when there is none or it is not a valid form. Never throws. */
    public static AskSurface fromModel(JsonElement form) {
        if (form == null || form.isJsonNull()) return null;
        try {
            return parse(form.toString());
        } catch (RuntimeException error) {
            return null;
        }
    }

    /** A stored form ({@link #toJson()}), or null when it can no longer be read. Never throws. */
    public static AskSurface parseStored(String json) {
        try {
            return parse(json);
        } catch (RuntimeException error) {
            return null;
        }
    }

    /**
     * One createSurface message with its components, or that message followed by updateComponents and updateDataModel
     * messages for the same surface, as a list or as {"messages":[…]}.
     */
    private static AskSurface read(JsonElement root) {
        List<JsonElement> messages = new ArrayList<>();
        if (root.isJsonArray()) root.getAsJsonArray().forEach(messages::add);
        else if (root.getAsJsonObject().has("messages")) root.getAsJsonObject().getAsJsonArray("messages").forEach(messages::add);
        else messages.add(root);
        if (messages.isEmpty() || messages.size() > MAX_MESSAGES) throw invalid();
        String surfaceId = null;
        Map<String, JsonObject> raw = new LinkedHashMap<>();
        JsonObject data = new JsonObject();
        for (JsonElement element : messages) {
            JsonObject message = element.getAsJsonObject();
            if (message.size() != 2 || !VERSION.equals(string(message, "version"))) throw invalid();
            if (message.has("createSurface")) {
                JsonObject body = message.getAsJsonObject("createSurface");
                only(body, SURFACE_FIELDS);
                if (surfaceId != null) throw invalid();
                surfaceId = string(body, "surfaceId");
                if (surfaceId == null || surfaceId.isEmpty() || surfaceId.length() > MAX_NAME) throw invalid();
                String catalog = string(body, "catalogId");
                if (catalog != null && !CATALOG_ID.equals(catalog)) throw invalid();
                if (body.has("components")) add(raw, body.getAsJsonArray("components"));
                if (body.has("dataModel")) data = body.getAsJsonObject("dataModel").deepCopy();
            } else if (message.has("updateComponents")) {
                JsonObject body = message.getAsJsonObject("updateComponents");
                only(body, Set.of("surfaceId", "components"));
                if (surfaceId == null || !surfaceId.equals(string(body, "surfaceId"))) throw invalid();
                add(raw, body.getAsJsonArray("components"));
            } else if (message.has("updateDataModel")) {
                JsonObject body = message.getAsJsonObject("updateDataModel");
                only(body, Set.of("surfaceId", "path", "value"));
                if (surfaceId == null || !surfaceId.equals(string(body, "surfaceId")) || !body.has("value")) throw invalid();
                String path = string(body, "path");
                if (path == null || path.equals("/")) data = body.getAsJsonObject("value").deepCopy();
                else data = with(data, path(path), body.get("value"));
            } else throw invalid();
        }
        if (surfaceId == null) throw invalid();
        return new Reader(surfaceId, raw, data).read();
    }

    private static void add(Map<String, JsonObject> raw, JsonArray components) {
        for (JsonElement element : components) {
            JsonObject component = element.getAsJsonObject();
            String id = string(component, "id");
            if (id == null || !id.matches("[A-Za-z0-9_.:-]{1," + MAX_ID + "}")) throw invalid();
            raw.put(id, component);
            if (raw.size() > MAX_COMPONENTS) throw invalid();
        }
    }

    private static final class Reader {
        final String surfaceId; final Map<String, JsonObject> raw; JsonObject data;
        final Set<String> seen = new HashSet<>(), paths = new HashSet<>();
        final List<Component> items = new ArrayList<>();

        Reader(String surfaceId, Map<String, JsonObject> raw, JsonObject data) { this.surfaceId = surfaceId; this.raw = raw; this.data = data; }

        AskSurface read() {
            JsonObject root = raw.get("root");
            if (root == null || !COLUMN.equals(string(root, "component"))) throw invalid();
            visit("root", 0);
            int inputs = 0, buttons = 0;
            for (Component item : items) { if (item.isInput()) inputs++; if (item.isButton()) buttons++; }
            if (items.size() > MAX_ITEMS || inputs > MAX_INPUTS || buttons < 1 || buttons > MAX_BUTTONS) throw invalid();
            AskSurface surface = new AskSurface(surfaceId, items, data);
            if (surface.toJson().length() > MAX_JSON_CHARS) throw invalid();
            return surface;
        }

        /** Each component is drawn once: a second reference to it, or a loop, is not a tree. */
        void visit(String id, int depth) {
            JsonObject o = raw.get(id);
            if (o == null || !seen.add(id) || depth > MAX_NESTING) throw invalid();
            String type = string(o, "component");
            if (type == null || !COMPONENTS.contains(type)) throw invalid();
            String catalog = string(o, "@catalogId");
            if (catalog != null && !CATALOG_ID.equals(catalog)) throw invalid();
            for (String field : o.keySet()) if (!COMMON.contains(field) && !FIELDS.get(type).contains(field)) throw invalid();
            if (COLUMN.equals(type)) {
                // A template that makes children from a list is an object here, and is not in the catalog.
                for (JsonElement child : o.getAsJsonArray("children")) visit(child.getAsJsonPrimitive().getAsString(), depth + 1);
                return;
            }
            items.add(new Component(component(id, type, o)));
        }

        Draft component(String id, String type, JsonObject o) {
            Draft d = new Draft();
            d.id = id; d.type = type;
            switch (type) {
                case TEXT:
                    d.text = needed(literal(o, "text"), MAX_TEXT);
                    // Only a hint for the text style: an unknown one is drawn as body text.
                    d.variant = "caption".equals(string(o, "variant")) ? "caption" : "body";
                    return d;
                case BUTTON: {
                    d.childId = string(o, "child");
                    JsonObject label = d.childId == null ? null : raw.get(d.childId);
                    if (label == null || !seen.add(d.childId) || !TEXT.equals(string(label, "component"))) throw invalid();
                    d.label = needed(literal(label, "text"), MAX_BUTTON_LABEL);
                    d.variant = choice(o, "variant", "default", "primary", "borderless");
                    JsonObject action = o.getAsJsonObject("action");
                    // The other kind of action, a function call, is not in the catalog.
                    only(action, Set.of("event"));
                    JsonObject event = action.getAsJsonObject("event");
                    only(event, Set.of("name", "context", "userMessage"));
                    d.action = needed(string(event, "name"), MAX_NAME);
                    d.context = context(event.get("context"));
                    d.checks = checks(o);
                    return d;
                }
                default:
                    break;
            }
            // The inputs. A literal value would make an input read-only; it gets a place of its own instead.
            JsonElement value = o.get("value");
            if (value == null) throw invalid();
            if (value.isJsonObject()) d.path = binding(value.getAsJsonObject());
            else { d.path = "/" + id; data = with(data, d.path, value); }
            if (!paths.add(d.path)) throw invalid();
            String label = literal(o, "label");
            d.label = label == null || label.isEmpty() ? d.path.substring(d.path.lastIndexOf('/') + 1) : ChecksReport.clip(label, MAX_LABEL);
            d.checks = checks(o);
            JsonElement current = get(data, d.path);
            if (current != null && current.isJsonNull()) current = null;
            switch (type) {
                case TEXT_FIELD: {
                    String placeholder = literal(o, "placeholder");
                    d.placeholder = placeholder == null ? "" : ChecksReport.clip(placeholder, MAX_LABEL);
                    // "obscured" is not in the catalog: an answer is stored and sent as plain text.
                    d.variant = choice(o, "variant", "shortText", "longText", "number");
                    String text = current == null ? "" : Conversation.clean(current.getAsJsonPrimitive().getAsString());
                    data = with(data, d.path, new JsonPrimitive(text.length() > MAX_VALUE ? text.substring(0, MAX_VALUE) : text));
                    break;
                }
                case CHECK_BOX:
                    if (current != null && !current.getAsJsonPrimitive().isBoolean()) throw invalid();
                    data = with(data, d.path, new JsonPrimitive(current != null && current.getAsBoolean()));
                    break;
                case CHOICE_PICKER: {
                    d.variant = choice(o, "variant", "mutuallyExclusive", "multipleSelection");
                    d.chips = "chips".equals(choice(o, "displayStyle", "checkbox", "chips"));
                    if (o.has("filterable") && !o.getAsJsonPrimitive("filterable").isBoolean()) throw invalid();
                    d.options = new ArrayList<>();
                    Set<String> values = new HashSet<>();
                    for (JsonElement element : o.getAsJsonArray("options")) {
                        JsonObject option = element.getAsJsonObject();
                        only(option, Set.of("label", "value"));
                        // A value is what the agent gets back, so it is never shortened.
                        String optionValue = string(option, "value");
                        if (optionValue == null || optionValue.isEmpty() || optionValue.length() > MAX_NAME || !values.add(optionValue)) throw invalid();
                        d.options.add(new Option(needed(literal(option, "label"), MAX_OPTION_LABEL), optionValue));
                    }
                    if (d.options.isEmpty() || d.options.size() > MAX_OPTIONS) throw invalid();
                    // The chosen values the picker has; with one choice allowed, the first of them.
                    Set<String> given = new HashSet<>();
                    if (current != null && current.isJsonArray()) for (JsonElement element : current.getAsJsonArray()) given.add(element.getAsJsonPrimitive().getAsString());
                    else if (current != null) given.add(current.getAsJsonPrimitive().getAsString());
                    JsonArray chosen = new JsonArray();
                    for (Option option : d.options) {
                        if (given.contains(option.value) && (chosen.size() == 0 || "multipleSelection".equals(d.variant))) chosen.add(option.value);
                    }
                    data = with(data, d.path, chosen);
                    break;
                }
                case SLIDER: {
                    Double min = number(o, "min"), max = number(o, "max");
                    d.min = min == null ? 0 : min;
                    if (max == null || max <= d.min || Math.abs(d.min) > MAX_NUMBER || Math.abs(max) > MAX_NUMBER || (float) (double) max <= (float) d.min) throw invalid();
                    d.max = max;
                    Double steps = number(o, "steps");
                    if (steps != null && (steps < 1 || steps > MAX_STEPS || steps != Math.rint(steps))) throw invalid();
                    d.steps = steps == null ? 0 : steps.intValue();
                    if (current != null && !current.getAsJsonPrimitive().isNumber()) throw invalid();
                    data = with(data, d.path, numeral(snap(current == null ? d.min : current.getAsDouble(), d.min, d.max, d.steps)));
                    break;
                }
                case DATE_TIME: {
                    d.date = flag(o, "enableDate"); d.time = flag(o, "enableTime");
                    // Neither is the catalog's default, and would ask for nothing: a date is then meant.
                    if (!d.date && !d.time) d.date = true;
                    d.earliest = moment(d.date, d.time, literal(o, "min"));
                    d.latest = moment(d.date, d.time, literal(o, "max"));
                    String given = current == null ? "" : moment(d.date, d.time, current.getAsJsonPrimitive().getAsString());
                    data = with(data, d.path, new JsonPrimitive(within(given, d.earliest, d.latest) ? given : ""));
                    break;
                }
                default:
                    throw invalid();
            }
            return d;
        }
    }

    private static List<Check> checks(JsonObject o) {
        JsonElement list = o.get("@checks");
        if (list == null) return List.of();
        List<Check> checks = new ArrayList<>();
        for (JsonElement element : list.getAsJsonArray()) {
            JsonObject rule = element.getAsJsonObject();
            only(rule, Set.of("condition", "message"));
            // A condition is a call of one of the catalog's checks; a bare path or any other function is not accepted.
            JsonObject call = rule.getAsJsonObject("condition");
            only(call, Set.of("@call", "args", "returnType"));
            String function = string(call, "@call");
            if (function == null || !FUNCTIONS.contains(function)) throw invalid();
            boolean ranged = function.equals("length") || function.equals("numeric");
            JsonObject args = call.getAsJsonObject("args");
            only(args, ranged ? Set.of("value", "min", "max") : Set.of("value"));
            String path = binding(args.getAsJsonObject("value"));
            Double min = number(args, "min"), max = number(args, "max");
            if (ranged && min == null && max == null) throw invalid();
            if (function.equals("length") && ((min != null && (min < 0 || min != Math.rint(min))) || (max != null && (max < 0 || max != Math.rint(max))))) throw invalid();
            String message = string(rule, "message");
            checks.add(new Check(function, path, min, max, message == null || message.isEmpty() ? defaultMessage(function) : ChecksReport.clip(message, MAX_LABEL)));
        }
        if (checks.size() > MAX_CHECKS) throw invalid();
        return checks;
    }

    private static String defaultMessage(String function) {
        switch (function) {
            case "required": return "Needed";
            case "length": return "Too short or too long";
            case "numeric": return "Not a number in the allowed range";
            default: return "Not an email address";
        }
    }

    /** A button's context: each value a string, number or boolean, or a binding resolved when the button is tapped. */
    private static JsonObject context(JsonElement given) {
        JsonObject context = new JsonObject();
        if (given == null) return context;
        for (Map.Entry<String, JsonElement> entry : given.getAsJsonObject().entrySet()) {
            String key = Conversation.clean(entry.getKey());
            if (key.isEmpty() || key.length() > MAX_ID || !key.equals(entry.getKey())) throw invalid();
            JsonElement value = entry.getValue();
            if (value.isJsonObject()) {
                JsonObject bound = new JsonObject();
                bound.addProperty("@path", binding(value.getAsJsonObject()));
                context.add(key, bound);
            } else if (value.getAsJsonPrimitive().isString()) {
                String text = Conversation.clean(value.getAsString());
                context.addProperty(key, text.length() > MAX_TEXT ? ChecksReport.clip(text, MAX_TEXT) : text);
            } else context.add(key, value.deepCopy());
        }
        if (context.size() > MAX_CONTEXT) throw invalid();
        return context;
    }

    // ---- The data model

    /** The starting values: a copy the caller keeps and replaces as the user enters things. */
    public JsonObject initialData() { return data.deepCopy(); }

    /** The text in a TextField or the value of a DateTimeInput. */
    public static String text(Component input, JsonObject data) {
        JsonElement value = get(data, input.path);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    public static boolean checked(Component input, JsonObject data) {
        JsonElement value = get(data, input.path);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean();
    }

    /** The chosen option values of a ChoicePicker. */
    public static List<String> chosen(Component input, JsonObject data) {
        List<String> chosen = new ArrayList<>();
        JsonElement value = get(data, input.path);
        if (value != null && value.isJsonArray()) for (JsonElement element : value.getAsJsonArray()) chosen.add(element.getAsString());
        return chosen;
    }

    public static double number(Component input, JsonObject data) {
        JsonElement value = get(data, input.path);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsDouble() : input.min;
    }

    /**
     * {@code data} with the TextField's text; control characters are removed and the text is cut at the field's own
     * limit. A form on screen uses {@link #typed}, which also keeps the whole answer within one message.
     */
    public static JsonObject withText(Component input, JsonObject data, String text) {
        String cleaned = uncontrolled(text);
        int limit = ownLimit(input);
        return with(data, input.path, new JsonPrimitive(cleaned.length() > limit ? cleaned.substring(0, limit) : cleaned));
    }

    /** The most one text field may hold, whatever else is in the form. */
    public static int ownLimit(Component input) { return "longText".equals(input.variant) ? MAX_LONG_VALUE : MAX_VALUE; }

    /**
     * The most characters the TextField {@code input} may hold now: its own limit, or less when the form's other
     * answers leave less room in the message ({@link #MAX_ANSWER}). The other text fields count as they are filled
     * in; a picker, a check box, a slider and a date count as the longest answer they can give, so that changing one
     * of them later never pushes the answer over. Never less than what the field already holds: a form whose
     * starting values are over the budget keeps them, and nothing can be added.
     */
    public int limit(Component input, JsonObject data) {
        int used = 0, buttons = 0, longestButton = 0;
        for (Component item : items) {
            if (item.isButton()) { buttons++; longestButton = Math.max(longestButton, item.label.length()); }
            if (!item.isInput()) continue;
            // The label, ": " and the line break before the next line.
            used += item.label.length() + 3;
            if (item == input) continue;
            used += TEXT_FIELD.equals(item.type) ? Math.max(EMPTY.length(), text(item, data).length()) : longestDisplay(item);
        }
        if (buttons > 1) used += CHOSEN.length() + longestButton;
        return Math.max(text(input, data).length(), Math.min(ownLimit(input), MAX_ANSWER - used));
    }

    /** {@code data} with what the user typed into the TextField, cut at {@link #limit}; control characters are removed. */
    public JsonObject typed(Component input, JsonObject data, String text) {
        String cleaned = uncontrolled(text);
        int limit = limit(input, data);
        return with(data, input.path, new JsonPrimitive(cleaned.length() > limit ? cleaned.substring(0, limit) : cleaned));
    }

    /** The longest {@link #display} of an input that is not a text field. */
    private static int longestDisplay(Component input) {
        switch (input.type) {
            case CHECK_BOX: return 3;
            case CHOICE_PICKER: {
                int all = 0, longest = 0;
                for (Option option : input.options) { all += option.label.length() + 2; longest = Math.max(longest, option.label.length()); }
                return Math.max(NONE_CHOSEN.length(), input.multiple() ? all : longest);
            }
            // A number as it is written out, and "2026-12-05 14:30".
            case SLIDER: return 24;
            default: return 16;
        }
    }

    public static JsonObject withChecked(Component input, JsonObject data, boolean checked) {
        return with(data, input.path, new JsonPrimitive(checked));
    }

    /**
     * {@code data} after a tap on one option: with several choices allowed the option is switched on or off; with one,
     * it becomes the choice (a tap on the chosen one leaves it chosen).
     */
    public static JsonObject withOption(Component input, JsonObject data, String value) {
        List<String> chosen = chosen(input, data);
        if (!input.multiple()) chosen = new ArrayList<>(List.of(value));
        else if (!chosen.remove(value)) chosen.add(value);
        JsonArray next = new JsonArray();
        // In the order the options are shown, whatever order they were tapped in.
        for (Option option : input.options) if (chosen.contains(option.value)) next.add(option.value);
        return with(data, input.path, next);
    }

    /** {@code data} with the Slider's value, kept inside its range and on its steps. */
    public static JsonObject withNumber(Component input, JsonObject data, double value) {
        return with(data, input.path, numeral(snap(value, input.min, input.max, input.steps)));
    }

    /**
     * {@code data} with the DateTimeInput's value: "" for none, or the picked moment as {@link #moment} writes it. A value
     * of another form or outside the input's range changes nothing.
     */
    public static JsonObject withMoment(Component input, JsonObject data, String value) {
        String moment = moment(input.date, input.time, value);
        if (!moment.equals(value == null ? "" : value) || !within(moment, input.earliest, input.latest)) return data;
        return with(data, input.path, new JsonPrimitive(moment));
    }

    /** Whether a date ("2026-12-05") may be picked in this input: its range, compared by day. */
    public static boolean allowsDate(Component input, String date) {
        return (input.earliest.length() < 10 || date.compareTo(input.earliest.substring(0, 10)) >= 0)
                && (input.latest.length() < 10 || date.compareTo(input.latest.substring(0, 10)) <= 0);
    }

    /** The value a DateTimeInput keeps for a picked date ("2026-12-05" or "") and time ("14:30" or ""). */
    public static String moment(Component input, String date, String time) {
        if (input.date && input.time) return date.isEmpty() ? "" : date + "T" + (time.isEmpty() ? "00:00" : time);
        return input.date ? date : time;
    }

    /** The date part of a DateTimeInput's value, "" without one. */
    public static String datePart(Component input, String value) { return input.date && value.length() >= 10 ? value.substring(0, 10) : ""; }

    /** The time part of a DateTimeInput's value, "" without one. */
    public static String timePart(Component input, String value) {
        if (!input.time || value.isEmpty()) return "";
        return input.date ? (value.length() >= 16 ? value.substring(11, 16) : "") : value;
    }

    /** A date picker's day, given as the UTC midnight it reports, as "2026-12-05". */
    public static String isoDate(long utcMillis) { return Instant.ofEpochMilli(utcMillis).atOffset(ZoneOffset.UTC).toLocalDate().toString(); }

    /** The UTC midnight of "2026-12-05" for a date picker, or null when it is not a date a picker shows. */
    public static Long utcMillis(String date) {
        try {
            LocalDate day = LocalDate.parse(date);
            if (day.getYear() < MIN_YEAR || day.getYear() > MAX_YEAR) return null;
            return day.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
        } catch (RuntimeException error) {
            return null;
        }
    }

    public static String isoTime(int hour, int minute) { return LocalTime.of(hour, minute).format(TIME); }

    /**
     * A date, time or date and time in the one form PUB keeps for it ("2026-12-05", "14:30", "2026-12-05T14:30"), from
     * any ISO 8601 spelling of it; "" for anything else, and for a date outside {@link #MIN_YEAR} to {@link #MAX_YEAR}.
     */
    private static String moment(boolean date, boolean time, String value) {
        if (value == null || value.isBlank()) return "";
        String text = value.strip();
        try {
            if (date && time) {
                LocalDateTime moment;
                try {
                    moment = LocalDateTime.parse(text);
                } catch (RuntimeException zoned) {
                    moment = OffsetDateTime.parse(text).toLocalDateTime();
                }
                return moment.getYear() < MIN_YEAR || moment.getYear() > MAX_YEAR ? "" : moment.format(DATE_AND_TIME);
            }
            if (date) {
                LocalDate day = LocalDate.parse(text.length() > 10 ? text.substring(0, 10) : text);
                return day.getYear() < MIN_YEAR || day.getYear() > MAX_YEAR ? "" : day.toString();
            }
            return LocalTime.parse(text.length() > 8 ? text.substring(0, 8) : text).format(TIME);
        } catch (RuntimeException error) {
            return "";
        }
    }

    private static boolean within(String moment, String earliest, String latest) {
        return moment.isEmpty() || ((earliest.isEmpty() || moment.compareTo(earliest) >= 0) && (latest.isEmpty() || moment.compareTo(latest) <= 0));
    }

    // ---- Checks and the answer

    /** The message of the component's first failing check, or null when all of them pass. */
    public static String error(Component component, JsonObject data) {
        for (Check check : component.checks) if (!passes(check, data)) return check.message;
        return null;
    }

    private static boolean passes(Check check, JsonObject data) {
        JsonElement value = get(data, check.path);
        if (value != null && value.isJsonNull()) value = null;
        switch (check.function) {
            case "required":
                if (value == null) return false;
                if (value.isJsonArray()) return value.getAsJsonArray().size() > 0;
                if (value.isJsonObject()) return value.getAsJsonObject().size() > 0;
                return !value.getAsJsonPrimitive().isString() || !value.getAsString().isBlank();
            case "length": {
                int length = value != null && value.isJsonPrimitive() ? value.getAsString().strip().length() : 0;
                return (check.min == null || length >= check.min) && (check.max == null || length <= check.max);
            }
            case "numeric": {
                if (value == null || !value.isJsonPrimitive() || value.getAsJsonPrimitive().isBoolean()) return false;
                double number;
                try {
                    // A number typed with a decimal comma is a number.
                    number = Double.parseDouble(value.getAsString().strip().replace(',', '.'));
                } catch (NumberFormatException error) {
                    return false;
                }
                return Double.isFinite(number) && (check.min == null || number >= check.min) && (check.max == null || number <= check.max);
            }
            default: {
                if (value == null || !value.isJsonPrimitive()) return false;
                String text = value.getAsString().strip();
                int at = text.indexOf('@'), dot = text.lastIndexOf('.');
                return at > 0 && at == text.lastIndexOf('@') && dot > at + 1 && dot < text.length() - 1 && text.chars().noneMatch(Character::isWhitespace);
            }
        }
    }

    /** How an input's value reads in the answer. */
    private static final String EMPTY = "(left empty)", NONE_CHOSEN = "(none chosen)", CHOSEN = "\nChosen: ";

    public String display(Component input, JsonObject data) {
        switch (input.type) {
            case CHECK_BOX: return checked(input, data) ? "yes" : "no";
            case CHOICE_PICKER: {
                List<String> chosen = chosen(input, data), labels = new ArrayList<>();
                for (Option option : input.options) if (chosen.contains(option.value)) labels.add(option.label);
                return labels.isEmpty() ? NONE_CHOSEN : String.join(", ", labels);
            }
            case SLIDER: return numeral(number(input, data)).getAsString();
            case DATE_TIME: { String value = text(input, data); return value.isEmpty() ? "(not set)" : value.replace('T', ' '); }
            default: { String value = text(input, data).strip(); return value.isEmpty() ? EMPTY : value; }
        }
    }

    /**
     * What a tap on {@code button} sends, with the values in {@code data}: null while one of the button's checks fails.
     * {@code timestamp} is the ISO 8601 time of the tap.
     */
    public Answer answer(Component button, JsonObject data, String timestamp) {
        if (!button.isButton() || !items.contains(button) || error(button, data) != null) return null;
        StringBuilder summary = new StringBuilder();
        int buttons = 0;
        for (Component item : items) {
            if (item.isButton()) buttons++;
            if (!item.isInput()) continue;
            if (summary.length() > 0) summary.append('\n');
            char end = item.label.charAt(item.label.length() - 1);
            summary.append(item.label).append(end == ':' || end == '?' ? " " : ": ").append(display(item, data));
        }
        // With several buttons the one tapped is part of the answer; without inputs it is the answer.
        if (summary.length() == 0) summary.append(button.label);
        else if (buttons > 1) summary.append(CHOSEN).append(button.label);
        JsonObject context = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : button.context.entrySet()) {
            JsonElement value = entry.getValue();
            if (value.isJsonObject()) {
                JsonElement bound = get(data, value.getAsJsonObject().get("@path").getAsString());
                value = bound == null ? JsonNull.INSTANCE : bound;
            }
            context.add(entry.getKey(), value.deepCopy());
        }
        JsonObject action = new JsonObject();
        action.addProperty("name", button.action);
        action.addProperty("surfaceId", surfaceId);
        action.addProperty("sourceComponentId", button.id);
        action.addProperty("timestamp", timestamp);
        action.add("context", context);
        JsonObject message = new JsonObject();
        message.addProperty("version", VERSION);
        message.add("action", action);
        return new Answer(summary.toString(), message.toString(), data.toString());
    }

    // ---- Writing

    /** The form as one A2UI v1.0 createSurface message in PUB's normal form. Round-trips through {@link #parse}. */
    public String toJson() {
        JsonArray components = new JsonArray();
        JsonObject root = new JsonObject();
        root.addProperty("id", "root");
        root.addProperty("component", COLUMN);
        JsonArray children = new JsonArray();
        root.add("children", children);
        components.add(root);
        for (Component item : items) {
            children.add(item.id);
            JsonObject o = new JsonObject();
            o.addProperty("id", item.id);
            o.addProperty("component", item.type);
            switch (item.type) {
                case TEXT:
                    o.addProperty("text", item.text);
                    o.addProperty("variant", item.variant);
                    break;
                case BUTTON: {
                    o.addProperty("child", item.childId);
                    o.addProperty("variant", item.variant);
                    JsonObject event = new JsonObject();
                    event.addProperty("name", item.action);
                    event.add("context", item.context.deepCopy());
                    JsonObject action = new JsonObject();
                    action.add("event", event);
                    o.add("action", action);
                    break;
                }
                default: {
                    o.addProperty("label", item.label);
                    JsonObject bound = new JsonObject();
                    bound.addProperty("@path", item.path);
                    o.add("value", bound);
                    break;
                }
            }
            switch (item.type) {
                case TEXT_FIELD:
                    if (!item.placeholder.isEmpty()) o.addProperty("placeholder", item.placeholder);
                    o.addProperty("variant", item.variant);
                    break;
                case CHOICE_PICKER: {
                    o.addProperty("variant", item.variant);
                    o.addProperty("displayStyle", item.chips ? "chips" : "checkbox");
                    JsonArray options = new JsonArray();
                    for (Option option : item.options) {
                        JsonObject one = new JsonObject();
                        one.addProperty("label", option.label);
                        one.addProperty("value", option.value);
                        options.add(one);
                    }
                    o.add("options", options);
                    break;
                }
                case SLIDER:
                    o.add("min", numeral(item.min));
                    o.add("max", numeral(item.max));
                    if (item.steps > 0) o.addProperty("steps", item.steps);
                    break;
                case DATE_TIME:
                    o.addProperty("enableDate", item.date);
                    o.addProperty("enableTime", item.time);
                    if (!item.earliest.isEmpty()) o.addProperty("min", item.earliest);
                    if (!item.latest.isEmpty()) o.addProperty("max", item.latest);
                    break;
                default:
                    break;
            }
            if (!item.checks.isEmpty()) {
                JsonArray checks = new JsonArray();
                for (Check check : item.checks) {
                    JsonObject bound = new JsonObject();
                    bound.addProperty("@path", check.path);
                    JsonObject args = new JsonObject();
                    args.add("value", bound);
                    if (check.min != null) args.add("min", numeral(check.min));
                    if (check.max != null) args.add("max", numeral(check.max));
                    JsonObject call = new JsonObject();
                    call.addProperty("@call", check.function);
                    call.add("args", args);
                    JsonObject rule = new JsonObject();
                    rule.add("condition", call);
                    rule.addProperty("message", check.message);
                    checks.add(rule);
                }
                o.add("@checks", checks);
            }
            components.add(o);
            if (item.isButton()) {
                JsonObject label = new JsonObject();
                label.addProperty("id", item.childId);
                label.addProperty("component", TEXT);
                label.addProperty("text", item.label);
                components.add(label);
            }
        }
        JsonObject surface = new JsonObject();
        surface.addProperty("surfaceId", surfaceId);
        surface.addProperty("catalogId", CATALOG_ID);
        surface.add("dataModel", data.deepCopy());
        surface.add("components", components);
        JsonObject message = new JsonObject();
        message.addProperty("version", VERSION);
        message.add("createSurface", surface);
        return message.toString();
    }

    // ---- Small things

    /** The canonical JSON Pointer of a binding {"@path":"/a/b"}: one to four plain object keys. */
    private static String binding(JsonObject bound) {
        if (bound == null || bound.size() != 1) throw invalid();
        return path(bound.getAsJsonPrimitive("@path").getAsString());
    }

    private static String path(String pointer) {
        if (pointer == null || !pointer.startsWith("/")) throw invalid();
        String[] keys = pointer.substring(1).split("/", -1);
        if (keys.length > MAX_PATH_DEPTH) throw invalid();
        for (String key : keys) if (key.isEmpty() || key.length() > MAX_ID || key.contains("~") || !key.equals(Conversation.clean(key))) throw invalid();
        return pointer;
    }

    private static JsonElement get(JsonObject data, String path) {
        JsonElement at = data;
        for (String key : path.substring(1).split("/")) {
            if (at == null || !at.isJsonObject()) return null;
            at = at.getAsJsonObject().get(key);
        }
        return at;
    }

    /** A copy of {@code data} with {@code value} at {@code path}; a null value removes what is there. */
    private static JsonObject with(JsonObject data, String path, JsonElement value) {
        JsonObject copy = data.deepCopy(), at = copy;
        String[] keys = path.substring(1).split("/");
        for (int i = 0; i < keys.length - 1; i++) {
            JsonElement next = at.get(keys[i]);
            if (next == null || next.isJsonNull()) { next = new JsonObject(); at.add(keys[i], next); }
            at = next.getAsJsonObject();
        }
        if (value == null || value.isJsonNull()) at.remove(keys[keys.length - 1]); else at.add(keys[keys.length - 1], value.deepCopy());
        return copy;
    }

    private static double snap(double value, double min, double max, int steps) {
        double v = Double.isNaN(value) ? min : Math.max(min, Math.min(max, value));
        if (steps > 0) { double step = (max - min) / steps; v = min + Math.round((v - min) / step) * step; }
        return Math.round(v * 100.0) / 100.0;
    }

    /** Whole numbers are written without a fraction. */
    private static JsonPrimitive numeral(double value) {
        return value == Math.rint(value) && Math.abs(value) < 1e15 ? new JsonPrimitive((long) value) : new JsonPrimitive(value);
    }

    /** Typed text without control and invisible format characters; line breaks, and spaces at the ends, are kept. */
    private static String uncontrolled(String value) {
        if (value == null) return "";
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); ) {
            int c = value.codePointAt(i);
            int type = Character.getType(c);
            boolean unsafe = (Character.isISOControl(c) && c != '\n') || type == Character.LINE_SEPARATOR
                    || type == Character.PARAGRAPH_SEPARATOR || type == Character.FORMAT || type == Character.SURROGATE;
            if (!unsafe) out.appendCodePoint(c);
            i += Character.charCount(c);
        }
        return out.toString();
    }

    /** The cleaned string field; null when it is missing. Any other kind of value is rejected. */
    private static String string(JsonObject o, String name) {
        JsonElement value = o.get(name);
        if (value == null) return null;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) throw invalid();
        return Conversation.clean(value.getAsString());
    }

    /** A text written out in the form. A binding or a function call in its place is not in the catalog. */
    private static String literal(JsonObject o, String name) { return string(o, name); }

    private static String needed(String value, int limit) {
        if (value == null || value.isEmpty()) throw invalid();
        return ChecksReport.clip(value, limit);
    }

    private static String choice(JsonObject o, String name, String... allowed) {
        String value = string(o, name);
        if (value == null) return allowed[0];
        for (String one : allowed) if (one.equals(value)) return one;
        throw invalid();
    }

    private static Double number(JsonObject o, String name) {
        JsonElement value = o.get(name);
        if (value == null) return null;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || !Double.isFinite(value.getAsDouble())) throw invalid();
        return value.getAsDouble();
    }

    private static boolean flag(JsonObject o, String name) {
        JsonElement value = o.get(name);
        if (value == null) return false;
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) throw invalid();
        return value.getAsBoolean();
    }

    private static void only(JsonObject o, Set<String> fields) {
        for (String field : o.keySet()) if (!fields.contains(field)) throw invalid();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("The form could not be read.");
    }
}
