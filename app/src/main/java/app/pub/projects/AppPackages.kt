package app.pub.projects

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import app.pub.core.AppPackage
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/**
 * Reading and writing app package files ([AppPackage]) through documents the user picked in Android's file picker.
 * PUB holds no storage permission: it reads only the one document chosen for an import and writes only the one created
 * for an export, and keeps access to neither. Call off the main thread. Failures are [IllegalArgumentException]s with
 * a message for the user that never quotes the file.
 */
object AppPackages {
    /** The picker's filter for an import: Android knows no type for the extension, so every openable document. */
    val OPEN_TYPES = arrayOf("*/*")

    fun read(context: Context, uri: Uri): String {
        val stream = try { context.contentResolver.openInputStream(uri) } catch (_: Exception) { null }
            ?: throw IllegalArgumentException("That file could not be opened.")
        return stream.use { read(it) }
    }

    /** The text of a package file: at most [AppPackage.MAX_BYTES] bytes are read, and they must be UTF-8. */
    fun read(input: InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        try {
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > AppPackage.MAX_BYTES) throw IllegalArgumentException("That file is too large to be a PUB app (the limit is ${AppPackage.MAX_BYTES / 1_000_000} MB).")
                output.write(buffer, 0, count)
            }
        } catch (error: IllegalArgumentException) { throw error }
        catch (_: Exception) { throw IllegalArgumentException("That file could not be read.") }
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(output.toByteArray())).toString()
        } catch (_: Exception) { throw IllegalArgumentException("That file is not a PUB app: it is not text.") }
    }

    /** Writes [text] to the document the user just created; a document that could not be written is removed again. */
    fun write(context: Context, uri: Uri, text: String) {
        try {
            val stream = checkNotNull(context.contentResolver.openOutputStream(uri, "wt"))
            stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        } catch (_: Exception) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
            throw IllegalArgumentException("The file could not be written. Choose another place and try again.")
        }
    }
}
