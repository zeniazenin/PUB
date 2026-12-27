package app.pub.builder

import android.content.Context
import android.util.AtomicFile
import app.pub.core.AgentMemory
import java.io.File

/**
 * The lead agent's memory of the user ([AgentMemory]) in one private, atomic file. Fail-closed: a file that cannot be read
 * throws and stays as it is until the user clears it. Every change reads, changes and writes under one lock, so the agent
 * (on a background thread) and the user (in Settings) never overwrite each other.
 */
class AgentMemoryStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "agent-memory.json"))

    fun read(): AgentMemory = synchronized(lock) {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return@synchronized AgentMemory.EMPTY
        val bytes = file.openRead().use { input ->
            check(input.available() <= MAX_FILE_BYTES) { UNREADABLE }
            input.readBytes()
        }
        runCatching { AgentMemory.parse(bytes.toString(Charsets.UTF_8)) }.getOrElse { throw IllegalStateException(UNREADABLE) }
    }

    /** Applies [change] to what is stored now and returns the result. */
    fun update(change: (AgentMemory) -> AgentMemory): AgentMemory = synchronized(lock) {
        val old = read()
        val next = change(old)
        if (next !== old) {
            val stream = file.startWrite()
            try { stream.write(next.toJson().toByteArray(Charsets.UTF_8)); file.finishWrite(stream) }
            catch (error: Exception) { file.failWrite(stream); throw error }
        }
        next
    }

    fun clear() = synchronized(lock) {
        file.delete()
        check(!file.baseFile.exists()) { "The assistant's memory could not be deleted." }
    }

    companion object {
        const val UNREADABLE = "The assistant's memory could not be read. It has been kept; clear it to start again."
        private const val MAX_FILE_BYTES = 3 * AgentMemory.MAX_JSON_CHARS
        private val lock = Any()
    }
}
