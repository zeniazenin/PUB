package app.pub

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pub.auth.ChatGptAuth
import app.pub.builder.BuildAgent
import app.pub.core.AgentDecision
import app.pub.core.AskSurface
import app.pub.core.Conversation
import app.pub.core.ModelSelection
import app.pub.ui.AskForm
import app.pub.ui.AskFormState
import app.pub.ui.Eyebrow
import app.pub.ui.PubTheme
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Live: asks PUB's real lead agent about four first messages that need a fact only the user has, with the connected
 * ChatGPT account, then answers the first form it wrote and asks once more: five requests at most, no build. It saves every raw answer and what PUB made of it to cache/live-ask/report.json and draws each form the model
 * wrote as PUB draws it (docs/ask-forms.md). Runs only with -e pubLiveAsk true; uses plan usage. No saved data is
 * changed.
 */
@RunWith(AndroidJUnit4::class)
class LiveAskFormTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Application>()

    // The lead agent asks only when a sensible default would probably be wrong, so each of these needs a fact only the
    // user has. (Run with five ordinary first messages, "A bird app" among them, it built every one with a default.)
    private val requests = listOf(
        "Make me an app",
        "A birthday reminder with my family's birthdays already filled in",
        "A converter between the two currencies I use, with today's rate built in",
        "A quiz on the vocabulary list from my class")

    private class Turn(val request: String, val raw: String, val decision: AgentDecision?, val unreadable: String?)

    /** The model's own "form" member, whether or not PUB accepted it. */
    private fun sentForm(raw: String) = runCatching {
        JsonParser.parseString(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1)).asJsonObject.get("form")?.takeIf { !it.isJsonNull }
    }.getOrNull()

    @Test fun theLeadAgentWritesFormsWithTheConnectedAccount() {
        assumeTrue("Live ask forms run only with -e pubLiveAsk true", InstrumentationRegistry.getArguments().getString("pubLiveAsk") == "true")
        val auth = ChatGptAuth.shared(context); auth.prepare(); assertNotNull("Connect ChatGPT in PUB first", auth.accountLabel())
        val preferred = context.getSharedPreferences("builder.preferences", Context.MODE_PRIVATE).getString("preferred_model", null)
        val model = ModelSelection.choose(auth.models().map { ModelSelection.Model(it.id, it.name) }, preferred)
        val dir = File(context.cacheDir, "live-ask").apply { deleteRecursively(); mkdirs() }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var host: HostModel
            scenario.onActivity { host = ViewModelProvider(it)[HostModel::class.java] }
            lateinit var device: String
            scenario.onActivity { device = host.generationContext() }

            fun ask(request: String, talk: Conversation, answer: AskSurface.Answer?): Turn {
                val raw = auth.generate(model, BuildAgent.instructions(), BuildAgent.buildInput(request, device, talk, null, null, answer))
                return try { Turn(request, raw, AgentDecision.parseModelOutput(raw), null) }
                catch (error: RuntimeException) { Turn(request, raw, null, error.message ?: "unreadable") }
            }
            val turns = requests.map { ask(it, Conversation.EMPTY, null) }.toMutableList()

            // The first form the model wrote is answered as a tap on its first button would, with what it preselected.
            turns.firstOrNull { it.decision?.form != null }?.let { asked ->
                val surface = asked.decision!!.form
                val data = surface.initialData()
                surface.items.filter { it.isButton }.firstNotNullOfOrNull { surface.answer(it, data, "2026-12-05T12:00:00Z") }?.let { answer ->
                    val talk = Conversation.EMPTY.plusUser(asked.request).plusAsk(asked.decision.reply, surface)
                    turns += ask(answer.summary, talk, answer)
                }
            }

            val report = JsonObject().apply { addProperty("model", model); addProperty("requests", turns.size) }
            report.add("turns", JsonArray().apply {
                turns.forEach { turn ->
                    add(JsonObject().apply {
                        addProperty("request", turn.request); addProperty("raw", turn.raw)
                        turn.unreadable?.let { addProperty("unreadable", it) }
                        turn.decision?.let { decision ->
                            addProperty("action", decision.action); addProperty("reply", decision.reply)
                            val sent = sentForm(turn.raw)
                            addProperty("form", when { sent == null -> "none"; decision.form != null -> "valid"; else -> "dropped" })
                            if (sent != null && decision.form == null) addProperty("dropped",
                                runCatching { AskSurface.parse(sent.toString()); "accepted when read alone" }.getOrElse { it.message ?: "invalid" })
                            decision.form?.let { form -> add("components", JsonArray().apply { form.items.forEach { add(it.type) } }) }
                        }
                    })
                }
            })
            File(dir, "report.json").writeText(report.toString())

            turns.forEachIndexed { index, turn ->
                val surface = turn.decision?.form ?: return@forEachIndexed
                scenario.onActivity {
                    it.setContent {
                        PubTheme(host.styleGuide) {
                            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                                Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Eyebrow("You"); Text(turn.request, style = MaterialTheme.typography.bodyMedium)
                                    Eyebrow("PUB asks"); Text(turn.decision.reply, style = MaterialTheme.typography.bodyLarge)
                                    AskForm(AskFormState(surface, surface.initialData(), true, {}, {}))
                                }
                            }
                        }
                    }
                }
                compose.waitForIdle(); Thread.sleep(700)
                InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { bitmap ->
                    File(dir, "form-${index + 1}.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
            }
            assertTrue("A decision could not be read: " + turns.filter { it.decision == null }.joinToString { it.request + " (" + it.unreadable + ")" },
                turns.all { it.decision != null })
        }
    }
}
