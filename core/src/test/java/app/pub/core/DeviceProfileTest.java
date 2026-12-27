package app.pub.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import org.junit.Test;

public class DeviceProfileTest {
    @Test public void aProfileSurvivesTheGuideAroundIt() {
        JsonObject profile = DeviceProfile.generic();
        profile.addProperty("model", "Café 9 ``` <!-- x -->");
        String guide = "# Guide\n\n```json\n{\"not\":\"the profile\"}\n```\n\n" + DeviceProfile.embed(profile.toString()) + "\n\nMore text.\n";
        assertEquals(profile, DeviceProfile.extract(guide));
        assertEquals(profile, DeviceProfile.extract(profile.toString()));
        assertEquals(profile, DeviceProfile.extract(guide.replace("\n", "\r\n")));
    }

    @Test public void textWithoutAProfileHasNone() {
        assertNull(DeviceProfile.extract(null));
        assertNull(DeviceProfile.extract("# Guide\n\nNo device here."));
        assertNull(DeviceProfile.extract("[1,2]"));
        assertNull(DeviceProfile.extract(DeviceProfile.BEGIN + "\n{\"model\":\"x\"}\n"));
        try { DeviceProfile.embed("not json"); org.junit.Assert.fail(); } catch (RuntimeException expected) { }
        try { DeviceProfile.embed("[]"); org.junit.Assert.fail(); } catch (IllegalArgumentException expected) { }
    }

    @Test public void anAppGetsOnlyWhatARunningAppGets() {
        JsonObject profile = DeviceProfile.generic();
        JsonObject device = DeviceProfile.forApp(profile);
        assertEquals(DeviceProfile.APP_FIELDS.size(), device.size());
        for (String field : DeviceProfile.APP_FIELDS) assertTrue(field, device.has(field));
        // For the author only.
        for (String field : new String[]{"layoutContext", "locale", "supportedCapabilities", "cameraPresent", "profile", "profileNote"}) {
            assertTrue(field, profile.has(field));
            assertFalse(field, device.has(field));
        }
        assertEquals(profile.get("styleGuide"), device.get("styleGuide"));
        // A sparse or missing profile still gives the app an object with what the host always adds.
        assertEquals(2, DeviceProfile.forApp(new JsonObject()).size());
        assertEquals(2, DeviceProfile.forApp(null).size());
    }
}
