package app.pub.builder

import app.pub.core.DeviceProfile
import app.pub.core.JsSupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The authoring guide is assembled from the builder's own instructions, and the desktop kit ships a copy of it. These
 * tests keep the two the same: when a contract, limit or version changes, the checked-in copy must be regenerated
 * (run this test with the environment variable PUB_UPDATE_GUIDE=1) and committed with the change.
 */
class AuthoringGuideTest {
    private val reference = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }.resolve("kit/pub-app-authoring/reference/pub-app-guide.md")

    @Test fun kitCopyMatchesTheBuilderInstructions() {
        val guide = AuthoringGuide.markdown()
        if (System.getenv("PUB_UPDATE_GUIDE") == "1") { reference.parentFile?.mkdirs(); reference.writeText(guide) }
        assertTrue("Missing ${reference.path}; run this test with PUB_UPDATE_GUIDE=1", reference.isFile)
        assertEquals("kit/pub-app-authoring/reference/pub-app-guide.md is out of date; run this test with PUB_UPDATE_GUIDE=1 and commit the file",
            guide, reference.readText().replace("\r\n", "\n"))
    }

    @Test fun guideCarriesEveryContractTheBuilderGets() {
        val guide = AuthoringGuide.markdown()
        listOf(BuildEnvironment.CONTRACT, Generator.CONTRACT, IconDesigner.CONTRACT, BuildEnvironment.capabilitySheet(), JsSupport.markdown())
            .forEach { assertTrue(guide.contains(it.trim())) }
        // What only the phone pipeline does is named as different, and the report field is not asked for.
        assertTrue(guide.contains("No `report` field"))
        assertTrue(guide.contains("The launcher icon is yours to write"))
        assertFalse(guide.contains("\r"))
    }

    @Test fun genericGuideDescribesATypicalPhone() {
        val device = DeviceProfile.extract(AuthoringGuide.markdown())
        assertNotNull(device)
        assertEquals("generic", device!!["profile"].asString)
        assertEquals(DeviceProfile.generic(), device)
    }

    @Test fun savedGuideDescribesTheUsersPhone() {
        val context = """{"schemaVersion":1,"manufacturer":"Acme","model":"Phone 9","screenWidthDp":360,"screenHeightDp":780,"fontScale":1.3,"hardware":{"sensors":["light"]}}"""
        val guide = AuthoringGuide.markdown(context)
        val device = DeviceProfile.extract(guide)!!
        assertEquals("Phone 9", device["model"].asString)
        assertEquals(1.3, device["fontScale"].asDouble, 0.0)
        assertFalse(guide.contains("\"profile\":\"generic\""))
        assertTrue(guide.contains("the phone the guide was saved from"))
    }

    @Test fun aGuideForAPhoneNeverSilentlyDescribesATypicalOne() {
        listOf("not json", "[1,2]", "").forEach { context ->
            try { AuthoringGuide.markdown(context); org.junit.Assert.fail("Expected a refusal") } catch (_: RuntimeException) { }
        }
    }

    @Test fun guideSaysWhichDeviceFieldsARunningAppGets() {
        val guide = AuthoringGuide.markdown()
        assertTrue(guide.contains("A running app receives only part of this"))
        DeviceProfile.APP_FIELDS.forEach { assertTrue(it, guide.contains("`$it`")) }
        assertFalse(DeviceProfile.forApp(DeviceProfile.generic()).has("layoutContext"))
    }
}
