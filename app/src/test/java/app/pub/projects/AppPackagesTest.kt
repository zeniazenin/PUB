package app.pub.projects

import app.pub.core.AppPackage
import app.pub.core.AppTestSuite
import app.pub.core.ProjectBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/** The bytes of a picked document become package text only when they are small enough and UTF-8. */
class AppPackagesTest {
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private val sample = ProjectBundle.parse(File(root, "app/src/main/assets/samples/tip-calculator.json").readText())

    private fun refused(input: InputStream): String = try { AppPackages.read(input); fail("Expected a refusal"); "" }
        catch (error: IllegalArgumentException) { error.message.orEmpty() }

    @Test fun exportedTextReadsBackAsTheSameApp() {
        val tests = AppTestSuite.parse("""[{"name":"Starts","steps":[],"expect":["Total: $120.00"],"expectAbsent":[]}]""")
        val file = AppPackage.of(sample, tests, null, "PUB test").toJson()
        val read = AppPackage.parse(AppPackages.read(ByteArrayInputStream(file.toByteArray(Charsets.UTF_8))))
        assertEquals(sample.toJson(), read.app.toJson())
        assertEquals(tests.toJson(), read.tests.toJson())
        assertEquals("PUB test", read.madeWith)
        assertTrue(read.notes.isEmpty())
        // An export never names the request or anything of the user's.
        assertFalse(file.contains("\"request\""))
    }

    @Test fun kitTemplateIsWhatThePhoneImports() {
        // The kit's template project is the bundled sample app, so the app people start from is one PUB itself ships.
        val source = File(root, "kit/pub-app-authoring/template/tip-calculator/main.js").readText().replace("\r\n", "\n")
        assertEquals(sample.source, source.trimEnd())
    }

    @Test fun oversizedFileIsRefusedWithoutReadingAllOfIt() {
        var served = 0L
        val endless = object : InputStream() {
            override fun read(): Int { served++; return 'a'.code }
            override fun read(buffer: ByteArray, offset: Int, length: Int): Int { buffer.fill('a'.code.toByte(), offset, offset + length); served += length; return length }
        }
        assertTrue(refused(endless).contains("too large"))
        assertTrue(served <= AppPackage.MAX_BYTES + 128 * 1024)
    }

    @Test fun binaryAndUnreadableFilesAreRefusedPlainly() {
        assertTrue(refused(ByteArrayInputStream(byteArrayOf(0x50, 0x4b, 0x03, 0x04, 0xff.toByte(), 0xfe.toByte()))).contains("not text"))
        val broken = object : InputStream() { override fun read(): Int = throw IOException("secret path /data/x") }
        val message = refused(broken)
        assertEquals("That file could not be read.", message)
    }
}
