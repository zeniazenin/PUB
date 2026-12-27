package app.pub.ai

import android.content.Context
import android.graphics.Bitmap
import app.pub.auth.AiException
import app.pub.auth.AiCall
import app.pub.auth.ChatGptAuth
import app.pub.builder.BuilderController
import app.pub.core.AiContract
import app.pub.core.AiUsage
import app.pub.core.ModelRouting
import app.pub.core.ModelSelection
import app.pub.hardware.ProjectMedia
import com.google.gson.JsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.concurrent.Executors

/** Where an app's question goes. Tests use a fake one; the app uses the user's ChatGPT account. */
fun interface AiBackend {
    /** Blocks until the model's whole output is there; throws [AiException]. */
    fun ask(request: AiContract.Request, instructions: String, jpeg: ByteArray?, call: AiCall): String
}

/**
 * Requests app code makes to ChatGPT (capability ai), after the broker decided that the app may. It counts them against the
 * daily limit, prepares the photo, asks and returns the event for the app. The app gets the answer and nothing else: not
 * the account, the model or the reason behind an error beyond a code and a message.
 */
class AppAi(context: Context, private val backend: AiBackend = testBackend ?: ChatGptBackend(context.applicationContext)) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var limit: Int
        get() = AiUsage.limit(prefs.getInt(LIMIT, AiUsage.DEFAULT_LIMIT))
        set(value) { require(value in AiUsage.LIMITS); prefs.edit().putInt(LIMIT, value).apply() }
    fun used(app: String): Int = synchronized(lock) { usage().used(app) }
    fun forget(app: String) = synchronized(lock) { store(usage().without(app)) }
    private fun usage() = AiUsage.read(prefs.getString(USAGE, null), LocalDate.now().toString())
    private fun store(usage: AiUsage) = prefs.edit().putString(USAGE, usage.toJson()).apply()
    /** Counts a question before it is sent, so questions that are cancelled while ChatGPT works count too. */
    private fun take(app: String): Boolean = synchronized(lock) { usage().let { if (it.used(app) >= limit) false else { store(it.plus(app, 1)); true } } }
    private fun giveBack(app: String) = synchronized(lock) { store(usage().plus(app, -1)) }

    /**
     * Asks in the background and answers [done] once, on a background thread, with the event and its data. [app] is whom
     * the question counts for. Cancelling the returned call aborts the request; [done] is then not to be relied on.
     */
    fun ask(app: String, request: AiContract.Request, photo: () -> File?, done: (String, JsonObject) -> Unit): AiCall {
        val call = AiCall()
        workers.execute {
            val (event, data) = try { AiContract.ANSWER to answer(app, request, photo, call) }
                catch (failure: AiContract.Failure) { AiContract.ERROR to AiContract.error(failure.code, failure.message.orEmpty()) }
                catch (failure: AiException) { AiContract.ERROR to AiContract.error(failure.code, failure.message.orEmpty()) }
                catch (_: Exception) { AiContract.ERROR to AiContract.error("unavailable", "ChatGPT could not answer. Try again.") }
                catch (_: OutOfMemoryError) { AiContract.ERROR to AiContract.error("photo_unavailable", "This photo could not be prepared.") }
            if (!call.cancelled) done(event, data)
        }
        return call
    }

    private fun answer(app: String, request: AiContract.Request, photo: () -> File?, call: AiCall): JsonObject {
        val jpeg = if (request.photo == null) null else encode(photo() ?: throw AiContract.Failure("photo_unavailable", "This photo is no longer available. Take it again."))
        if (call.cancelled) throw AiException("cancelled", "Cancelled")
        if (!take(app)) throw AiContract.Failure("limit_reached", "This app has used AI $limit times today, which is its daily limit in PUB. It can continue tomorrow, or you can raise the limit in Settings → Access.")
        val raw = try { backend.ask(request, AiContract.instructions(request), jpeg, call) }
            catch (failure: AiException) { if (!failure.sent) giveBack(app); throw failure }
        return AiContract.answer(request, raw)
    }

    companion object {
        const val PREFS = "ai"
        private const val USAGE = "usage"
        private const val LIMIT = "daily_limit"
        private const val MAX_JPEG_BYTES = 6 * 1024 * 1024
        private val lock = Any()
        private val workers = Executors.newCachedThreadPool { Thread(it, "app-ai").apply { isDaemon = true } }
        /** Set by device tests before an app is opened, so that they never use the user's account. */
        @Volatile var testBackend: AiBackend? = null

        /** A copy of the photo of at most 1600 pixels a side, upright and without metadata; the stored photo is not touched. */
        fun encode(file: File): ByteArray {
            val bitmap = ProjectMedia.decodePreview(file) ?: throw AiContract.Failure("photo_unavailable", "This photo could not be read.")
            try {
                val out = ByteArrayOutputStream()
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out) && out.size() <= MAX_JPEG_BYTES)
                return out.toByteArray()
            } finally { bitmap.recycle() }
        }
    }
}

/** The user's own ChatGPT account, with the model they chose for apps, or else the one they build with. */
class ChatGptBackend(private val context: Context) : AiBackend {
    override fun ask(request: AiContract.Request, instructions: String, jpeg: ByteArray?, call: AiCall): String {
        val auth = ChatGptAuth.shared(context)
        // Read on every question: the user may have changed the model, or the account, since the last one.
        val prefs = context.getSharedPreferences("builder.preferences", Context.MODE_PRIVATE)
        val models = auth.modelsForApps(call)
        val chosen = prefs.getString(BuilderController.ROLE_PREF + ModelRouting.Role.APPS.id, null)?.takeIf { id -> models.any { it.id == id } }
        val model = chosen ?: ModelSelection.choose(models.map { ModelSelection.Model(it.id, it.name) }, prefs.getString("preferred_model", null))
        return auth.ask(model, instructions, request.messages, jpeg, call)
    }
}
