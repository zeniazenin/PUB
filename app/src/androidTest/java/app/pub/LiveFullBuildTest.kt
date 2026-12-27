package app.pub

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pub.builder.*
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Live: one complete build of a new app with the real builder and the connected ChatGPT account, from the message to the
 * reviewed draft: the lead agent in its harness, research, screen plan, build, behavior checks and visual review.
 * The builder's files are in a temporary folder and its model record is put back, so the user's apps, drafts, history,
 * memory and settings stay as they were. The phases, outcome and screenshots are saved to cache/live-build.
 * Runs only with -e pubLiveBuild true; uses plan usage. -e pubLiveMessage builds something else (underscores for spaces).
 */
@RunWith(AndroidJUnit4::class)
class LiveFullBuildTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private fun <T> main(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }
    private fun await(label: String, limit: Long, check: () -> Boolean) {
        val until = SystemClock.elapsedRealtime() + limit
        while (SystemClock.elapsedRealtime() < until) { if (main(check)) return; Thread.sleep(150) }
        fail(label)
    }

    @Test fun aNewAppIsBuiltFromMessageToReviewedDraft() {
        assumeTrue("Live build runs only with -e pubLiveBuild true", InstrumentationRegistry.getArguments().getString("pubLiveBuild") == "true")
        val app = ApplicationProvider.getApplicationContext<Application>()
        val out = File(app.cacheDir, "live-build").apply { deleteRecursively(); mkdirs() }
        val directory = File(app.cacheDir, "live-build-files-${UUID.randomUUID()}").apply { check(mkdir()) }
        val files = object : ContextWrapper(app) { override fun getFilesDir() = directory }
        val prefs = app.getSharedPreferences("builder.preferences", Context.MODE_PRIVATE)
        val record = prefs.getString("model_record", null)
        val message = InstrumentationRegistry.getArguments().getString("pubLiveMessage")?.replace('_', ' ') ?: "Make a bill splitter. I enter the bill, choose a tip and how many people, and see what each person pays. By the way, I always pay in euros."
        val phases = JsonArray(); val report = JsonObject().apply { addProperty("message", message); add("phases", phases) }
        lateinit var controller: BuilderController; var prior: BuilderController? = null
        main { controller = BuilderController(app, null, files, true); prior = BuilderControllers.replaceForTest(controller) }
        fun shot(name: String) = instrumentation.uiAutomation.takeScreenshot()?.let { bitmap ->
            File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        try {
            await("The builder did not get ready", 60_000) { controller.busy == null && controller.models.isNotEmpty() }
            ActivityScenario.launch<MainActivity>(Intent(app, MainActivity::class.java).putExtra("open_builder", true)).use { scenario ->
                lateinit var device: String
                scenario.onActivity { device = ViewModelProvider(it)[HostModel::class.java].generationContext() }
                val started = SystemClock.elapsedRealtime()
                main { controller.beginCreate(); controller.prompt = message; controller.generate(device) }
                var last = ""
                while (SystemClock.elapsedRealtime() - started < 900_000) {
                    val (running, phase) = main { controller.buildInProgress to (controller.busy ?: controller.message.orEmpty()) }
                    if (phase != last) {
                        last = phase
                        phases.add("${(SystemClock.elapsedRealtime() - started) / 1000}s $phase")
                        Thread.sleep(600); shot("phase-${phases.size()}")
                    }
                    if (!running) break
                    Thread.sleep(200)
                }
                Thread.sleep(1000); shot("result")
                main {
                    report.addProperty("seconds", (SystemClock.elapsedRealtime() - started) / 1000)
                    report.addProperty("finished", !controller.buildInProgress)
                    report.addProperty("defaultModel", controller.selectedModel)
                    report.add("activity", JsonArray().apply { controller.agentActivity.forEach { add(it) } })
                    report.addProperty("memory", controller.agentMemory.toPromptText())
                    report.addProperty("reply", controller.conversation.lastReply()?.text)
                    report.addProperty("message", controller.message)
                    report.addProperty("research", controller.researchBrief?.summary); report.addProperty("researchNote", controller.researchNote)
                    report.addProperty("planned", controller.uiPlan != null); report.addProperty("planNote", controller.uiPlanNote)
                    report.addProperty("checks", controller.checksReport?.let { BuilderController.checksSummary(it) }); report.addProperty("checksError", controller.checksError)
                    report.addProperty("visualReview", controller.visualReview); report.addProperty("visualReviewError", controller.visualReviewError)
                    controller.draft?.let { File(out, "draft.json").writeText(it.toJson()) }
                }
                report.addProperty("modelRecord", prefs.getString("model_record", null))
                report.add("history", JsonArray().apply { PromptHistoryStore(files).list().forEach { entry ->
                    add(listOf(entry.status, entry.model, if (entry.automatic) "automatic" else "message", entry.title, entry.checks.orEmpty(), entry.review.orEmpty()).joinToString(" | "))
                } })
                main { controller.draft }?.let { draft ->
                    kotlinx.coroutines.runBlocking { OffscreenPreview.capture(app, draft, JsonParser.parseString(device).asJsonObject) }.let { File(out, "draft.png").writeBytes(it) }
                }
                main {
                    assertFalse("The build is still running", controller.buildInProgress)
                    assertNotNull("No draft: ${controller.message}", controller.draft)
                    assertNotNull("The behavior checks did not run: ${controller.checksError}", controller.checksReport)
                    assertNotNull("The visual review did not run: ${controller.visualReviewError}", controller.visualReview)
                }
            }
        } finally {
            File(out, "report.json").writeText(GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(report))
            main { controller.close(); BuilderControllers.replaceForTest(prior) }
            prefs.edit().apply { if (record == null) remove("model_record") else putString("model_record", record) }.commit()
            app.getSystemService(NotificationManager::class.java).cancel(BuildNotifications.RESULT_ID)
            directory.deleteRecursively()
        }
    }
}
