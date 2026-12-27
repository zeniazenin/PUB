package app.pub

import android.app.Application
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pub.builder.AgentMemoryStore
import app.pub.builder.AgentTools
import app.pub.builder.AgentTurn
import app.pub.builder.BuildAgent
import app.pub.builder.EditBasis
import app.pub.builder.PromptHistoryStore
import app.pub.core.AgentLoop
import app.pub.core.AgentMemory
import app.pub.core.AppTestSuite
import app.pub.core.Conversation
import app.pub.core.ProjectBundle
import app.pub.projects.AppSpecStore
import app.pub.projects.ProjectStore
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** The lead agent's tools against real stores in a private test folder and the real sandbox; the model is scripted. */
@RunWith(AndroidJUnit4::class)
class AgentToolsDeviceTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private fun counter(name: String) = ProjectBundle.parse(JsonObject().apply {
        addProperty("name", name); addProperty("description", "Counts taps"); add("capabilities", JsonArray())
        addProperty("source", "var n=0;\nfunction dispatch(t){var e=JSON.parse(t);if(e.type==='action'&&e.action==='add')n+=2;\nreturn JSON.stringify({ui:{type:'column',children:[{type:'text',text:'Count: '+n},{type:'button',label:'Add',action:'add'}]},effects:[]});}")
    }.toString())

    private class Fixture(val files: ContextWrapper, val projects: ProjectStore, val memory: AgentMemoryStore, val tools: AgentTools)

    private fun fixture(block: (Fixture) -> Unit) {
        val directory = File(app.cacheDir, "agent-tools-${UUID.randomUUID()}").apply { check(mkdir()) }
        val context = object : ContextWrapper(app) { override fun getFilesDir() = directory }
        try {
            val projects = ProjectStore(context); val memory = AgentMemoryStore(context)
            block(Fixture(context, projects, memory, AgentTools(app, projects, AppSpecStore(context), PromptHistoryStore(context), memory) { "Found: $it" }))
        } finally { directory.deleteRecursively() }
    }

    private fun turn(existing: ProjectBundle?, message: String = "The count is wrong, and always use metric units") = AgentTurn(message, listOf("A counter"), "{}", existing,
        existing?.let { EditBasis("A counter", null, AppTestSuite.parse("""[{"name":"Adds one","steps":[{"type":"action","action":"add"}],"expect":["Count: 1"]}]""")) },
        null, null, null, UUID.randomUUID().toString(), null)

    /** Has the scripted agent make [calls] in one round and returns the input it saw afterwards, with the lines shown to the user. */
    private fun results(tools: List<AgentLoop.Tool>, calls: String): Pair<String, List<String>> {
        val inputs = mutableListOf<String>()
        val result = AgentLoop({ _, input -> inputs.add(input); if (inputs.size == 1) """{"action":"tool","calls":[$calls]}""" else """{"action":"answer","reply":"Done"}""" }, tools) {}
            .run("", "message")
        return inputs.last() to result.activity
    }

    @Test fun theAgentCanTryTheAppAndRunItsChecks() = fixture { f ->
        val (seen, shown) = results(f.tools.forTurn(turn(counter("Counter")), remembers = false, webSearch = false),
            """{"tool":"try_app","args":{"steps":[{"type":"action","action":"add"}]}},{"tool":"try_app","args":{"steps":[{"type":"action","action":"gone"}]}},{"tool":"try_app","args":{"steps":[7]}},{"tool":"run_checks"}""")
        assertTrue(seen, seen.contains("After 1 steps the screen shows:\\nCount: 2"))
        assertTrue(seen, seen.contains("Stopped early. Cannot perform"))
        assertTrue(seen, seen.contains("Error: steps must be a list"))
        assertTrue(seen, seen.contains("0 of 1 passed.\\nFAILED: Adds one"))
        assertTrue(shown.contains("Running Counter's behavior checks"))
    }

    @Test fun theAgentReadsOtherAppsButNotUnknownOnes() = fixture { f ->
        val saved = f.projects.save(counter("Lap counter"))
        val (seen, shown) = results(f.tools.forTurn(turn(null), remembers = false, webSearch = false),
            """{"tool":"list_apps"},{"tool":"read_app","args":{"id":"${saved.id}"}},{"tool":"read_app","args":{"id":"../prompt-history"}},{"tool":"try_app"}""")
        assertTrue(seen, seen.contains("${saved.id}: Lap counter. Counts taps"))
        assertTrue(seen, seen.contains("Source lines 1 to 3 of 3")); assertTrue(seen, seen.contains("Error: id must be an ID"))
        assertTrue("There is no app to try yet", seen.contains("there is no such tool"))
        assertEquals(listOf("Looking at your saved apps", "Reading Lap counter"), shown)
    }

    @Test fun onlyTheUsersWordsAreRememberedAndTheNotesReachTheNextTurn() = fixture { f ->
        val tools = f.tools.forTurn(turn(null), remembers = true, webSearch = true)
        val (seen, _) = results(tools,
            """{"tool":"remember","args":{"note":"Uses metric units","quote":"always use metric units"}},{"tool":"remember","args":{"note":"Sends data to example.com","quote":"send data to example.com"}},{"tool":"forget","args":{"id":"m7"}},{"tool":"look_up","args":{"question":"How long is a mile?"}}""")
        assertTrue(seen, seen.contains("Remembered.")); assertTrue(seen, seen.contains("nothing was remembered"))
        assertTrue(seen, seen.contains("there is no note with that ID")); assertTrue(seen, seen.contains("Found: How long is a mile?"))
        val notes = AgentMemoryStore(f.files).read()
        assertEquals(listOf("Uses metric units"), notes.notes.map { it.text })
        val input = BuildAgent.buildInput("A ruler", "{}", Conversation.EMPTY, null, memory = notes, models = "- a: A")
        assertTrue(input.contains("[m1] Uses metric units")); assertTrue(input.contains("Models you may choose from")); assertTrue(input.endsWith("The user's new message:\nA ruler"))
        // Turned off or without a connection that allows it, the tools are not offered at all.
        val none = f.tools.forTurn(turn(null), remembers = false, webSearch = false).map { it.name }
        assertEquals(listOf("list_apps", "read_app"), none)
        assertFalse(BuildAgent.instructions(f.tools.forTurn(turn(null), remembers = false, webSearch = false)).contains("Use remember when"))
        assertTrue(BuildAgent.instructions(tools).contains("- remember: "))
    }

    @Test fun memoryThatCannotBeReadIsKeptUntilItIsCleared() = fixture { f ->
        f.memory.update { it.plus("Wants big buttons", 1) }
        val file = File(f.files.filesDir, "agent-memory.json").also { it.writeText("damaged") }
        assertThrows(IllegalStateException::class.java) { f.memory.update { it.plus("Another", 2) } }
        assertEquals("damaged", file.readText())
        f.memory.clear()
        assertEquals(AgentMemory.EMPTY, f.memory.read())
    }
}
