package app.pub

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pub.auth.ChatGptAuth
import app.pub.builder.AgentMemoryStore
import app.pub.builder.AgentTools
import app.pub.builder.AgentTurn
import app.pub.builder.BuildAgent
import app.pub.builder.PromptHistoryStore
import app.pub.core.AgentDecision
import app.pub.core.AgentLoop
import app.pub.core.Conversation
import app.pub.core.ModelSelection
import app.pub.core.ProjectBundle
import app.pub.projects.AppSpecStore
import app.pub.projects.ProjectStore
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Live: PUB's real lead agent in its harness (docs/agent-harness.md) with the connected ChatGPT account, over three turns
 * and no build. Its library, history and memory are in a temporary folder, so the user's apps are neither read nor changed.
 * Every raw step is saved to cache/live-harness/report.json. Runs only with -e pubLiveHarness true; uses plan usage.
 */
@RunWith(AndroidJUnit4::class)
class LiveAgentHarnessTest {
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun app(name: String, description: String, source: String) = ProjectBundle.parse(JsonObject().apply {
        addProperty("name", name); addProperty("description", description); add("capabilities", JsonArray()); addProperty("source", source)
    }.toString())

    /** Lasting preferences said in passing are kept; details of the one app are not. Lead agent turns only, no build. */
    @Test fun lastingPreferencesAreKeptAndDetailsOfOneAppAreNot() {
        assumeTrue("Live harness runs only with -e pubLiveHarness true", InstrumentationRegistry.getArguments().getString("pubLiveHarness") == "true")
        val auth = ChatGptAuth.shared(context); auth.prepare(); assertNotNull("Connect ChatGPT in PUB first", auth.accountLabel())
        val preferred = context.getSharedPreferences("builder.preferences", Context.MODE_PRIVATE).getString("preferred_model", null)
        val model = ModelSelection.choose(auth.models().map { ModelSelection.Model(it.id, it.name) }, preferred)
        val cases = listOf(
            "Make a bill splitter. I enter the bill, choose a tip and how many people, and see what each person pays. By the way, I always pay in euros." to "euro",
            "A quiz about capital cities, please. I'm colour-blind, so never tell me something with red and green alone." to "red",
            "Make a countdown to my trip on 14 March, with a blue background and a big number." to null)
        val seen = mutableListOf<String>()
        cases.forEach { (message, kept) ->
            val directory = File(context.cacheDir, "live-memory-${UUID.randomUUID()}").apply { check(mkdir()) }
            try {
                val files = object : ContextWrapper(context) { override fun getFilesDir() = directory }
                val memory = AgentMemoryStore(files)
                val offered = AgentTools(context, ProjectStore(files), AppSpecStore(files), PromptHistoryStore(files), memory) { "Web search is off in this test." }
                    .forTurn(AgentTurn(message, emptyList(), "{}", null, null, null, null, null, UUID.randomUUID().toString(), null), remembers = true, webSearch = false)
                val result = AgentLoop({ instructions, input -> auth.generate(model, instructions, input) }, offered) {}
                    .run(BuildAgent.instructions(offered), BuildAgent.buildInput(message, "{}", Conversation.EMPTY, null, memory = memory.read()))
                val notes = memory.read().toPromptText()
                val right = if (kept == null) notes.isEmpty() else notes.contains(kept, ignoreCase = true)
                seen += "${if (right) "ok" else "WRONG"} | ${result.decision.action} | $message -> ${notes.ifEmpty { "(no note)" }}"
            } finally { directory.deleteRecursively() }
        }
        File(context.cacheDir, "live-memory.txt").writeText(seen.joinToString("\n"))
        assertTrue(seen.joinToString("\n"), seen.none { it.startsWith("WRONG") })
    }

    @Test fun theLeadAgentUsesItsToolsMemoryAndModels() {
        assumeTrue("Live harness runs only with -e pubLiveHarness true", InstrumentationRegistry.getArguments().getString("pubLiveHarness") == "true")
        val auth = ChatGptAuth.shared(context); auth.prepare(); assertNotNull("Connect ChatGPT in PUB first", auth.accountLabel())
        val models = auth.models()
        val preferred = context.getSharedPreferences("builder.preferences", Context.MODE_PRIVATE).getString("preferred_model", null)
        val model = ModelSelection.choose(models.map { ModelSelection.Model(it.id, it.name) }, preferred)
        val catalog = models.joinToString("\n") { "- ${it.id}: ${it.name}" + if (it.id == model) " (the default)" else "" }
        val out = File(context.cacheDir, "live-harness").apply { deleteRecursively(); mkdirs() }
        val directory = File(context.cacheDir, "live-harness-files-${UUID.randomUUID()}").apply { check(mkdir()) }
        val files = object : ContextWrapper(context) { override fun getFilesDir() = directory }
        val turns = JsonArray()
        try {
            lateinit var device: String
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { device = ViewModelProvider(it)[HostModel::class.java].generationContext() }
                val memory = AgentMemoryStore(files); val projects = ProjectStore(files)
                val tools = AgentTools(context, projects, AppSpecStore(files), PromptHistoryStore(files), memory) { "Web search is off in this test." }
                fun ask(message: String, existing: ProjectBundle?): Pair<AgentDecision, List<String>> {
                    val steps = JsonArray(); val started = System.currentTimeMillis()
                    val offered = tools.forTurn(AgentTurn(message, emptyList(), device, existing, null, null, null, null, UUID.randomUUID().toString(), null), remembers = true, webSearch = false)
                    val record = JsonObject().apply { addProperty("message", message); add("steps", steps) }
                    turns.add(record)
                    val result = AgentLoop({ instructions, input -> auth.generate(model, instructions, input).also { steps.add(it) } }, offered) {}
                        .run(BuildAgent.instructions(offered), BuildAgent.buildInput(message, device, Conversation.EMPTY, existing, memory = memory.read(), models = catalog))
                    record.addProperty("seconds", (System.currentTimeMillis() - started) / 1000)
                    record.add("activity", JsonArray().apply { result.activity.forEach { add(it) } })
                    record.addProperty("memoryAfter", memory.read().toPromptText())
                    return result.decision to result.activity
                }

                // The total is computed from a value one tap old, which the screen shows more readily than the code.
                val counter = app("Bill splitter", "Splits a bill", "var bill=0,shown=0;\nfunction dispatch(t){var e=JSON.parse(t);\nif(e.type==='input'&&e.action==='bill'){shown=bill/4;bill=Number(e.value)||0;}\nreturn JSON.stringify({ui:{type:'column',children:[{type:'input',label:'Bill',action:'bill',value:String(bill)},{type:'text',text:'Each of 4 pays: '+shown.toFixed(2)}]},effects:[]});}")
                val (fix, fixed) = ask("When I enter the bill, the amount each person pays is wrong. Please fix it.", counter)
                val (_, remembered) = ask("Build a running pace app. By the way, I always want metric units in all my apps.", null)
                projects.save(app("Coffee ratio", "Water for a dose of coffee at 1:16", "function dispatch(t){return JSON.stringify({ui:{type:'column',children:[{type:'text',text:'Ratio 1:16'}]},effects:[]});}"))
                val (tea, read) = ask("Make a tea app that works like my coffee app, for a water temperature and distance to the kettle I walk each day.", null)

                assertTrue("Reproduced the problem first: $fixed", fixed.any { it.startsWith("Trying") }); assertTrue(fix.builds())
                assertTrue("Remembered the preference: $remembered", remembered.any { it.startsWith("Remembering") })
                assertTrue(memory.read().toPromptText().contains("metric", ignoreCase = true))
                assertTrue("Read the app the user named: $read", read.contains("Reading Coffee ratio")); assertTrue(tea.action != AgentDecision.ANSWER)
            }
        } finally {
            File(out, "report.json").writeText(GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(JsonObject().apply {
                addProperty("model", model); addProperty("catalog", catalog); add("turns", turns)
            }))
            directory.deleteRecursively()
        }
    }
}
