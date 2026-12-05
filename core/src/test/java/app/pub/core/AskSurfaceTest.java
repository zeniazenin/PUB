package app.pub.core;

import app.pub.core.AskSurface.Component;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class AskSurfaceTest {
    /** JSON written with single quotes, for reading. */
    private static String q(String text) { return text.replace('\'', '"'); }

    private static final String GO = "{'id':'go','component':'Button','child':'goText','action':{'event':{'name':'answer'}}},{'id':'goText','component':'Text','text':'Send'}";

    /** One createSurface message: a root Column with exactly these children, and these components. */
    private static String bare(String data, String children, String components) {
        return q("{'version':'1.0','createSurface':{'surfaceId':'s','dataModel':" + data + ",'components':[{'id':'root','component':'Column','children':[" + children + "]}," + components + "]}}");
    }

    /** A form with the given components, top to bottom, and a Send button under them. */
    private static String form(String data, String... components) {
        StringBuilder children = new StringBuilder(), list = new StringBuilder();
        for (String component : components) {
            children.append('\'').append(JsonParser.parseString(q(component)).getAsJsonObject().get("id").getAsString()).append("',");
            list.append(component).append(',');
        }
        return bare(data, children + "'go'", list + GO);
    }

    private static Component item(AskSurface surface, String id) {
        for (Component item : surface.items) if (item.id.equals(id)) return item;
        throw new AssertionError("No " + id);
    }

    private static List<String> ids(AskSurface surface) {
        List<String> ids = new ArrayList<>();
        for (Component item : surface.items) ids.add(item.id);
        return ids;
    }

    private static JsonObject json(String text) { return JsonParser.parseString(q(text)).getAsJsonObject(); }

    @Test public void theAgentsInstructionsDescribeExactlyTheCatalogAndTheirExampleIsAValidForm() {
        AskSurface surface = AskSurface.parse(AskGuide.EXAMPLE);
        assertEquals(List.of("kind", "birds", "go"), ids(surface));
        for (String component : AskSurface.COMPONENTS) assertTrue(component, AskGuide.TEXT.contains("- " + component + " {"));
        for (String function : AskSurface.FUNCTIONS) assertTrue(function, AskGuide.TEXT.contains("\"" + function + "\""));
        assertTrue(AskGuide.TEXT.contains(AskSurface.CATALOG_ID));
        assertTrue(AskGuide.TEXT.contains(AskGuide.EXAMPLE));
        assertTrue("The guide is part of every lead-agent request: " + AskGuide.TEXT.length(), AskGuide.TEXT.length() < 5000);
        assertTrue(AskGuide.TEXT.contains("at most " + AskSurface.MAX_VALUE + " characters"));
        assertTrue(AskGuide.TEXT.contains("holds up to " + AskSurface.MAX_LONG_VALUE));
        // What is stored is a v1.0 message under PUB's own catalog, and reads back as itself.
        String stored = surface.toJson();
        assertEquals(stored, AskSurface.parse(stored).toJson());
        assertEquals(stored, AskSurface.parseStored(stored).toJson());
        assertTrue(stored.length() <= AskSurface.MAX_JSON_CHARS);
        JsonObject message = JsonParser.parseString(stored).getAsJsonObject();
        assertEquals("1.0", message.get("version").getAsString());
        assertEquals(2, message.size());
        JsonObject created = message.getAsJsonObject("createSurface");
        assertEquals(AskSurface.CATALOG_ID, created.get("catalogId").getAsString());
        assertEquals("ask", created.get("surfaceId").getAsString());
        assertEquals(json("{'kind':['journal'],'birds':''}"), created.getAsJsonObject("dataModel"));
    }

    @Test public void aTapOnTheButtonBecomesTheUsersAnswerAndAnA2uiAction() {
        AskSurface surface = AskSurface.parse(AskGuide.EXAMPLE);
        Component kind = item(surface, "kind"), birds = item(surface, "birds"), go = item(surface, "go");
        JsonObject start = surface.initialData();
        assertEquals(List.of("journal"), AskSurface.chosen(kind, start));
        JsonObject data = AskSurface.withText(birds, AskSurface.withOption(kind, start, "play"), "Robin");
        assertEquals("Entering a value never changes the data it started from", json("{'kind':['journal'],'birds':''}"), start);
        assertEquals("The surface keeps its starting values", start, surface.initialData());

        AskSurface.Answer answer = surface.answer(go, data, "2026-12-05T10:00:00Z");
        assertEquals("What should it do? Play recorded calls\nBirds to list first: Robin", answer.summary);
        JsonObject message = JsonParser.parseString(answer.actionJson).getAsJsonObject();
        assertEquals(2, message.size());
        assertEquals("1.0", message.get("version").getAsString());
        JsonObject action = message.getAsJsonObject("action");
        assertEquals(java.util.Set.of("name", "surfaceId", "sourceComponentId", "timestamp", "context"), action.keySet());
        assertEquals("answer", action.get("name").getAsString());
        assertEquals("ask", action.get("surfaceId").getAsString());
        assertEquals("go", action.get("sourceComponentId").getAsString());
        assertEquals("2026-12-05T10:00:00Z", action.get("timestamp").getAsString());
        assertEquals(json("{'kind':['play'],'birds':'Robin'}"), action.getAsJsonObject("context"));
        assertEquals(json("{'kind':['play'],'birds':'Robin'}"), JsonParser.parseString(answer.dataJson));

        // The button's own check: nothing is sent while it fails.
        JsonObject nothingChosen = json("{'kind':[],'birds':''}");
        assertEquals("Choose one", AskSurface.error(go, nothingChosen));
        assertNull(surface.answer(go, nothingChosen, "2026-12-05T10:00:00Z"));
        assertNull("Only a button of this form sends", surface.answer(kind, data, "2026-12-05T10:00:00Z"));
    }

    @Test public void nestedColumnsAreOneListAndAFormMayArriveAsSeveralMessages() {
        String messages = q("[{'version':'1.0','createSurface':{'surfaceId':'s','sendDataModel':true}},"
                + "{'version':'1.0','updateComponents':{'surfaceId':'s','components':[{'id':'root','component':'Column','children':['intro','box']},"
                + "{'id':'box','component':'Column','children':['on','go'],'justify':'center','align':'stretch','weight':1},"
                + "{'id':'intro','component':'Text','text':'One thing first','variant':'h2'},"
                + "{'id':'on','component':'CheckBox','label':'Sound','value':{'@path':'/prefs/sound'},'@accessibility':{'label':'Sound'}},"
                + "{'id':'orphan','component':'Text','text':'Not in the tree'}," + GO + "]}},"
                + "{'version':'1.0','updateDataModel':{'surfaceId':'s','path':'/prefs/sound','value':true}}]");
        AskSurface surface = AskSurface.parse(messages);
        assertEquals(List.of("intro", "on", "go"), ids(surface));
        assertEquals("An unknown text style is only a hint", "body", item(surface, "intro").variant);
        assertTrue(AskSurface.checked(item(surface, "on"), surface.initialData()));
        assertEquals("Send", item(surface, "go").label);
        assertEquals(surface.toJson(), AskSurface.parse("{\"messages\":" + messages + "}").toJson());
        JsonObject root = JsonParser.parseString(surface.toJson()).getAsJsonObject().getAsJsonObject("createSurface").getAsJsonArray("components").get(0).getAsJsonObject();
        assertEquals(q("['intro','on','go']"), root.getAsJsonArray("children").toString());
        assertEquals(surface.toJson(), AskSurface.parse(surface.toJson()).toJson());
    }

    @Test public void anythingOutsideTheCatalogRejectsTheWholeForm() {
        String box = "{'id':'a','component':'CheckBox','label':'A','value':{'@path':'/a'}}";
        String picker = "{'id':'a','component':'ChoicePicker','label':'A','value':{'@path':'/a'},'options':";
        Map<String, String> invalid = new LinkedHashMap<>();
        invalid.put("an image", form("{}", "{'id':'a','component':'Image','url':'https://example.com/a.png'}"));
        invalid.put("a row", form("{}", "{'id':'a','component':'Row','children':[]}"));
        invalid.put("an icon button", bare("{}", "'go'", "{'id':'go','component':'Button','child':'i','action':{'event':{'name':'x'}}},{'id':'i','component':'Icon','name':'send'}"));
        invalid.put("children from a template", q("{'version':'1.0','createSurface':{'surfaceId':'s','components':[{'id':'root','component':'Column','children':{'componentId':'go','path':'/list'}}," + GO + "]}}"));
        invalid.put("an obscured field", form("{}", "{'id':'a','component':'TextField','label':'Password','value':{'@path':'/a'},'variant':'obscured'}"));
        invalid.put("a function action", bare("{}", "'go'", "{'id':'go','component':'Button','child':'t','action':{'functionCall':{'@call':'openUrl','args':{'url':'https://example.com'}}}},{'id':'t','component':'Text','text':'Open'}"));
        invalid.put("a regex check", form("{}", "{'id':'a','component':'TextField','label':'A','value':{'@path':'/a'},'@checks':[{'condition':{'@call':'regex','args':{'value':{'@path':'/a'},'pattern':'(a+)+$'}}}]}"));
        invalid.put("a combined check", form("{}", "{'id':'a','component':'TextField','label':'A','value':{'@path':'/a'},'@checks':[{'condition':{'@call':'and','args':{'values':[true,true]}}}]}"));
        invalid.put("a check that is a path", form("{}", "{'id':'a','component':'TextField','label':'A','value':{'@path':'/a'},'@checks':[{'condition':{'@path':'/ok'}}]}"));
        invalid.put("a check on a literal", form("{}", "{'id':'a','component':'TextField','label':'A','value':{'@path':'/a'},'@checks':[{'condition':{'@call':'required','args':{'value':'x'}}}]}"));
        invalid.put("a range check without a range", form("{}", "{'id':'a','component':'TextField','label':'A','value':{'@path':'/a'},'@checks':[{'condition':{'@call':'numeric','args':{'value':{'@path':'/a'}}}}]}"));
        invalid.put("a bound label", form("{}", "{'id':'a','component':'CheckBox','label':{'@path':'/label'},'value':{'@path':'/a'}}"));
        invalid.put("a computed text", form("{}", "{'id':'a','component':'Text','text':{'@call':'formatString','args':{'value':'Hi'}}}"));
        invalid.put("an unknown property", form("{}", "{'id':'a','component':'CheckBox','label':'A','value':{'@path':'/a'},'url':'https://example.com'}"));
        invalid.put("two inputs on one value", form("{}", box, "{'id':'b','component':'CheckBox','label':'B','value':{'@path':'/a'}}"));
        for (String path : List.of("a", "/", "/a//b", "/a/b/c/d/e", "/a~1b", "")) {
            invalid.put("the path " + path, form("{}", "{'id':'a','component':'CheckBox','label':'A','value':{'@path':'" + path + "'}}"));
        }
        invalid.put("a binding with more in it", form("{}", "{'id':'a','component':'CheckBox','label':'A','value':{'@path':'/a','default':true}}"));
        invalid.put("a value under a value", form("{'a':true}", "{'id':'b','component':'CheckBox','label':'B','value':{'@path':'/a/b'}}"));
        invalid.put("the old protocol", form("{}", box).replace("\"version\":\"1.0\"", "\"version\":\"v0.9\""));
        invalid.put("another catalog", form("{}", box).replace("\"surfaceId\":\"s\"", "\"surfaceId\":\"s\",\"catalogId\":\"https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json\""));
        invalid.put("a component of another catalog", form("{}", "{'id':'a','component':'CheckBox','label':'A','value':{'@path':'/a'},'@catalogId':'other'}"));
        invalid.put("no surface id", form("{}", box).replace("\"surfaceId\":\"s\",", ""));
        invalid.put("no root", q("{'version':'1.0','createSurface':{'surfaceId':'s','components':[" + GO + "]}}"));
        invalid.put("a root that is no column", q("{'version':'1.0','createSurface':{'surfaceId':'s','components':[{'id':'root','component':'Button','child':'goText','action':{'event':{'name':'x'}}},{'id':'goText','component':'Text','text':'Send'}]}}"));
        invalid.put("a loop", bare("{}", "'box','go'", "{'id':'box','component':'Column','children':['box']}," + GO));
        invalid.put("a component drawn twice", bare("{}", "'t','t','go'", "{'id':'t','component':'Text','text':'Twice'}," + GO));
        invalid.put("a missing child", bare("{}", "'nowhere','go'", GO));
        invalid.put("a button label that is also drawn", bare("{}", "'goText','go'", GO));
        invalid.put("a button without a label", bare("{}", "'go'", "{'id':'go','component':'Button','child':'nowhere','action':{'event':{'name':'x'}}}"));
        invalid.put("a button without an event name", bare("{}", "'go'", "{'id':'go','component':'Button','child':'goText','action':{'event':{}}},{'id':'goText','component':'Text','text':'Send'}"));
        invalid.put("a list in a button's context", bare("{}", "'go'", "{'id':'go','component':'Button','child':'goText','action':{'event':{'name':'x','context':{'a':[1]}}}},{'id':'goText','component':'Text','text':'Send'}"));
        invalid.put("no button", bare("{}", "'a'", box));
        invalid.put("an empty text", form("{}", "{'id':'a','component':'Text','text':'  '}"));
        invalid.put("an id with a space", form("{}", "{'id':'a b','component':'Text','text':'Hi'}"));
        invalid.put("no options", form("{}", picker + "[]}"));
        invalid.put("the same option twice", form("{}", picker + "[{'label':'A','value':'a'},{'label':'B','value':'a'}]}"));
        invalid.put("an option without a value", form("{}", picker + "[{'label':'A','value':''}]}"));
        invalid.put("a slider without a range", form("{}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'},'min':5,'max':5}"));
        invalid.put("a slider without a maximum", form("{}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'}}"));
        invalid.put("a slider with half a step", form("{}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'},'max':5,'steps':1.5}"));
        invalid.put("a slider beyond any control", form("{}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'},'max':1e39}"));
        invalid.put("a slider past the largest range", form("{}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'},'min':-2e9,'max':0}"));
        invalid.put("a slider whose ends a control cannot tell apart", form("{}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'},'min':100000000,'max':100000000.5}"));
        invalid.put("a slider on a text", form("{'a':'loud'}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'},'max':5}"));
        invalid.put("a checkbox on a text", form("{'a':'yes'}", box));
        invalid.put("an input without a value", form("{}", "{'id':'a','component':'CheckBox','label':'A'}"));
        invalid.put("another message", q("[{'version':'1.0','createSurface':{'surfaceId':'s','components':[{'id':'root','component':'Column','children':['go']}," + GO + "]}},{'version':'1.0','deleteSurface':{'surfaceId':'s'}}]"));
        invalid.put("an update for another surface", q("[{'version':'1.0','createSurface':{'surfaceId':'s','components':[{'id':'root','component':'Column','children':['go']}," + GO + "]}},{'version':'1.0','updateDataModel':{'surfaceId':'other','value':{}}}]"));
        invalid.put("an update before the surface", q("[{'version':'1.0','updateDataModel':{'surfaceId':'s','value':{}}},{'version':'1.0','createSurface':{'surfaceId':'s','components':[{'id':'root','component':'Column','children':['go']}," + GO + "]}}]"));
        invalid.put("something beside the message", form("{}", box).replaceFirst("\\{", "{\"note\":\"hi\","));
        invalid.put("not an object", "\"a form\"");
        invalid.put("not JSON", "{");
        invalid.put("too much", form("{'x':'" + "x".repeat(AskSurface.MAX_INPUT_CHARS) + "'}", box));

        StringBuilder four = new StringBuilder(), fourIds = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            fourIds.append(i == 0 ? "" : ",").append("'b").append(i).append('\'');
            four.append(i == 0 ? "" : ",").append("{'id':'b" + i + "','component':'Button','child':'t" + i + "','action':{'event':{'name':'x'}}},{'id':'t" + i + "','component':'Text','text':'B" + i + "'}");
        }
        invalid.put("four buttons", bare("{}", fourIds.toString(), four.toString()));
        String[] nine = new String[AskSurface.MAX_INPUTS + 1], texts = new String[AskSurface.MAX_ITEMS];
        for (int i = 0; i < nine.length; i++) nine[i] = "{'id':'c" + i + "','component':'CheckBox','label':'C','value':{'@path':'/c" + i + "'}}";
        for (int i = 0; i < texts.length; i++) texts[i] = "{'id':'t" + i + "','component':'Text','text':'Line'}";
        invalid.put("nine inputs", form("{}", nine));
        invalid.put("seventeen things to draw", form("{}", texts));
        String[] full = new String[AskSurface.MAX_ITEMS - 1];
        for (int i = 0; i < full.length; i++) full[i] = "{'id':'t" + i + "','component':'Text','text':'" + "x".repeat(AskSurface.MAX_TEXT) + "'}";
        invalid.put("more than is stored", form("{'note':'" + "y".repeat(4000) + "'}", full));

        for (Map.Entry<String, String> entry : invalid.entrySet()) {
            String label = entry.getKey(), text = entry.getValue();
            assertThrows(label, IllegalArgumentException.class, () -> AskSurface.parse(text));
            assertNull(label, AskSurface.parseStored(text));
            if (!label.equals("not JSON") && !label.equals("too much")) assertNull(label, AskSurface.fromModel(JsonParser.parseString(text)));
        }
        // The limits themselves are allowed.
        assertEquals(AskSurface.MAX_INPUTS + 1, AskSurface.parse(form("{}", java.util.Arrays.copyOf(nine, AskSurface.MAX_INPUTS))).items.size());
        assertEquals(AskSurface.MAX_ITEMS, AskSurface.parse(form("{}", java.util.Arrays.copyOf(texts, AskSurface.MAX_ITEMS - 1))).items.size());
    }

    @Test public void aFormThatCannotBeReadIsNoFormAndNeverAnError() {
        assertNull(AskSurface.fromModel(null));
        assertNull(AskSurface.fromModel(JsonNull.INSTANCE));
        assertNull(AskSurface.fromModel(new JsonPrimitive("a form")));
        assertNull(AskSurface.fromModel(new JsonObject()));
        assertNull(AskSurface.parseStored(null));
        assertNull(AskSurface.parseStored(""));
        assertThrows(IllegalArgumentException.class, () -> AskSurface.parse(null));
        assertNotNull(AskSurface.fromModel(JsonParser.parseString(AskGuide.EXAMPLE)));
    }

    @Test public void startingValuesAreMadeToFitTheirInputs() {
        String abc = "[{'label':'A','value':'a'},{'label':'B','value':'b'},{'label':'C','value':'c'}]";
        AskSurface surface = AskSurface.parse(form(
                "{'n':5,'pick':'b','many':['z','c','a','c'],'vol':7.4,'when':'2026-12-05T14:30:59Z','day':'2026-12-05T10:00:00'}",
                "{'id':'t','component':'TextField','label':'Count','value':{'@path':'/n'},'variant':'number','weight':1}",
                "{'id':'one','component':'ChoicePicker','label':'Pick','options':" + abc + ",'value':{'@path':'/pick'},'filterable':false}",
                "{'id':'many','component':'ChoicePicker','label':'Many','variant':'multipleSelection','displayStyle':'chips','options':" + abc + ",'value':{'@path':'/many'}}",
                "{'id':'ex','component':'ChoicePicker','options':" + abc + ",'value':['c','b']}",
                "{'id':'vol','component':'Slider','label':'Volume','max':10,'steps':5,'value':{'@path':'/vol'}}",
                "{'id':'free','component':'Slider','label':'Balance','min':-1,'max':1,'value':{'@path':'/set/balance'}}",
                "{'id':'when','component':'DateTimeInput','label':'When','enableDate':true,'enableTime':true,'value':{'@path':'/when'}}",
                "{'id':'day','component':'DateTimeInput','label':'Day','value':{'@path':'/day'},'min':'2026-12-01','max':'2026-12-31T23:59:00'}"));
        JsonObject data = surface.initialData();
        assertEquals("A number given for a text field is its text", "5", AskSurface.text(item(surface, "t"), data));
        assertEquals("number", item(surface, "t").variant);
        assertEquals("One value given for a picker is its choice", List.of("b"), AskSurface.chosen(item(surface, "one"), data));
        assertFalse(item(surface, "one").multiple());
        assertFalse(item(surface, "one").chips);
        assertEquals("Only options count, once each, in the order shown", List.of("a", "c"), AskSurface.chosen(item(surface, "many"), data));
        assertTrue(item(surface, "many").multiple());
        assertTrue(item(surface, "many").chips);
        // An input given a value instead of a place for it gets a place of its own, and a label from it.
        assertEquals("/ex", item(surface, "ex").path);
        assertEquals("ex", item(surface, "ex").label);
        assertEquals("With one choice allowed, one is kept", List.of("b"), AskSurface.chosen(item(surface, "ex"), data));
        assertEquals(8, AskSurface.number(item(surface, "vol"), data), 0);
        assertEquals("Without a value a slider starts at its lowest", -1, AskSurface.number(item(surface, "free"), data), 0);
        assertEquals("2026-12-05T14:30", AskSurface.text(item(surface, "when"), data));
        assertTrue("A date is meant when neither is asked for", item(surface, "day").date);
        assertFalse(item(surface, "day").time);
        assertEquals("2026-12-05", AskSurface.text(item(surface, "day"), data));
        assertEquals("2026-12-01", item(surface, "day").earliest);
        assertEquals("2026-12-31", item(surface, "day").latest);
        assertEquals(json("{'n':'5','pick':['b'],'many':['a','c'],'vol':8,'when':'2026-12-05T14:30','day':'2026-12-05','ex':['b'],'set':{'balance':-1}}"), data);
        assertEquals(surface.toJson(), AskSurface.parse(surface.toJson()).toJson());

        AskSurface moments = AskSurface.parse(form("{'at':'09:05:00','bad':'tomorrow','late':'2027-01-01'}",
                "{'id':'at','component':'DateTimeInput','label':'At','enableTime':true,'value':{'@path':'/at'},'min':'08:00','max':'not a time'}",
                "{'id':'bad','component':'DateTimeInput','label':'Bad','enableDate':true,'value':{'@path':'/bad'}}",
                "{'id':'late','component':'DateTimeInput','label':'Late','enableDate':true,'value':{'@path':'/late'},'max':'2026-12-31'}",
                "{'id':'none','component':'DateTimeInput','label':'None','enableDate':true,'value':{'@path':'/none'}}"));
        JsonObject values = moments.initialData();
        assertEquals("09:05", AskSurface.text(item(moments, "at"), values));
        assertEquals("08:00", item(moments, "at").earliest);
        assertEquals("A limit that is no time is no limit", "", item(moments, "at").latest);
        assertEquals("", AskSurface.text(item(moments, "bad"), values));
        assertEquals("A starting value outside the range is not a value", "", AskSurface.text(item(moments, "late"), values));
        assertEquals("", AskSurface.text(item(moments, "none"), values));

        // A date picker shows 1900 to 2100: a date outside those years is no date and no limit, and cannot be entered.
        AskSurface far = AskSurface.parse(form("{'old':'1066-10-14','then':'2300-01-01T10:00'}",
                "{'id':'old','component':'DateTimeInput','label':'Old','enableDate':true,'value':{'@path':'/old'},'min':'1800-01-01','max':'2200-01-01'}",
                "{'id':'then','component':'DateTimeInput','label':'Then','enableDate':true,'enableTime':true,'value':{'@path':'/then'},'min':'0001-01-01T00:00','max':'2100-12-31T23:59'}"));
        JsonObject none = far.initialData();
        assertEquals("", AskSurface.text(item(far, "old"), none));
        assertEquals("", item(far, "old").earliest);
        assertEquals("", item(far, "old").latest);
        assertEquals("", AskSurface.text(item(far, "then"), none));
        assertEquals("", item(far, "then").earliest);
        assertEquals("2100-12-31T23:59", item(far, "then").latest);
        assertSame(none, AskSurface.withMoment(item(far, "old"), none, "2101-01-01"));
        assertSame(none, AskSurface.withMoment(item(far, "old"), none, "1899-12-31"));
        assertEquals("1900-01-01", AskSurface.text(item(far, "old"), AskSurface.withMoment(item(far, "old"), none, "1900-01-01")));
        assertEquals("2100-12-31", AskSurface.text(item(far, "old"), AskSurface.withMoment(item(far, "old"), none, "2100-12-31")));
        assertNull(AskSurface.utcMillis("2101-01-01"));
        assertNull(AskSurface.utcMillis("0001-01-01"));
        assertNotNull(AskSurface.utcMillis("1900-01-01"));
        // The widest slider there is.
        AskSurface wide = AskSurface.parse(form("{}", "{'id':'a','component':'Slider','label':'A','value':{'@path':'/a'},'min':-1e9,'max':1e9,'steps':1000}"));
        assertEquals(1e9, AskSurface.number(item(wide, "a"), AskSurface.withNumber(item(wide, "a"), wide.initialData(), Double.POSITIVE_INFINITY)), 0);
    }

    @Test public void whatTheUserEntersStaysWithinEachInputsRules() {
        String abc = "[{'label':'A','value':'a'},{'label':'B','value':'b'},{'label':'C','value':'c'}]";
        AskSurface surface = AskSurface.parse(form("{}",
                "{'id':'t','component':'TextField','label':'Note','value':{'@path':'/t'},'variant':'longText','placeholder':'Anything'}",
                "{'id':'on','component':'CheckBox','label':'On','value':{'@path':'/on'}}",
                "{'id':'one','component':'ChoicePicker','label':'One','options':" + abc + ",'value':{'@path':'/one'}}",
                "{'id':'many','component':'ChoicePicker','label':'Many','variant':'multipleSelection','options':" + abc + ",'value':{'@path':'/many'}}",
                "{'id':'vol','component':'Slider','label':'Volume','max':10,'steps':5,'value':{'@path':'/vol'}}",
                "{'id':'free','component':'Slider','label':'Balance','min':-1,'max':1,'value':{'@path':'/free'}}",
                "{'id':'when','component':'DateTimeInput','label':'When','enableDate':true,'enableTime':true,'value':{'@path':'/when'},'min':'2026-12-01T08:00','max':'2026-12-31T20:00'}",
                "{'id':'at','component':'DateTimeInput','label':'At','enableTime':true,'value':{'@path':'/at'}}"));
        Component t = item(surface, "t"), on = item(surface, "on"), one = item(surface, "one"), many = item(surface, "many"),
                vol = item(surface, "vol"), free = item(surface, "free"), when = item(surface, "when"), at = item(surface, "at");
        JsonObject data = surface.initialData();
        assertEquals(json("{'t':'','on':false,'one':[],'many':[],'vol':0,'free':-1,'when':'','at':''}"), data);
        assertEquals("Anything", t.placeholder);

        assertEquals("two words \nnext", AskSurface.text(t, AskSurface.withText(t, data, "two\u0000 words​ \nnext")));
        assertEquals("A long text field holds a pasted list", AskSurface.MAX_LONG_VALUE, AskSurface.text(t, AskSurface.withText(t, data, "x".repeat(9000))).length());
        assertEquals("", AskSurface.text(t, AskSurface.withText(t, data, null)));
        assertTrue(AskSurface.checked(on, AskSurface.withChecked(on, data, true)));

        JsonObject picked = AskSurface.withOption(one, data, "b");
        assertEquals(List.of("b"), AskSurface.chosen(one, picked));
        assertEquals("Another choice replaces it", List.of("c"), AskSurface.chosen(one, AskSurface.withOption(one, picked, "c")));
        assertEquals("A tap on the chosen one leaves it chosen", List.of("b"), AskSurface.chosen(one, AskSurface.withOption(one, picked, "b")));
        JsonObject several = AskSurface.withOption(many, AskSurface.withOption(many, data, "c"), "a");
        assertEquals("In the order shown", List.of("a", "c"), AskSurface.chosen(many, several));
        assertEquals(List.of("c"), AskSurface.chosen(many, AskSurface.withOption(many, several, "a")));

        assertEquals(10, AskSurface.number(vol, AskSurface.withNumber(vol, data, 100)), 0);
        assertEquals(4, AskSurface.number(vol, AskSurface.withNumber(vol, data, 3.1)), 0);
        assertEquals(0, AskSurface.number(vol, AskSurface.withNumber(vol, data, Double.NaN)), 0);
        assertEquals(0.13, AskSurface.number(free, AskSurface.withNumber(free, data, 0.126)), 1e-9);
        assertEquals("Whole numbers have no fraction", "{\"vol\":4}", AskSurface.withNumber(vol, new JsonObject(), 4.2).toString());

        assertEquals("2026-12-10T09:30", AskSurface.text(when, AskSurface.withMoment(when, data, "2026-12-10T09:30")));
        JsonObject set = AskSurface.withMoment(when, data, "2026-12-10T09:30");
        assertSame("Before the earliest", set, AskSurface.withMoment(when, set, "2026-12-01T07:59"));
        assertSame("After the latest", set, AskSurface.withMoment(when, set, "2026-12-31T20:01"));
        assertSame("Not the form it is kept in", set, AskSurface.withMoment(when, set, "10/12/2026 09:30"));
        assertSame(set, AskSurface.withMoment(when, set, "2026-12-10"));
        assertEquals("Cleared", "", AskSurface.text(when, AskSurface.withMoment(when, set, "")));
        assertEquals("21:05", AskSurface.text(at, AskSurface.withMoment(at, data, "21:05")));

        // What a date picker and a time picker give and take.
        assertEquals("2026-12-05", AskSurface.isoDate(AskSurface.utcMillis("2026-12-05")));
        assertEquals(1796428800000L, (long) AskSurface.utcMillis("2026-12-05"));
        assertNull(AskSurface.utcMillis("soon"));
        assertNull(AskSurface.utcMillis(""));
        assertEquals("09:05", AskSurface.isoTime(9, 5));
        assertEquals("2026-12-05T00:00", AskSurface.moment(when, "2026-12-05", ""));
        assertEquals("2026-12-05T14:30", AskSurface.moment(when, "2026-12-05", "14:30"));
        assertEquals("A time alone is not a moment", "", AskSurface.moment(when, "", "14:30"));
        assertEquals("14:30", AskSurface.moment(at, "", "14:30"));
        assertEquals("2026-12-05", AskSurface.datePart(when, "2026-12-05T14:30"));
        assertEquals("14:30", AskSurface.timePart(when, "2026-12-05T14:30"));
        assertEquals("", AskSurface.datePart(when, ""));
        assertEquals("", AskSurface.timePart(when, ""));
        assertEquals("", AskSurface.datePart(at, "14:30"));
        assertEquals("14:30", AskSurface.timePart(at, "14:30"));
        assertFalse(AskSurface.allowsDate(when, "2026-11-30"));
        assertTrue(AskSurface.allowsDate(when, "2026-12-01"));
        assertTrue(AskSurface.allowsDate(when, "2026-12-31"));
        assertFalse(AskSurface.allowsDate(when, "2027-01-01"));
        assertTrue(AskSurface.allowsDate(at, "1999-01-01"));
    }

    @Test public void checksSayWhatIsWrongAndHoldTheButton() {
        AskSurface surface = AskSurface.parse(bare("{'name':'','age':'','mail':'','agree':false}", "'name','age','mail','agree','tags','go'",
                "{'id':'name','component':'TextField','label':'Name','value':{'@path':'/name'},'@checks':["
                + "{'condition':{'@call':'required','args':{'value':{'@path':'/name'}}}},"
                + "{'condition':{'@call':'length','args':{'value':{'@path':'/name'},'max':5}},'message':'At most five letters'}]},"
                + "{'id':'age','component':'TextField','label':'Age','variant':'number','value':{'@path':'/age'},'@checks':[{'condition':{'@call':'numeric','args':{'value':{'@path':'/age'},'min':1,'max':120},'returnType':'validationResult'}}]},"
                + "{'id':'mail','component':'TextField','label':'Mail','value':{'@path':'/mail'},'@checks':[{'condition':{'@call':'email','args':{'value':{'@path':'/mail'}}}}]},"
                + "{'id':'agree','component':'CheckBox','label':'Agree','value':{'@path':'/agree'},'@checks':[{'condition':{'@call':'required','args':{'value':{'@path':'/agree'}}}}]},"
                + "{'id':'tags','component':'ChoicePicker','label':'Tags','variant':'multipleSelection','options':[{'label':'A','value':'a'}],'value':{'@path':'/tags'},'@checks':[{'condition':{'@call':'required','args':{'value':{'@path':'/tags'}}},'message':'Pick one'}]},"
                + "{'id':'go','component':'Button','child':'goText','variant':'primary','action':{'event':{'name':'answer'}},'@checks':["
                + "{'condition':{'@call':'required','args':{'value':{'@path':'/name'}}},'message':'Give a name first'},"
                + "{'condition':{'@call':'length','args':{'value':{'@path':'/name'},'min':2}}}]},"
                + "{'id':'goText','component':'Text','text':'Send'}"));
        Component name = item(surface, "name"), age = item(surface, "age"), mail = item(surface, "mail"), agree = item(surface, "agree"),
                tags = item(surface, "tags"), go = item(surface, "go");
        JsonObject data = surface.initialData();
        assertEquals("Needed", AskSurface.error(name, data));
        assertEquals("Needed", AskSurface.error(name, AskSurface.withText(name, data, "   ")));
        assertEquals("At most five letters", AskSurface.error(name, AskSurface.withText(name, data, "Robert")));
        assertNull(AskSurface.error(name, AskSurface.withText(name, data, "Bob")));

        assertEquals("Not a number in the allowed range", AskSurface.error(age, data));
        for (String wrong : List.of("abc", "0", "121", "NaN", "1e999")) assertNotNull(wrong, AskSurface.error(age, AskSurface.withText(age, data, wrong)));
        for (String right : List.of("1", " 7 ", "7,5", "120")) assertNull(right, AskSurface.error(age, AskSurface.withText(age, data, right)));

        assertEquals("Not an email address", AskSurface.error(mail, data));
        for (String wrong : List.of("a@b", "@b.c", "a b@c.d", "a@b.", "a@@b.c", "a@.c")) assertNotNull(wrong, AskSurface.error(mail, AskSurface.withText(mail, data, wrong)));
        assertNull(AskSurface.error(mail, AskSurface.withText(mail, data, "ann@example.com")));

        // "required" asks for a value, as the protocol defines it: an unticked box has one, an empty list has none.
        assertNull(AskSurface.error(agree, data));
        assertEquals("Pick one", AskSurface.error(tags, data));
        assertNull(AskSurface.error(tags, AskSurface.withOption(tags, data, "a")));

        assertEquals("primary", go.variant);
        assertEquals("Give a name first", AskSurface.error(go, data));
        assertNull(surface.answer(go, data, "2026-12-05T10:00:00Z"));
        assertEquals("Too short or too long", AskSurface.error(go, AskSurface.withText(name, data, "B")));
        JsonObject named = AskSurface.withText(name, data, "Bob");
        assertNull(AskSurface.error(go, named));
        // A button answers to its own checks only: the other inputs still show theirs.
        assertNotNull(AskSurface.error(age, named));
        assertNotNull(surface.answer(go, named, "2026-12-05T10:00:00Z"));
        assertEquals(surface.toJson(), AskSurface.parse(surface.toJson()).toJson());
    }

    @Test public void theAnswerReadsAsOneLinePerInput() {
        AskSurface choice = AskSurface.parse(bare("{}", "'q','a','b'", "{'id':'q','component':'Text','text':'Which one?','variant':'caption'},"
                + "{'id':'a','component':'Button','child':'at','action':{'event':{'name':'pick','context':{'kind':'journal','count':3,'sure':true,'gone':{'@path':'/nothing'}}}}},{'id':'at','component':'Text','text':'Keep a journal'},"
                + "{'id':'b','component':'Button','child':'bt','variant':'borderless','action':{'event':{'name':'pick','context':{'kind':'play'}}}},{'id':'bt','component':'Text','text':'Play recorded calls'}"));
        assertEquals("caption", item(choice, "q").variant);
        AskSurface.Answer picked = choice.answer(item(choice, "b"), choice.initialData(), "2026-12-05T10:00:00Z");
        assertEquals("Without inputs the button is the answer", "Play recorded calls", picked.summary);
        assertEquals(json("{'kind':'play'}"), JsonParser.parseString(picked.actionJson).getAsJsonObject().getAsJsonObject("action").getAsJsonObject("context"));
        JsonObject context = JsonParser.parseString(choice.answer(item(choice, "a"), choice.initialData(), "t").actionJson).getAsJsonObject().getAsJsonObject("action").getAsJsonObject("context");
        assertEquals("Values written out are sent as they are, and a place without a value as null", q("{'kind':'journal','count':3,'sure':true,'gone':null}"), context.toString());

        AskSurface surface = AskSurface.parse(bare("{'vol':3}", "'t','on','one','vol','day','when','save','skip'",
                "{'id':'t','component':'TextField','label':'Birds to list first:','value':{'@path':'/t'}},"
                + "{'id':'on','component':'CheckBox','label':'Keep a log','value':{'@path':'/on'}},"
                + "{'id':'one','component':'ChoicePicker','label':'Listen for','variant':'multipleSelection','options':[{'label':'Songbirds','value':'high'},{'label':'Owls and doves','value':'low'}],'value':{'@path':'/one'}},"
                + "{'id':'vol','component':'Slider','label':'Entries per page','min':1,'max':10,'steps':9,'value':{'@path':'/vol'}},"
                + "{'id':'day','component':'DateTimeInput','label':'Starting','enableDate':true,'value':{'@path':'/day'}},"
                + "{'id':'when','component':'DateTimeInput','label':'Remind me','enableDate':true,'enableTime':true,'value':{'@path':'/when'}},"
                + "{'id':'save','component':'Button','child':'saveText','action':{'event':{'name':'answer'}}},{'id':'saveText','component':'Text','text':'Build it'},"
                + "{'id':'skip','component':'Button','child':'skipText','action':{'event':{'name':'skip'}}},{'id':'skipText','component':'Text','text':'You decide'}"));
        JsonObject data = surface.initialData();
        assertEquals("Birds to list first: (left empty)\nKeep a log: no\nListen for: (none chosen)\nEntries per page: 3\nStarting: (not set)\nRemind me: (not set)\nChosen: You decide",
                surface.answer(item(surface, "skip"), data, "t").summary);
        data = AskSurface.withText(item(surface, "t"), data, " Robin, blackbird ");
        data = AskSurface.withChecked(item(surface, "on"), data, true);
        data = AskSurface.withOption(item(surface, "one"), AskSurface.withOption(item(surface, "one"), data, "low"), "high");
        data = AskSurface.withNumber(item(surface, "vol"), data, 7);
        data = AskSurface.withMoment(item(surface, "day"), data, "2026-12-05");
        data = AskSurface.withMoment(item(surface, "when"), data, "2026-12-06T07:30");
        assertEquals("Birds to list first: Robin, blackbird\nKeep a log: yes\nListen for: Songbirds, Owls and doves\nEntries per page: 7\nStarting: 2026-12-05\nRemind me: 2026-12-06 07:30\nChosen: Build it",
                surface.answer(item(surface, "save"), data, "t").summary);
    }

    @Test public void theLongestAnswerFitsInOneMessage() {
        String[] fields = new String[AskSurface.MAX_INPUTS];
        for (int i = 0; i < fields.length; i++) fields[i] = "{'id':'f" + i + "','component':'TextField','label':'" + "L".repeat(400) + "','value':{'@path':'/f" + i + "'}}";
        AskSurface surface = AskSurface.parse(form("{}", fields));
        JsonObject data = surface.initialData();
        for (Component item : surface.items) {
            if (!item.isInput()) continue;
            assertEquals("A long label is shortened", AskSurface.MAX_LABEL, item.label.length());
            data = AskSurface.withText(item, data, "v".repeat(10_000));
        }
        String summary = surface.answer(item(surface, "go"), data, "t").summary;
        assertTrue("" + summary.length(), summary.length() <= AskSurface.MAX_ANSWER);
        assertEquals(AskSurface.MAX_INPUTS, summary.split("\n").length);
    }

    @Test public void textFieldsHaveTheirOwnLimitAndShareTheRoomOfOneMessage() {
        assertEquals("The box under the form keeps 1000 characters of the message", Conversation.MAX_USER_TEXT - 1000, AskSurface.MAX_ANSWER);
        AskSurface two = AskSurface.parse(form("{}",
                "{'id':'s','component':'TextField','label':'Name','value':{'@path':'/s'}}",
                "{'id':'l','component':'TextField','label':'List','variant':'longText','value':{'@path':'/l'}}"));
        Component s = item(two, "s"), l = item(two, "l");
        JsonObject data = two.initialData();
        assertEquals(AskSurface.MAX_VALUE, two.limit(s, data));
        assertEquals(AskSurface.MAX_LONG_VALUE, two.limit(l, data));
        data = two.typed(l, two.typed(s, data, "x".repeat(9000)), "y\n".repeat(9000));
        assertEquals(AskSurface.MAX_VALUE, AskSurface.text(s, data).length());
        assertEquals(AskSurface.MAX_LONG_VALUE, AskSurface.text(l, data).length());
        assertTrue("A pasted list keeps its lines", AskSurface.text(l, data).startsWith("y\ny\ny\n"));
        assertEquals("A full field can be edited, not lengthened", AskSurface.MAX_LONG_VALUE, two.limit(l, data));
        assertEquals("y\u0000z", "yz", AskSurface.text(l, two.typed(l, data, "y\u0000z")));
        assertTrue(two.answer(item(two, "go"), data, "t").summary.length() <= AskSurface.MAX_ANSWER);

        // Eight long fields, each stuffed far past its limit: the first takes what the message has room for.
        String[] fields = new String[AskSurface.MAX_INPUTS];
        for (int i = 0; i < fields.length; i++) fields[i] = "{'id':'f" + i + "','component':'TextField','variant':'longText','label':'" + "L".repeat(400) + "','value':{'@path':'/f" + i + "'}}";
        AskSurface eight = AskSurface.parse(form("{}", fields));
        JsonObject filled = eight.initialData();
        for (Component item : eight.items) if (item.isInput()) filled = eight.typed(item, filled, "v".repeat(10_000));
        String summary = eight.answer(item(eight, "go"), filled, "t").summary;
        assertTrue("" + summary.length(), summary.length() <= AskSurface.MAX_ANSWER);
        assertTrue("The room is used: " + summary.length(), summary.length() > AskSurface.MAX_ANSWER - 100);
        Component first = item(eight, "f0"), last = item(eight, "f7");
        assertTrue(AskSurface.text(first, filled).length() > 5000);
        // An empty field is written "(left empty)", so every field may hold at least that much.
        assertEquals("(left empty)".length(), AskSurface.text(last, filled).length());
        // Nothing a field holds is ever cut by editing it, and what one field gives up the others can use.
        for (Component item : eight.items) if (item.isInput()) {
            assertEquals(AskSurface.text(item, filled).length(), eight.limit(item, filled));
            assertEquals(filled, eight.typed(item, filled, AskSurface.text(item, filled)));
        }
        JsonObject freed = eight.typed(first, filled, "short");
        assertTrue(eight.limit(last, freed) > 5000);

        // A picker counts as the longest answer it can give, so choosing everything later cannot push the answer over.
        StringBuilder options = new StringBuilder("[");
        for (int i = 0; i < AskSurface.MAX_OPTIONS; i++) options.append(i == 0 ? "" : ",").append("{'label':'").append((char) ('a' + i)).append("o".repeat(AskSurface.MAX_OPTION_LABEL - 1)).append("','value':'v").append(i).append("'}");
        options.append(']');
        AskSurface mixed = AskSurface.parse(bare("{}", "'l','m','n','on','go','other'",
                "{'id':'l','component':'TextField','variant':'longText','label':'List','value':{'@path':'/l'}},"
                + "{'id':'m','component':'ChoicePicker','label':'Which','variant':'multipleSelection','options':" + options + ",'value':{'@path':'/m'}},"
                + "{'id':'n','component':'ChoicePicker','label':'More','variant':'multipleSelection','options':" + options + ",'value':{'@path':'/n'}},"
                + "{'id':'on','component':'CheckBox','label':'Sure','value':{'@path':'/on'}},"
                + "{'id':'other','component':'Button','child':'otherText','action':{'event':{'name':'other'}}},"
                + "{'id':'otherText','component':'Text','text':'" + "B".repeat(AskSurface.MAX_BUTTON_LABEL) + "'}," + GO));
        Component list = item(mixed, "l");
        JsonObject chosen = mixed.typed(list, mixed.initialData(), "v".repeat(10_000));
        int held = AskSurface.text(list, chosen).length();
        assertTrue("Room is kept for the pickers: " + held, held < AskSurface.MAX_LONG_VALUE && held > 4000);
        for (String picker : new String[] {"m", "n"}) for (int i = 0; i < AskSurface.MAX_OPTIONS; i++) chosen = AskSurface.withOption(item(mixed, picker), chosen, "v" + i);
        chosen = AskSurface.withChecked(item(mixed, "on"), chosen, true);
        String most = mixed.answer(item(mixed, "other"), chosen, "t").summary;
        assertTrue("" + most.length(), most.length() <= AskSurface.MAX_ANSWER && most.length() > AskSurface.MAX_ANSWER - 100);
        assertTrue(most.endsWith("\nChosen: " + "B".repeat(AskSurface.MAX_BUTTON_LABEL)));
        assertEquals(held, AskSurface.text(list, chosen).length());

        // The fullest form there can be around one text field still leaves that field its whole limit.
        String[] around = new String[AskSurface.MAX_INPUTS];
        for (int i = 0; i < around.length - 1; i++) around[i] = "{'id':'p" + i + "','component':'ChoicePicker','label':'" + "P".repeat(AskSurface.MAX_LABEL) + "','variant':'multipleSelection','options':" + options + ",'value':{'@path':'/p" + i + "'}}";
        around[around.length - 1] = "{'id':'t','component':'TextField','label':'" + "T".repeat(AskSurface.MAX_LABEL) + "','value':{'@path':'/t'}}";
        AskSurface crowded = AskSurface.parse(form("{}", around));
        assertEquals(AskSurface.MAX_VALUE, crowded.limit(item(crowded, "t"), crowded.initialData()));
    }
}
