package app.pub

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pub.builder.BuilderModel
import app.pub.builder.AuthoringGuide
import app.pub.core.DeviceProfile
import app.pub.core.AppPackage
import app.pub.core.AppTestSuite
import app.pub.core.ProjectBundle
import app.pub.projects.AppSpecStore
import app.pub.projects.ProjectStore
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/**
 * Importing and exporting app packages on a phone: a package is reviewed, its checks run in the isolated runtime, it
 * opens as a preview and is saved only from there; an export writes the app and its checks and nothing of the user's;
 * replacing a same-named app keeps its data. The system file picker itself is not driven: the package arrives as text
 * (the clipboard path) and the export goes to a file in PUB's cache.
 */
@RunWith(AndroidJUnit4::class)
class AppPackageDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val host get() = ViewModelProvider(compose.activity)[HostModel::class.java]
    private val name = "Package test ${UUID.randomUUID().toString().take(8)}"

    private fun bundle(label: String) = ProjectBundle.parse(JsonObject().apply {
        addProperty("name", name)
        addProperty("description", "Temporary package test")
        add("capabilities", JsonArray().apply { add("storage.project") })
        addProperty("source", """
            var n=0;
            function dispatch(s){var e=JSON.parse(s),fx=[];
            if(e.type==='init')n=e.storage.n||0;
            if(e.type==='action'&&e.action==='add'){n++;fx=[{type:'storage.save',data:{n:n}}];}
            return JSON.stringify({ui:{type:'column',children:[{type:'text',text:'$label '+n},{type:'button',label:'Add',action:'add'}]},effects:fx});}
        """.trimIndent())
    }.toString())
    private fun tests(label: String) = AppTestSuite.parse("""[
        {"name":"Starts at zero","steps":[],"expect":["$label 0"],"expectAbsent":["NaN"]},
        {"name":"Counts a tap","steps":[{"type":"action","action":"add"}],"expect":["$label 1"],"expectAbsent":[]}]""")
    private fun file(label: String, request: String? = "A counter") = AppPackage.of(bundle(label), tests(label), request, "device test").toJson()

    private fun ready() { compose.waitUntil(15000) { host.ui != null || host.failure != null }; compose.runOnIdle { assertNull(host.failure) } }
    private fun reviewed() = compose.waitUntil(90000) { host.packageError != null || (host.packageImport != null && !host.packageChecking) }
    private fun saved() { compose.waitUntil(15000) { !host.savingPreview && (!host.preview || host.failure != null) }; ready() }

    @Test fun importedPackageIsReviewedPreviewedSavedExportedAndReplacedKeepingItsData() {
        val builder = ViewModelProvider(compose.activity)[BuilderModel::class.java]
        compose.waitUntil(30000) { builder.busy == null }
        val editingBefore = builder.editingProject?.id
        var id: String? = null
        try {
            // Import as text: validated, checked in the isolated runtime, and nothing saved or opened yet.
            compose.runOnIdle { host.importPackageText("```json\n${file("Imported")}\n```") }
            reviewed()
            compose.runOnIdle {
                assertNull(host.packageError)
                assertEquals(2, host.packageChecks!!.total); assertTrue(host.packageChecks!!.allPassed())
                assertNull(host.packageImport!!.replaceable)
                assertFalse(host.projectOpen); assertTrue(host.projects.none { it.bundle.name == name })
            }
            compose.onNodeWithTag("import-review").assertIsDisplayed()
            compose.onNodeWithTag("import-try").performClick()
            ready()
            compose.runOnIdle { assertTrue(host.preview); assertNotNull(host.previewPackage); assertNull(host.packageImport) }
            compose.onNodeWithTag("save-preview").performClick()
            saved()
            compose.runOnIdle {
                assertFalse(host.preview); assertNull(host.previewPackage)
                id = host.projectId
                assertEquals(1, host.projects.count { it.bundle.name == name })
                // The builder was not moved to the imported app.
                assertEquals(editingBefore, builder.editingProject?.id)
            }
            val spec = AppSpecStore(compose.activity).read(id!!)!!
            assertEquals("A counter", spec.request); assertEquals(2, spec.tests.tests.size); assertNull(spec.brief)

            // Use the app so it has saved data, then export it: the file has the app and its checks, not the data or request.
            compose.runOnIdle { host.action("add") }
            compose.waitUntil(10000) { host.ui.toString().contains("Imported 1") }
            val out = File(compose.activity.cacheDir, "package-test-${UUID.randomUUID()}.pubapp")
            try {
                compose.runOnIdle { host.closeProject(); host.exportPackage(id!!, Uri.fromFile(out)) }
                compose.waitUntil(15000) { !host.packageBusy && host.packageNotice != null }
                compose.onNodeWithTag("package-notice").assertIsDisplayed()
                compose.runOnIdle { assertTrue(host.packageNotice!!.startsWith("Exported")); host.packageNotice = null }
                val text = out.readText()
                val exported = AppPackage.parse(text)
                assertEquals(bundle("Imported").toJson(), exported.app.toJson())
                assertEquals(2, exported.tests.tests.size); assertNull(exported.request)
                assertFalse(text.contains("A counter")); assertFalse(text.contains("\"n\":1"))
            } finally { out.delete() }

            // The same name again: offered as a replacement, which keeps the saved count and the app's identity.
            compose.runOnIdle { host.importPackageText(file("Replaced", request = null)) }
            reviewed()
            compose.runOnIdle { assertEquals(id, host.packageImport!!.replaceable!!.id); host.previewPackageImport(replace = true) }
            ready()
            compose.runOnIdle { assertEquals(id, host.previewEditTarget!!.id); assertTrue(host.ui.toString().contains("Replaced 1")); host.savePreview() }
            saved()
            compose.runOnIdle {
                assertEquals(id, host.projectId); assertEquals(1, host.projects.count { it.bundle.name == name })
                assertTrue(host.ui.toString().contains("Replaced 1"))
            }
            assertEquals(bundle("Replaced").source, ProjectStore(compose.activity).read(id!!)!!.bundle.source)
            val replaced = AppSpecStore(compose.activity).read(id!!)!!
            assertEquals("A counter", replaced.request); assertTrue(replaced.tests.toJson().contains("Replaced 1"))
        } finally {
            compose.runOnIdle { host.dismissPackageImport(); host.projects.filter { it.bundle.name == name }.forEach(host::deleteProject) }
        }
    }

    /**
     * The guide saved on this phone carries this phone, and the desktop tools give an app the same device fields a
     * running app gets here ([DeviceProfile.APP_FIELDS] mirrors the host's device context).
     */
    @Test fun savedGuideDescribesThisPhoneAndAppsGetTheDocumentedDeviceFields() {
        val guide = AuthoringGuide.markdown(host.generationContext())
        val device = DeviceProfile.extract(guide)!!
        assertEquals(android.os.Build.MODEL, device["model"].asString)
        assertFalse(device.has("profile"))
        assertTrue(guide.contains("the phone the guide was saved from"))

        val lists = ProjectBundle.parse(JsonObject().apply {
            addProperty("name", name); addProperty("description", "Temporary package test"); add("capabilities", JsonArray())
            addProperty("source", "var k='';function dispatch(s){var e=JSON.parse(s);if(e.type==='init')k=Object.keys(e.device).sort().join(' ');return JSON.stringify({ui:{type:'column',children:[{type:'text',text:'keys '+k}]},effects:[]});}")
        }.toString())
        try {
            compose.runOnIdle { host.previewProject(lists) }
            ready()
            compose.runOnIdle { assertTrue(host.ui.toString(), host.ui.toString().contains("keys " + DeviceProfile.APP_FIELDS.sorted().joinToString(" "))) }
        } finally { compose.runOnIdle { host.closeProject() } }
    }

    @Test fun unusableTextIsRefusedWithAReasonAndFailingChecksAreShown() {
        compose.runOnIdle { host.importPackageText("Here is your app! It has no package in it.") }
        reviewed()
        compose.runOnIdle { assertNotNull(host.packageError); assertNull(host.packageImport); assertFalse(host.projectOpen) }
        compose.runOnIdle { host.clearPackageError(); host.importPackageText(null) }
        compose.runOnIdle { assertTrue(host.packageError!!.contains("clipboard")) }
        // A package whose own checks fail is still offered, with the failure named.
        val failing = AppPackage.of(bundle("Imported"), tests("Expected"), null, null).toJson()
        try {
            compose.runOnIdle { host.clearPackageError(); host.importPackageText(failing) }
            reviewed()
            compose.runOnIdle { assertEquals(0, host.packageChecks!!.passed); assertEquals(2, host.packageChecks!!.total) }
            compose.onNodeWithTag("import-checks").assertIsDisplayed()
        } finally { compose.runOnIdle { host.dismissPackageImport() } }
    }
}
