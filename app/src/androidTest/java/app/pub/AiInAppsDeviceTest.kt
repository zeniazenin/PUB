package app.pub

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pub.ai.AiBackend
import app.pub.ai.AppAi
import app.pub.auth.AiException
import app.pub.auth.ChatGptAuth
import app.pub.core.AiContract
import app.pub.core.AiUsage
import app.pub.core.PermissionPolicy.Rule
import app.pub.core.ProjectBundle
import app.pub.hardware.ProjectMedia
import app.pub.projects.ProjectStore
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule as TestRule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * App code using AI (docs/ai-in-apps.md) through the real screen, isolated runtime and broker, with an expense app that
 * sorts its entries and a photo app that names what it sees. Neither has a control for asking AI anything. The answers are fake, except in the live tests, which use the connected account's plan and run only with
 * -e pubLiveAi true.
 */
@RunWith(AndroidJUnit4::class)
class AiInAppsDeviceTest {
    @get:TestRule val rule = createAndroidComposeRule<MainActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()
    private val permissions get() = context.getSharedPreferences("permissions", Context.MODE_PRIVATE)
    private val aiPrefs get() = context.getSharedPreferences(AppAi.PREFS, Context.MODE_PRIVATE)
    private val created = mutableListOf<String>()
    private var usage: String? = null
    private var limit: Int? = null
    private var blocked = false
    private val live get() = InstrumentationRegistry.getArguments().getString("pubLiveAi") == "true"

    private class Asked(val request: AiContract.Request, val instructions: String, val jpeg: ByteArray?)
    private val asked = CopyOnWriteArrayList<Asked>()
    /** What the fake answers next; may block or throw. */
    @Volatile private var answer: () -> String = { "{\"category\":\"Food\",\"amount\":14.5}" }

    @Before fun fakeChatGpt() {
        usage = aiPrefs.getString("usage", null)
        limit = if (aiPrefs.contains("daily_limit")) aiPrefs.getInt("daily_limit", 0) else null
        blocked = permissions.getBoolean("ai.blocked", false)
        permissions.edit().putBoolean("ai.blocked", false).commit()
        AppAi.testBackend = AiBackend { request, instructions, jpeg, _ -> asked += Asked(request, instructions, jpeg); answer() }
    }
    /** The user's own counts, limit and block are put back, and the test's apps removed. */
    @After fun restore() {
        AppAi.testBackend = null
        rule.runOnUiThread { model().closeProject() }
        created.forEach { id ->
            runCatching { ProjectStore(context).delete(id) }; runCatching { ProjectMedia(context).delete(id) }
            context.deleteSharedPreferences("project.$id")
            permissions.edit().remove("$id.ai").commit()
        }
        permissions.edit().putBoolean("ai.blocked", blocked).commit()
        aiPrefs.edit().apply {
            if (usage == null) remove("usage") else putString("usage", usage)
            limit.let { if (it == null) remove("daily_limit") else putInt("daily_limit", it) }
        }.commit()
    }

    private fun model() = ViewModelProvider(rule.activity)[HostModel::class.java]
    private fun bundle(name: String, source: String, vararg capabilities: String) = ProjectBundle.parse(JsonObject().apply {
        addProperty("name", name); addProperty("description", "Device test fixture"); addProperty("source", source)
        add("capabilities", JsonArray().apply { capabilities.forEach { add(it) } })
    }.toString())
    /** Saves a test app and waits until the launcher lists it: only listed apps open. */
    private fun save(bundle: ProjectBundle) = ProjectStore(context).save(bundle).also { saved ->
        created += saved.id
        rule.runOnUiThread { model().refreshProjects() }
        rule.waitUntil(15_000) { model().projects.any { it.id == saved.id } }
    }
    private fun open(bundle: ProjectBundle): String {
        val saved = save(bundle)
        rule.runOnUiThread { model().openProject(saved) }
        rule.waitUntil(15_000) { model().ui != null }
        return saved.id
    }
    private fun shown(text: String, millis: Long = 10_000) = rule.waitUntil(millis) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    /**
     * Saved entries without a category are sorted by the app's own code: when it opens, one after the other, and when one is
     * added. The totals are plain arithmetic on the fields. Stress sends more than PUB allows at once; Loop asks again on
     * every result or error.
     */
    private val expenses = """
        var list=[],draft='',note='',n=0,open={},loop=0,looping=false;
        function ask(i){var id='e'+(++n);open[id]=i;list[i].s='wait';return {type:'hardware.request',id:id,capability:'ai',operation:'ask',args:{prompt:list[i].t,instructions:'Sort this expense. category is exactly one of Food, Travel, Other. amount is the number of euros.',fields:{category:'text',amount:'number'}}};}
        function pending(){for(var i=0;i<list.length;i++)if(!list[i].c&&list[i].s!=='wait')return i;return -1;}
        function plain(id){return {type:'hardware.request',id:id,capability:'ai',operation:'ask',args:{prompt:'x'}};}
        function dispatch(t){var e=JSON.parse(t),fx=[],i;
        if(e.type==='init'){list=(e.storage.list||[]).map(function(x){return {t:x};});i=pending();if(i>=0)fx.push(ask(i));}
        if(e.type==='input')draft=e.value;
        if(e.type==='action'&&e.action==='add'&&draft){list.push({t:draft});draft='';note='';i=pending();fx.push(ask(i));}
        if(e.type==='action'&&e.action==='stress'){note='';for(i=0;i<4;i++)fx.push(plain('s'+i));}
        if(e.type==='action'&&e.action==='loop'){note='';loop=0;looping=true;fx.push(plain('l'));}
        if(e.type==='hardware'&&e.capability==='ai'){
          if(e.id in open){var x=list[open[e.id]];delete open[e.id];x.s='';
            if(e.event==='answer'){var f=e.data.fields;x.c=['Food','Travel','Other'].indexOf(f.category)<0?'Other':f.category;x.a=f.amount||0;i=pending();if(i>=0)fx.push(ask(i));}
            else note='Unsorted: '+(e.data.code||e.event);}
          else if(looping){loop++;if(e.data.code==='too_many_requests'){looping=false;note='Stopped after '+loop;}else fx.push(plain('l'+loop));}
          else note+=' '+e.id+':'+(e.data.code||e.event);}
        if(e.type==='hardwareStopped'&&Object.keys(open).length){for(var k in open)list[open[k]].s='';open={};note='Stopped';}
        var sum={};list.forEach(function(x){if(x.c)sum[x.c]=(sum[x.c]||0)+x.a;});
        var c=list.map(function(x){return {type:'text',text:x.t+' > '+(x.c||(x.s==='wait'?'Sorting':'Unsorted'))};});
        Object.keys(sum).forEach(function(k){c.push({type:'text',text:'Total '+k+' '+sum[k]});});
        if(note)c.push({type:'text',text:'Note:'+note});
        c.push({type:'input',label:'Expense',action:'q',value:draft});c.push({type:'button',label:'Add',action:'add'});c.push({type:'button',label:'Stress',action:'stress',style:'text'});c.push({type:'button',label:'Loop',action:'loop',style:'text'});
        return JSON.stringify({ui:{type:'column',children:c},effects:fx});}
    """.trimIndent()

    /** Turns one line of text into records, and works with their columns: counts pieces and groups by section in code. */
    private val shopping = """
        var items=[],draft='',out='Ready';
        function dispatch(t){var e=JSON.parse(t),fx=[];
        if(e.type==='input')draft=e.value;
        if(e.type==='action'&&e.action==='add'){out='Sorting';fx.push({type:'hardware.request',id:'a',capability:'ai',operation:'ask',args:{prompt:draft,instructions:'Split this shopping note into its items. pieces is how many pieces. section is exactly one of Dairy, Produce, Bakery, Other.',fields:{items:{name:'text',pieces:'number',section:'text'}}}});draft='';}
        if(e.type==='hardware'&&e.capability==='ai'){if(e.event==='answer'){items=e.data.fields.items||[];var n=0;items.forEach(function(x){n+=x.pieces||0;});out='Pieces '+n;}else out='Problem '+(e.data.code||e.event);}
        var c=[{type:'text',text:out}];['Dairy','Produce','Bakery','Other'].forEach(function(s){items.forEach(function(x){if(x.section===s)c.push({type:'text',text:s+': '+x.name});});});
        c.push({type:'input',label:'Need',action:'q',value:draft});c.push({type:'button',label:'Add',action:'add'});
        return JSON.stringify({ui:{type:'column',children:c},effects:fx});}
    """.trimIndent()

    /** Names its photo by itself. The photo is there at the start, because a test cannot press the camera's shutter. */
    private val photo = """
        var asset='',out='Ready';
        function dispatch(t){var e=JSON.parse(t),fx=[];
        if(e.type==='init'&&e.storage.asset){asset=e.storage.asset;out='Looking';fx.push({type:'hardware.request',id:'p',capability:'ai',operation:'ask',args:{prompt:'What is in this photo?',photo:asset,instructions:'shape is one word naming the shape, color is one word, sides is how many sides it has.',fields:{shape:'text',color:'text',sides:'number'}}});}
        if(e.type==='hardware'&&e.capability==='ai'){var f=e.data.fields;out=e.event==='answer'?'Shape '+f.shape+', color '+f.color+', twice the sides '+f.sides*2:'Problem '+(e.data.code||e.event);}
        return JSON.stringify({ui:{type:'column',children:[{type:'text',text:out}].concat(asset?[{type:'image',asset:asset,description:'Photo'}]:[])},effects:fx});}
    """.trimIndent()

    private fun redTriangle(id: String): String {
        val asset = "${UUID.randomUUID()}.jpg"
        val bitmap = Bitmap.createBitmap(2400, 1800, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(Color.WHITE)
            drawPath(android.graphics.Path().apply { moveTo(1200f, 200f); lineTo(2000f, 1600f); lineTo(400f, 1600f); close() }, Paint().apply { color = Color.RED; isAntiAlias = true })
        }
        File(ProjectMedia(context).directory(id), asset).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        bitmap.recycle()
        return asset
    }
    /** Opens a saved app that finds [data] in its storage. */
    private fun openWith(bundle: ProjectBundle, data: (String) -> String): String {
        val saved = save(bundle)
        context.getSharedPreferences("project.${saved.id}", Context.MODE_PRIVATE).edit().putString("data", data(saved.id)).commit()
        rule.runOnUiThread { model().openProject(saved) }
        rule.waitUntil(15_000) { model().ui != null }
        return saved.id
    }
    private fun expenseApp(vararg capabilities: String = arrayOf("ai", "storage.project")) = bundle("Expense test", expenses, *capabilities)
    private fun openPhotoApp() = openWith(bundle("Photo test", photo, "ai", "camera", "storage.project")) { "{\"asset\":\"${redTriangle(it)}\"}" }
    private fun add(text: String) { rule.onNode(hasSetTextAction()).performScrollTo().performTextInput(text); shown(text); tap("Add") }
    private fun allow() { shown("to use AI?"); rule.onNodeWithText("Allow this session").performClick() }

    @Test fun anAppSortsItsEntriesByItselfWhenItOpens() {
        val answers = java.util.concurrent.ConcurrentLinkedQueue(listOf("{\"category\":\"Food\",\"amount\":14.5}", "{\"category\":\"Food\",\"amount\":\"3\"}", "{\"category\":\"Nonsense\",\"amount\":null}"))
        answer = { answers.poll()!! }
        val id = openWith(expenseApp()) { "{\"list\":[\"lunch 14.50\",\"coffee 3\",\"mystery\"]}" }
        shown("Allow Expense test to use AI?"); assertTrue("Nothing is sent before consent", asked.isEmpty())
        rule.onNodeWithText("Always allow while open").performClick()
        // No tap in the app: one permission, then its code works through the list and calculates with the fields.
        shown("lunch 14.50 > Food"); shown("coffee 3 > Food"); shown("mystery > Other"); shown("Total Food 17.5"); shown("3 of 50 AI requests today")
        assertEquals(listOf("lunch 14.50", "coffee 3", "mystery"), asked.map { it.request.messages.single().text })
        assertTrue(asked[0].instructions.contains("exactly one of Food")); assertNull(asked[0].jpeg)
        rule.runOnUiThread { assertEquals(Rule.ALLOW, model().hardwareRule(id, "ai")) }
    }

    @Test fun anEntryIsSortedWhenItIsAdded() {
        open(expenseApp()); add("lunch 14.50"); allow(); shown("lunch 14.50 > Food"); shown("Total Food 14.5")
        add("dinner"); shown("dinner > Food"); shown("Total Food 29"); assertEquals(2, asked.size)
    }

    @Test fun consentHoldsWhilePubIsAwayAndRequestsAreBounded() {
        answer = { throw AiException("offline", "No connection", false) }
        open(expenseApp()); tap("Loop"); allow()
        // The tapped request and ten more: failed tries are not counted for the day, so only this limit stops the loop.
        shown("Stopped after ${AiContract.MAX_UNATTENDED + 2}") /* the refusal counts in the app */; assertEquals(AiContract.MAX_UNATTENDED + 1, asked.size); shown("0 of 50 AI requests today")
        rule.runOnUiThread { model().setVisible(false) }; rule.runOnUiThread { model().setVisible(true) }
        answer = { "Text" }
        tap("Stress"); shown("s3:busy"); shown("s0:answer"); shown("s2:answer")
        rule.onNodeWithText("Expense test", substring = true).assertExists()
        assertTrue("No second dialog", rule.onAllNodesWithText("to use AI?", substring = true).fetchSemanticsNodes().isEmpty())
    }

    @Test fun refusalLimitAndFailuresReachTheApp() {
        val id = openWith(expenseApp()) { "{\"list\":[\"lunch\"]}" }
        shown("to use AI?"); rule.onNodeWithText("Not now").performClick(); shown("Unsorted: denied"); assertTrue(asked.isEmpty())
        aiPrefs.edit().putInt("daily_limit", 20).commit()
        answer = { throw AiException("usage_limit", "Limit", false) }
        // A tap brings the question back; the app keeps the entry whatever happens.
        add("taxi"); allow(); shown("Unsorted: usage_limit"); shown("ChatGPT usage limit reached"); shown("0 of 20 AI requests today"); rule.onNodeWithText("Manage usage").assertExists()
        aiPrefs.edit().putString("usage", AiUsage.read(null, java.time.LocalDate.now().toString()).plus(id, 20).toJson()).commit()
        add("bus"); shown("Unsorted: limit_reached"); shown("bus > Unsorted"); assertEquals(1, asked.size)
    }

    @Test fun cancellingAndStoppingEndARequest() {
        val release = CountDownLatch(1)
        answer = { release.await(20, TimeUnit.SECONDS); "{\"category\":\"Travel\",\"amount\":1}" }
        try {
            open(expenseApp())
            add("slow"); allow()
            shown("AI is working"); rule.onNodeWithTag("ai-cancel").performClick(); shown("Unsorted: cancelled")
            add("slower"); shown("AI is working")
            rule.runOnUiThread { model().stopAi() }
            shown("Note:Stopped"); assertFalse(model().aiAsking)
            release.countDown(); Thread.sleep(500)
            assertTrue("Late results are dropped", rule.onAllNodesWithText("Travel", substring = true).fetchSemanticsNodes().isEmpty())
        } finally { release.countDown() }
    }

    @Test fun oneAnswerCanHoldManyRecords() {
        answer = { "{\"items\":[{\"name\":\"Rolls\",\"pieces\":6,\"section\":\"Bakery\"},{\"name\":\"Yogurt\",\"pieces\":\"2\",\"section\":\"Dairy\"},{\"name\":\"Apples\",\"section\":\"Produce\"}]}" }
        open(bundle("Shopping test", shopping, "ai")); add("rolls, yogurt and apples"); allow()
        shown("Pieces 8"); shown("Dairy: Yogurt"); shown("Produce: Apples"); shown("Bakery: Rolls")
    }

    @Test fun aBlockedAppNeverAsks() {
        permissions.edit().putBoolean("ai.blocked", true).commit()
        open(expenseApp()); add("lunch"); shown("Unsorted: blocked"); assertTrue(asked.isEmpty())
    }

    @Test fun anAppThatDidNotDeclareItNeverAsks() {
        open(expenseApp("storage.project")); add("lunch"); shown("Unsorted: blocked"); assertTrue(asked.isEmpty())
    }

    @Test fun aPhotoIsSentAsASmallCopyAndTypedFieldsComeBack() {
        answer = { "{\"shape\":\"triangle\",\"color\":\"red\",\"sides\":3}" }
        openPhotoApp(); allow()
        shown("Shape triangle, color red, twice the sides 6")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(asked.single().jpeg!!, 0, asked.single().jpeg!!.size, bounds)
        assertTrue("${bounds.outWidth}x${bounds.outHeight}", bounds.outWidth in 600..1600 && bounds.outHeight in 450..1600)
    }

    @Test fun settingsShowTheLimitAndNoDefaultForAllApps() {
        val id = save(expenseApp()).id
        rule.runOnUiThread { assertThrows(IllegalArgumentException::class.java) { model().changeHardwareDefault("ai", Rule.ALLOW) } }
        rule.onNodeWithTag("settings").performClick()
        rule.onNodeWithTag("capability-picker").performScrollTo().performClick()
        rule.onNodeWithText("AI (ChatGPT)").performScrollTo().performClick()
        rule.onNodeWithTag("ai-limit-100").performScrollTo().performClick()
        assertEquals(100, AppAi(context).limit); rule.onNodeWithText("Default access").assertDoesNotExist()
        assertNotNull(id)
    }

    // Live: the user's own account and plan, 4 requests.
    private fun useChatGpt() {
        assumeTrue("Live questions run only with -e pubLiveAi true", live)
        assertNotNull("Connect ChatGPT in PUB first", ChatGptAuth.shared(context).accountLabel())
        AppAi.testBackend = null
    }
    private fun record(line: String) = File(context.cacheDir, "live-ai.txt").appendText(line + "\n")

    @Test fun liveAnAppSortsTwoEntriesByItself() {
        useChatGpt()
        val started = System.currentTimeMillis()
        openWith(expenseApp()) { "{\"list\":[\"Lunch with Ana, fourteen fifty\",\"Night train to Vienna 89 euro\"]}" }; allow()
        rule.waitUntil(180_000) { model().ui.toString().let { "Total Travel" in it || "Note:" in it } }
        record("expenses: ${(System.currentTimeMillis() - started) / 1000} s ${model().ui}")
        shown("Total Food 14.5"); shown("Total Travel 89")
    }

    @Test fun liveOneLineBecomesRecords() {
        useChatGpt()
        val started = System.currentTimeMillis()
        open(bundle("Shopping test", shopping, "ai")); add("half a dozen bread rolls, two yogurts and four apples"); allow()
        rule.waitUntil(120_000) { model().ui.toString().let { "Pieces" in it || "Problem" in it } }
        record("records: ${(System.currentTimeMillis() - started) / 1000} s ${model().ui}")
        shown("Pieces 12"); shown("Dairy: "); shown("Produce: "); shown("Bakery: ")
    }

    @Test fun livePhotoIsIdentifiedInTypedFields() {
        useChatGpt()
        val started = System.currentTimeMillis()
        openPhotoApp(); allow()
        rule.waitUntil(120_000) { model().ui.toString().let { "Shape" in it || "Problem" in it } }
        record("photo: ${(System.currentTimeMillis() - started) / 1000} s ${model().ui}")
        assertTrue(model().ui.toString(), Regex("Shape triangle, color red, twice the sides 6", RegexOption.IGNORE_CASE).containsMatchIn(model().ui.toString()))
    }
}
