package app.pub.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

/** What an app may ask ChatGPT, what it gets back, how questions are counted and how checks answer them. */
public class AiContractTest {
    private static JsonObject json(String text) { return JsonParser.parseString(text.replace('\'', '"')).getAsJsonObject(); }
    private static AiContract.Request ask(String args) { return AiContract.parse(json(args)); }
    private static void refused(String args) {
        AiContract.Failure failure = assertThrows(args, AiContract.Failure.class, () -> ask(args));
        assertEquals("invalid_request", failure.code);
    }

    @Test public void readsAPromptOrAConversation() {
        AiContract.Request one = ask("{'prompt':'Hi','instructions':'Be kind'}");
        assertEquals("user", one.messages.get(0).role); assertEquals("Hi", one.messages.get(0).text); assertNull(one.photo);
        assertTrue(AiContract.instructions(one).endsWith("What the app asks of you:\nBe kind"));
        assertEquals(3, ask("{'messages':[{'role':'user','text':'a'},{'role':'assistant','text':'b'},{'role':'user','text':'c'}]}").messages.size());
        String asset = "12345678-1234-1234-1234-123456789abc.jpg";
        assertEquals(asset, ask("{'prompt':'What is it?','photo':'" + asset + "'}").photo);
    }

    @Test public void refusesWhatTheHostCannotSend() {
        for (String args : List.of("{}", "{'prompt':''}", "{'prompt':5}", "{'prompt':'a','messages':[]}", "{'messages':[]}", "{'messages':'a'}",
            "{'messages':[{'role':'assistant','text':'b'}]}", "{'messages':[{'role':'system','text':'b'}]}", "{'messages':[{'role':'user'}]}",
            "{'prompt':'a','photo':'../../secret.jpg'}", "{'prompt':'a','photo':'https://example.com/a.jpg'}", "{'prompt':'a','model':'x'}", "{'prompt':'a','tools':[]}",
            "{'prompt':'a','fields':{}}", "{'prompt':'a','fields':{'a':'date'}}", "{'prompt':'a','fields':{'a b':'text'}}", "{'prompt':'a','fields':[]}")) refused(args);
        refused("{'prompt':'" + "x".repeat(AiContract.MAX_MESSAGE + 1) + "'}");
        refused("{'messages':[" + ("{'role':'user','text':'" + "x".repeat(7000) + "'},").repeat(2) + "{'role':'user','text':'" + "x".repeat(7000) + "'}]}");
    }

    @Test public void textAnswersAlwaysFitOneEvent() {
        AiContract.Request request = ask("{'prompt':'a'}");
        assertEquals("{\"text\":\"Yes\\nno\",\"truncated\":false}", AiContract.answer(request, " Yes\nno\u0007 ").toString());
        for (String raw : List.of("x".repeat(50_000), "<".repeat(50_000), "\"".repeat(50_000), "\ud83d\ude00".repeat(20_000))) {
            JsonObject answer = AiContract.answer(request, raw);
            assertTrue(answer.get("truncated").getAsBoolean());
            assertTrue(answer.toString().length() < ScriptEngine.MAX_MESSAGE - 1000);
            String text = answer.get("text").getAsString();
            assertFalse(text.isEmpty()); assertFalse(Character.isHighSurrogate(text.charAt(text.length() - 1)));
        }
        assertEquals("bad_answer", assertThrows(AiContract.Failure.class, () -> AiContract.answer(request, "  ")).code);
    }

    @Test public void fieldsHaveTheTypesTheAppAskedForOrNull() {
        AiContract.Request request = ask("{'prompt':'a','fields':{'name':'text','kcal':'number','ok':'boolean','tags':'list','other':'text'}}");
        JsonObject data = AiContract.answer(request, "```json\n{\"name\":\"Fern\",\"kcal\":\"12.5\",\"ok\":true,\"tags\":[\"a\",{\"x\":1},\"b\"],\"extra\":\"no\"}\n```");
        assertEquals("{\"name\":\"Fern\",\"kcal\":12.5,\"ok\":true,\"tags\":[\"a\",\"b\"],\"other\":null}", withNulls(data.getAsJsonObject("fields")));
        JsonObject wrong = AiContract.answer(request, "{\"name\":[1],\"kcal\":\"about 12\",\"ok\":\"yes\",\"tags\":{}}").getAsJsonObject("fields");
        for (String key : List.of("name", "kcal", "ok", "tags", "other")) assertTrue(key, wrong.get(key).isJsonNull());
        for (String raw : List.of("I cannot say.", "{broken", "{}")) assertEquals("bad_answer", assertThrows(AiContract.Failure.class, () -> AiContract.answer(request, raw)).code);
    }

    @Test public void aFieldCanBeAListOfRecords() {
        AiContract.Request request = ask("{'prompt':'a','fields':{'items':{'name':'text','amount':'number','fresh':'boolean'},'note':'text'}}");
        assertTrue(AiContract.instructions(request), AiContract.instructions(request).contains("\"items\": an array of at most 40 JSON objects") && AiContract.instructions(request).contains("\"amount\" (a JSON number"));
        String raw = "{\"items\":[{\"name\":\"Milk\",\"amount\":\"2\",\"fresh\":true,\"extra\":1},{\"name\":\"Eggs\",\"amount\":\"a few\"},{\"other\":1},\"text\",{\"name\":[1]}],\"note\":null}";
        JsonObject data = AiContract.answer(request, raw);
        assertEquals("{\"items\":[{\"name\":\"Milk\",\"amount\":2.0,\"fresh\":true},{\"name\":\"Eggs\",\"amount\":null,\"fresh\":null}],\"note\":null}", withNulls(data.getAsJsonObject("fields")));
        assertFalse(data.get("truncated").getAsBoolean());
        // One record without its brackets is still a list; none is an empty list, and anything else is null.
        assertEquals(1, AiContract.answer(request, "{\"items\":{\"name\":\"Milk\"}}").getAsJsonObject("fields").getAsJsonArray("items").size());
        assertEquals(0, AiContract.answer(request, "{\"items\":[]}").getAsJsonObject("fields").getAsJsonArray("items").size());
        assertTrue(AiContract.answer(request, "{\"items\":\"Milk\"}").getAsJsonObject("fields").get("items").isJsonNull());
        for (String columns : List.of("{}", "{'a':'list'}", "{'a':{'b':'text'}}", "{'a b':'text'}", "{'a':1}", "{'a':'text','b':'text','c':'text','d':'text','e':'text','f':'text','g':'text','h':'text','i':'text'}"))
            refused("{'prompt':'a','fields':{'items':" + columns + "}}");
    }

    @Test public void recordsThatDoNotFitAreLeftOutWhole() {
        AiContract.Request request = ask("{'prompt':'a','fields':{'items':{'name':'text','n':'number'},'last':'text'}}");
        JsonObject many = AiContract.answer(request, "{\"items\":[" + "{\"name\":\"x\",\"n\":1},".repeat(60) + "{\"name\":\"x\",\"n\":1}]}");
        assertEquals(AiContract.MAX_RECORDS, many.getAsJsonObject("fields").getAsJsonArray("items").size()); assertTrue(many.get("truncated").getAsBoolean());
        String big = "{\"name\":\"" + "<".repeat(900) + "\",\"n\":1}";
        JsonObject data = AiContract.answer(request, "{\"items\":[" + (big + ",").repeat(30) + big + "],\"last\":\"" + "<".repeat(900) + "\"}");
        assertTrue(data.get("truncated").getAsBoolean()); assertTrue("" + data.toString().length(), data.toString().length() < ScriptEngine.MAX_MESSAGE - 1000);
        assertTrue(data.getAsJsonObject("fields").getAsJsonArray("items").size() > 5);
        for (com.google.gson.JsonElement item : data.getAsJsonObject("fields").getAsJsonArray("items")) {
            assertEquals(java.util.Set.of("name", "n"), item.getAsJsonObject().keySet()); assertEquals(AiContract.MAX_LIST_TEXT, item.getAsJsonObject().get("name").getAsString().length());
        }
    }

    @Test public void manyLongFieldsStillFitOneEvent() {
        StringBuilder fields = new StringBuilder(), raw = new StringBuilder("{");
        for (int i = 0; i < AiContract.MAX_FIELDS; i++) {
            fields.append(i == 0 ? "" : ",").append("'f").append(i).append("':'").append(i % 2 == 0 ? "text" : "list").append("'");
            String long_ = "\"" + "<".repeat(5000) + "\"";
            raw.append(i == 0 ? "" : ",").append("\"f").append(i).append("\":").append(i % 2 == 0 ? long_ : "[" + long_ + "," + long_ + "]");
        }
        JsonObject data = AiContract.answer(ask("{'prompt':'a','fields':{" + fields + "}}"), raw + "}");
        assertTrue(data.get("truncated").getAsBoolean());
        assertTrue("" + data.toString().length(), data.toString().length() < ScriptEngine.MAX_MESSAGE - 1000);
    }
    private static String withNulls(JsonObject o) { return new com.google.gson.GsonBuilder().serializeNulls().create().toJson(o); }

    @Test public void questionsAreCountedPerAppAndPerDay() {
        AiUsage usage = AiUsage.read(null, "2026-12-27").plus("a", 1).plus("a", 1).plus("b", 1);
        AiUsage again = AiUsage.read(usage.toJson(), "2026-12-27");
        assertEquals(2, again.used("a")); assertEquals(1, again.plus("a", -1).used("a")); assertEquals(0, again.without("a").used("a")); assertEquals(1, again.used("b"));
        assertEquals(0, AiUsage.read(usage.toJson(), "2026-12-28").used("a"));
        assertEquals(0, AiUsage.read("nonsense", "2026-12-28").plus("a", -1).used("a"));
        assertEquals(AiUsage.DEFAULT_LIMIT, AiUsage.limit(1_000_000)); assertEquals(20, AiUsage.limit(20));
    }

    /** A complete app: asks from a button, uses the answer or the error, and asks again by itself when an answer arrives. */
    private static final String APP = "var text='Ready';\n"
        + "function ask(id,args){return {type:'hardware.request',id:id,capability:'ai',operation:'ask',args:args};}\n"
        + "function dispatch(j){var e=JSON.parse(j),fx=[];\n"
        + "if(e.type==='action'&&e.action==='ask'){text='Asking';fx.push(ask('q',{prompt:'Hello'}));}\n"
        + "if(e.type==='action'&&e.action==='fields'){text='Asking';fx.push(ask('f',{prompt:'Hello',fields:{n:'number',t:'list'}}));}\n"
        + "if(e.type==='action'&&e.action==='records'){fx.push(ask('r',{prompt:'Hello',fields:{items:{name:'text',n:'number'}}}));}\n"
        + "if(e.type==='action'&&e.action==='wrong'){fx.push(ask('w',{question:'Hello'}));}\n"
        + "if(e.type==='action'&&e.action==='loop'){fx.push(ask('l',{prompt:'Hello'}));}\n"
        + "if(e.type==='action'&&e.action==='many'){for(var i=0;i<4;i++)fx.push(ask('n'+i,{prompt:'Hello'}));}\n"
        + "if(e.type==='hardware'&&e.capability==='ai'){\n"
        + " if(e.event==='answer'&&e.id==='l'){fx.push(ask('m',{prompt:'Again'}));text='Again';}\n"
        + " else if(e.event==='answer'&&e.id==='r')text=e.data.fields.items.map(function(x){return x.name+' '+x.n*2;}).join();\n"
        + " else if(e.event==='answer')text=e.data.text||('n='+e.data.fields.n+' t='+e.data.fields.t[0]);\n"
        + " else text=e.data.code;}\n"
        + "function b(a){return {type:'button',label:a,action:a};}\n"
        + "return JSON.stringify({ui:{type:'column',children:[{type:'text',text:text},b('ask'),b('fields'),b('wrong'),b('loop'),b('many'),b('records')]},effects:fx});}";

    private static ChecksReport.Entry run(String action, String expected) {
        ScriptEngine engine = new ScriptEngine(); engine.load(APP);
        AppTestSuite suite = AppTestSuite.parse(json("{'t':[{'name':'t','steps':[{'type':'action','action':'" + action + "'}],'expect':['" + expected + "']}]}").get("t").toString());
        AppTestSuite.Run run = new AppTestSuite.Run(suite.tests.get(0));
        JsonObject event = AppTestSuite.Run.initEvent(null);
        for (int i = 0; event != null && i < 50; i++) event = run.next(UiPacket.parse(engine.dispatch(event.toString())));
        return run.entry();
    }

    @Test public void checksAnswerQuestionsLikeTheHost() {
        for (String[] test : new String[][]{{"ask", SimulatedAi.TEXT}, {"fields", "n=42 t=" + SimulatedAi.LIST_ITEM}, {"wrong", "invalid_request"}, {"loop", SimulatedAi.TEXT}, {"many", "busy"}, {"records", SimulatedAi.LIST_ITEM + " 84"}}) {
            ChecksReport.Entry entry = run(test[0], test[1]);
            assertTrue(test[0] + ": " + entry.detail, entry.passed);
        }
    }
}
