package app.pub

import android.app.Application
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pub.builder.BuildAgent
import app.pub.builder.BuildEnvironment
import app.pub.builder.BuilderBackend
import app.pub.builder.BuilderController
import app.pub.builder.BuilderControllers
import app.pub.builder.GeneratedApp
import app.pub.builder.Generator
import app.pub.builder.PromptHistoryStore
import app.pub.builder.Researcher
import app.pub.builder.UiPlanner
import app.pub.core.AgentDecision
import app.pub.core.AskGuide
import app.pub.core.AskSurface
import app.pub.core.BuildReplies
import app.pub.core.BuildReport
import app.pub.core.Conversation
import app.pub.core.ProjectBundle
import app.pub.core.ResearchBrief
import app.pub.core.UiPlan
import app.pub.core.VisualReviewDecision
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The builder's turns with a fake lead agent and offline fixtures: a question is answered and a clarifying question is
 * asked without building anything, a build that changes nothing says so, PUB's reply carries the builder's report and
 * the limits the lead agent found, and the conversation is the memory every later turn receives.
 */
@RunWith(AndroidJUnit4::class)
class BuildAgentFlowTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun main(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
    private fun waitFor(label: String, timeout: Long = 20000, check: () -> Boolean) {
        val end = System.currentTimeMillis() + timeout
        while (System.currentTimeMillis() < end) { var done = false; main { done = check() }; if (done) return; Thread.sleep(50) }
        fail(label)
    }

    private class Backend : BuilderBackend {
        override val initialModel = "fixture-model"
        /** The lead agent's answer per message; a message without one builds as if there were no lead agent. */
        val decisions = ConcurrentHashMap<String, String>()
        /** Each message the lead agent was asked about, with the conversation it was given. */
        val decided = CopyOnWriteArrayList<Pair<String, String>>()
        val researched = CopyOnWriteArrayList<String>()
        val planned = CopyOnWriteArrayList<String>()
        val built = CopyOnWriteArrayList<String>()
        @Volatile var unreadable = false
        @Volatile var returnExisting = false
        @Volatile var report: BuildReport? = null
        override fun decide(model: String, request: String, conversation: Conversation, existing: ProjectBundle?): AgentDecision? {
            decided.add(request to conversation.toPromptText(4000))
            if (unreadable) throw IllegalArgumentException("Fixture decision could not be read")
            return decisions[request]?.let { AgentDecision.parseModelOutput(it) }
        }
        override fun research(model: String, request: String, existing: ProjectBundle?): ResearchBrief? { researched.add(request); return null }
        override fun plan(model: String, request: String, existing: ProjectBundle?, brief: ResearchBrief?, stored: UiPlan?): UiPlan? { planned.add(request); return null }
        override fun generate(model: String, request: String, context: String, existing: ProjectBundle?): ProjectBundle {
            built.add(request)
            return if (returnExisting && existing != null) existing else bundle("Agent fixture ${built.size}")
        }
        override fun generateApp(model: String, request: String, context: String, existing: ProjectBundle?) =
            GeneratedApp(generate(model, request, context, existing), null, report)
        override fun assess(model: String, request: String, bundle: ProjectBundle, png: ByteArray) =
            VisualReviewDecision.parse("""{"status":"pass","summary":"Readable","issues":[]}""")
    }

    private companion object {
        const val QUESTION = "Can it mine bitcoin?"
        const val ANSWER = """{"action":"answer","reply":"No. A PUB app gets 150 ms for each tap and never runs in the background, so it cannot mine. It can track a price you type in.","requirements":[{"text":"Mine bitcoin","verdict":"impossible","note":"150 ms per event and no background work"}]}"""
        const val VAGUE = "A bird app"
        const val ASK = """{"action":"ask","reply":"Should it keep a journal of the birds you hear, or play recorded calls?","requirements":[]}"""
        /** The same question with a form to answer it by tapping (docs/ask-forms.md). */
        val ASK_FORM = """{"action":"ask","reply":"Should it keep a journal of the birds you hear, or play recorded calls?","requirements":[],"form":${AskGuide.EXAMPLE}}"""
        const val LISTEN = "A bird journal that listens with the microphone"
        const val PARTIAL = """{"action":"build","reply":"I'll build a journal with a Listen button.","requirements":[{"text":"Listen with the microphone","verdict":"partial","note":"Shows the call's frequency and level; it cannot name the bird"}],"research":false,"planUi":false,"directive":"A bird journal with a Listen button that shows live loudness."}"""
        const val RENAME = "Call the button Hear"
        const val SMALL = """{"action":"build","reply":"","requirements":[{"text":"Call the button Hear","verdict":"full","note":""}],"research":false,"planUi":false,"directive":"Rename the Listen button to Hear."}"""
        fun bundle(name: String) = ProjectBundle.parse(JsonObject().apply {
            addProperty("name", name); addProperty("description", "Lead agent fixture")
            add("capabilities", JsonArray())
            addProperty("source", "function dispatch(e){return JSON.stringify({ui:{type:'column',children:[{type:'text',text:'$name'}]},effects:[]});}")
        }.toString())
    }

    /** Sends [message] and waits for the turn to end: in a reply, or in a draft whose visual review these tests skip. */
    private fun send(controller: BuilderController, message: String) {
        main { controller.prompt = message; controller.generate("{}") }
        settle(controller)
    }
    private fun settle(controller: BuilderController) {
        waitFor("Turn did not finish") { controller.busy == null }
        main { if (controller.capturePending != null) controller.captureFailed("Not captured in this test") }
    }

    private fun withController(block: (BuilderController, Backend, PromptHistoryStore) -> Unit) {
        val directory = File(app.cacheDir, "agent-flow-${UUID.randomUUID()}").apply { check(mkdir()) }
        val context = object : ContextWrapper(app) { override fun getFilesDir() = directory }
        val backend = Backend()
        lateinit var controller: BuilderController
        var previous: BuilderController? = null
        main { controller = BuilderController(app, backend, context, false); previous = BuilderControllers.replaceForTest(controller) }
        try { block(controller, backend, PromptHistoryStore(context)) }
        finally { main { controller.close(); BuilderControllers.replaceForTest(previous) }; directory.deleteRecursively() }
    }

    @Test fun aQuestionIsAnsweredWithoutBuildingAndCanBeBuiltAnyway() = withController { controller, backend, journal ->
        backend.decisions[QUESTION] = ANSWER
        send(controller, QUESTION)
        main {
            assertNull(controller.draft); assertTrue(backend.built.isEmpty()); assertTrue(backend.researched.isEmpty())
            assertTrue(controller.lastTurnReplied); assertEquals("", controller.prompt); assertNull(controller.message)
            val turns = controller.conversation.turns
            assertEquals(listOf(Conversation.MESSAGE, Conversation.ANSWER), turns.map { it.kind })
            assertEquals(QUESTION, turns[0].text); assertTrue(turns[1].text.contains("150 ms"))
        }
        assertTrue("An answer is not a build and leaves no history entry", journal.list().isEmpty())
        // The user's instruction wins: the same message is built, without asking the lead agent again.
        main { controller.buildAnyway("{}") }
        settle(controller)
        main {
            assertEquals(listOf(QUESTION), backend.built.toList()); assertEquals(1, backend.decided.size)
            assertNotNull(controller.draft); assertFalse(controller.lastTurnReplied)
            assertEquals(listOf(Conversation.MESSAGE, Conversation.ANSWER, Conversation.BUILT), controller.conversation.turns.map { it.kind })
            // What the lead agent had found impossible is still said after the build.
            assertTrue(controller.conversation.lastReply().text.contains("Can't do: Mine bitcoin"))
        }
        assertEquals(QUESTION, journal.list().single().prompt)
    }

    @Test fun aClarifyingQuestionAndItsAnswerAreRememberedByTheNextTurn() = withController { controller, backend, _ ->
        backend.decisions[VAGUE] = ASK
        send(controller, VAGUE)
        main { assertNull(controller.draft); assertEquals(Conversation.ASK, controller.conversation.lastReply().kind); assertTrue(controller.lastTurnReplied) }
        send(controller, "A journal")
        main {
            val (message, memory) = backend.decided.last()
            assertEquals("A journal", message)
            assertTrue(memory.contains("User: $VAGUE")); assertTrue(memory.contains("PUB asked: Should it keep a journal"))
            assertNotNull(controller.draft); assertEquals(listOf("A journal"), backend.built.toList())
            assertEquals(listOf(Conversation.MESSAGE, Conversation.ASK, Conversation.MESSAGE, Conversation.BUILT), controller.conversation.turns.map { it.kind })
            // Discarding the draft forgets the conversation about it.
            controller.clearDraft()
            assertTrue(controller.conversation.isEmpty); assertFalse(controller.lastTurnReplied)
        }
    }

    @Test fun aChangeThatChangesNothingSaysSoAndKeepsTheDraft() = withController { controller, backend, journal ->
        send(controller, "A counter")
        backend.returnExisting = true
        backend.report = BuildReport.of("Nothing to add.", listOf(), listOf(arrayOf("Microphone input", "The app already has a dictation button")))
        send(controller, "Add microphone input")
        main {
            assertEquals("Agent fixture 1", controller.draft!!.name); assertEquals(listOf("A counter"), controller.draftRequests)
            assertNull(controller.capturePending); assertTrue(controller.lastTurnReplied); assertEquals("", controller.prompt)
            val reply = controller.conversation.lastReply()
            assertEquals(Conversation.UNCHANGED, reply.kind)
            assertEquals("${BuildReplies.UNCHANGED}\n\n• Microphone input: The app already has a dictation button", reply.text)
        }
        assertEquals("unchanged", journal.list().first().status)
        // The next message reaches the lead agent with that exchange, so a repeated instruction is recognisable.
        backend.returnExisting = false
        send(controller, "I mean listening to birds")
        main {
            val memory = backend.decided.last().second
            assertTrue(memory.contains("User: Add microphone input")); assertTrue(memory.contains("PUB changed nothing:"))
            assertEquals("Agent fixture 3", controller.draft!!.name); assertFalse(controller.lastTurnReplied)
            assertEquals(listOf("A counter", "I mean listening to birds"), controller.draftRequests)
        }
    }

    @Test fun theReplyCarriesTheReportAndLimitsAndChangesUseOnlyTheSpecialistsTheyNeed() = withController { controller, backend, _ ->
        backend.decisions[LISTEN] = PARTIAL; backend.decisions[RENAME] = SMALL
        backend.report = BuildReport.of("Built a bird journal with a Listen button.", listOf("Journal entries", "Listen button with live loudness"), listOf())
        send(controller, LISTEN)
        main {
            // A new app is always researched and planned, whatever the lead agent set.
            assertEquals(listOf(LISTEN), backend.researched.toList()); assertEquals(listOf(LISTEN), backend.planned.toList())
            val reply = controller.conversation.lastReply()
            assertEquals(Conversation.BUILT, reply.kind)
            assertTrue(reply.text.startsWith("Built a bird journal with a Listen button.\n\nDone:\n• Journal entries"))
            assertTrue("A limit the builder did not report is still told", reply.text.contains("Only partly: Listen with the microphone. Shows the call's frequency"))
        }
        backend.report = null
        send(controller, RENAME)
        main {
            assertEquals("A small change skips research and planning", 1, backend.researched.size); assertEquals(1, backend.planned.size)
            assertEquals("Updated Agent fixture 2.", controller.conversation.lastReply().text)
        }
        send(controller, "Add a species list")
        main { assertEquals(2, backend.researched.size); assertEquals(2, backend.planned.size) }
    }

    @Test fun aDecisionThatCannotBeReadNeverBlocksTheBuild() = withController { controller, backend, _ ->
        backend.unreadable = true
        send(controller, "A counter")
        main {
            assertEquals("Asked once more before building without it", 2, backend.decided.size)
            assertNotNull(controller.draft); assertEquals(listOf("A counter"), backend.researched.toList())
            assertEquals("Built Agent fixture 1.", controller.conversation.lastReply().text)
        }
    }

    @Test fun thePromptsPutTheUsersWordsFirstAndCarryTheConversationAndTheBrief() {
        val talk = Conversation.EMPTY.plusUser("A bird journal").plusPub(Conversation.BUILT, "Built Bird calls.")
            .plusUser("Add microphone input").plusPub(Conversation.UNCHANGED, "I didn't change the app.")
        val decision = AgentDecision.parseModelOutput(PARTIAL)
        val existing = bundle("Bird calls")
        val lead = BuildAgent.buildInput(LISTEN, "{}", talk, existing, "A bird journal")
        assertTrue(lead.contains(existing.source)); assertTrue(lead.contains("User: Add microphone input")); assertTrue(lead.contains("PUB changed nothing:"))
        assertTrue(lead.endsWith("The user's new message:\n$LISTEN"))
        val sheet = BuildAgent.instructions()
        assertTrue(sheet.contains("WHAT A PUB APP CAN DO")); assertTrue(sheet.contains(BuildEnvironment.CANNOT))
        // The sheet states what listening really delivers (docs/microphone-spectrum.md) and still rules out recognition.
        assertTrue(sheet.contains("the strongest frequency from 100 Hz to 16 kHz")); assertTrue(sheet.contains("no built-in recognition of sounds, species"))
        assertFalse(sheet.contains("no frequencies above 400 Hz"))
        assertTrue(sheet.contains("\"answer\"")); assertTrue(sheet.contains("\"ask\"")); assertTrue(sheet.contains("\"partial\""))
        // The lead agent knows the form it may send with a question, and gets what a form reported with the answer.
        assertTrue(sheet.contains(AskGuide.TEXT)); assertTrue(sheet.indexOf(AskGuide.TEXT) < sheet.indexOf("Output ONLY one JSON object"))
        val surface = AskSurface.parse(AskGuide.EXAMPLE)
        val formAnswer = surface.answer(surface.items.first { it.isButton }, surface.initialData(), "2026-12-05T10:00:00Z")!!
        val answered = BuildAgent.buildInput(formAnswer.summary, "{}", talk, existing, "A bird journal", formAnswer)
        assertTrue(answered.contains(formAnswer.actionJson)); assertTrue(answered.contains(formAnswer.dataJson))
        assertTrue(answered.endsWith("The user's new message:\n${formAnswer.summary}"))
        // Every specialist gets the conversation and the lead agent's brief before the request, which stays last.
        val brief = "Lead agent's brief for this build"
        val build = Generator.buildInput(LISTEN, "{}", existing, null, null, null, talk, decision)
        assertTrue(build.contains(brief)); assertTrue(build.contains("\"verdict\":\"partial\"")); assertTrue(build.contains("User: Add microphone input"))
        assertTrue(build.endsWith("User request:\n$LISTEN"))
        val research = Researcher.buildInput(LISTEN, existing, null, talk, decision)
        assertTrue(research.contains(brief)); assertTrue(research.endsWith("${Researcher.REQUEST_LABEL}\n$LISTEN"))
        val plan = UiPlanner.buildInput(LISTEN, "{}", null, existing, null, talk, decision)
        assertTrue(plan.contains(brief)); assertTrue(plan.endsWith("${UiPlanner.REQUEST_LABEL}\n$LISTEN"))
        // The order of authority is in every specialist's instructions, and research is guidance below the user.
        for (instructions in listOf(Generator.instructions(), Researcher.instructions(web = true), Researcher.instructions(web = false, updating = true),
            UiPlanner.instructions(updating = false), UiPlanner.instructions(updating = true))) assertTrue(instructions.contains(BuildEnvironment.AUTHORITY))
        assertTrue(BuildEnvironment.AUTHORITY.indexOf("The user's instructions") < BuildEnvironment.AUTHORITY.indexOf("The research brief"))
        // Without a conversation or a brief the inputs are what they were.
        assertEquals(Generator.buildInput(LISTEN, "{}", existing), Generator.buildInput(LISTEN, "{}", existing, null, null, null, Conversation.EMPTY, AgentDecision.defaultBuild()))
    }

    @Test fun aFormsAnswersBecomeTheUsersNextMessage() = withController { controller, backend, _ ->
        backend.decisions[VAGUE] = ASK_FORM
        send(controller, VAGUE)
        lateinit var answer: AskSurface.Answer
        main {
            val question = controller.conversation.lastReply()
            assertEquals(Conversation.ASK, question.kind); assertNotNull(question.form); assertNull(controller.draft)
            val surface = AskSurface.parseStored(question.form)!!
            val kind = surface.items.first { it.id == "kind" }
            answer = surface.answer(surface.items.first { it.isButton }, AskSurface.withOption(kind, surface.initialData(), "play"), "2026-12-05T10:00:00Z")!!
            // What is typed in the box goes along with the answers.
            controller.prompt = "With big buttons"
            controller.answerForm("{}", answer)
            assertEquals("What should it do? Play recorded calls\nBirds to list first: (left empty)\nWith big buttons", controller.sending)
        }
        settle(controller)
        main {
            val (message, memory) = backend.decided.last()
            assertEquals("What should it do? Play recorded calls\nBirds to list first: (left empty)\nWith big buttons", message)
            assertTrue(memory.contains("User: $VAGUE")); assertTrue(memory.contains("PUB asked: Should it keep a journal"))
            assertEquals(listOf(message), backend.built.toList()); assertNotNull(controller.draft)
            assertEquals("", controller.prompt); assertNull(controller.sending)
            assertEquals(listOf(Conversation.MESSAGE, Conversation.ASK, Conversation.MESSAGE, Conversation.BUILT), controller.conversation.turns.map { it.kind })
            assertEquals(message, controller.conversation.lastUserMessage())
            // The form went with its question: once answered, only the question's text is kept.
            assertTrue(controller.conversation.turns.all { it.form == null })
            // Only the form of a question PUB is waiting on can be answered.
            controller.answerForm("{}", answer)
            assertNull(controller.busy); assertEquals(2, backend.decided.size)
        }
    }

    @Test fun aQuestionsFormIsDrawnUnderItAndKeepsWhatIsEntered() = withController { controller, backend, _ ->
        backend.decisions[VAGUE] = ASK_FORM
        send(controller, VAGUE)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra("open_builder", true)).use {
            compose.onNodeWithTag("pub-reply-text").assertTextContains("keep a journal", substring = true)
            compose.onNodeWithTag("ask-form").assertExists()
            // The agent's starting value is chosen; a tap on the other option replaces it.
            compose.onNodeWithTag("ask-kind-journal").performScrollTo().assertIsSelected()
            compose.onNodeWithTag("ask-kind-play").performScrollTo().performClick()
            compose.onNodeWithTag("ask-kind-play").assertIsSelected()
            compose.onNodeWithTag("ask-kind-journal").assertIsNotSelected()
            // A field stops at its limit and says so; the count goes away again for a short answer.
            compose.onNodeWithTag("ask-birds").performScrollTo().performTextInput("x".repeat(AskSurface.MAX_VALUE + 50))
            compose.onNodeWithTag("ask-birds-count", useUnmergedTree = true)
                .assertTextContains("${AskSurface.MAX_VALUE} / ${AskSurface.MAX_VALUE}", substring = true).assertTextContains("not kept", substring = true)
            compose.onNodeWithTag("ask-birds").performTextReplacement("Robin")
            compose.onNodeWithTag("ask-birds-count", useUnmergedTree = true).assertDoesNotExist()
            compose.onNodeWithTag("ask-birds").assertTextContains("Robin")
            compose.onNodeWithTag("ask-go").performScrollTo().assertTextContains("Build it")
            // Answering in words and building anyway stay possible.
            compose.onNodeWithTag("build-anyway").assertExists()
            compose.onNodeWithTag("app-instructions").assertExists()
            // A tap on the form's button sends what was entered as the next message.
            compose.onNodeWithTag("ask-go").performScrollTo().performClick()
            compose.waitUntil(10000) { backend.decided.size == 2 }
            assertEquals("What should it do? Play recorded calls\nBirds to list first: Robin", backend.decided.last().first)
            settle(controller)
        }
    }

    @Test fun theReplyIsShownWithTheMessageItAnswers() = withController { controller, backend, _ ->
        backend.decisions[QUESTION] = ANSWER
        send(controller, QUESTION)
        ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra("open_builder", true)).use {
            compose.onNodeWithTag("pub-reply").assertIsDisplayed()
            compose.onNodeWithText("PUB ANSWERS").assertExists()
            compose.onNodeWithTag("pub-reply-text").assertTextContains("150 ms", substring = true)
            compose.onNodeWithTag("build-anyway").assertExists()
            compose.onNodeWithTag("start-over").performScrollTo().performClick()
            compose.waitUntil(5000) { controller.conversation.isEmpty }
            compose.onNodeWithTag("pub-reply").assertDoesNotExist()
        }
    }
}
