package app.pub.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BuildReportTest {
    private static final String PACKAGE = "{\"name\":\"Bird calls\",\"description\":\"A journal\",\"capabilities\":[\"microphone.pitch\"],"
            + "\"source\":\"function dispatch(e){return JSON.stringify({ui:{type:'text',text:'Hi'},effects:[]});}\"";

    @Test public void theReportIsRemovedFromThePackageAndReadAsTheReply() {
        String response = PACKAGE + ",\"tests\":[],\"report\":{\"summary\":\"Added a Listen button that shows how loud the sound is.\","
                + "\"done\":[\"Listen button on the first screen\",\"Loudness shown while listening\"],"
                + "\"notDone\":[{\"what\":\"Name the bird from its call\",\"why\":\"PUB apps get the frequencies and levels of a sound, never the sound itself, and PUB has no sound recognition\"}]}}";
        BuildReport.Extracted extracted = BuildReport.extract(response);
        JsonObject rest = JsonParser.parseString(extracted.packageJson).getAsJsonObject();
        assertFalse(rest.has("report"));
        assertTrue("Other fields are left for their own parsers", rest.has("tests"));
        // The package parses once tests are removed too.
        assertEquals("Bird calls", ProjectBundle.parse(AppTestSuite.extract(extracted.packageJson).packageJson).name);
        BuildReport report = extracted.report;
        assertEquals(2, report.done.size());
        assertEquals(1, report.notDone.size());
        assertEquals("Added a Listen button that shows how loud the sound is.\n\nDone:\n• Listen button on the first screen\n• Loudness shown while listening\n\n"
                + "Couldn't do:\n• Name the bird from its call: PUB apps get the frequencies and levels of a sound, never the sound itself, and PUB has no sound recognition", report.toText());
    }

    @Test public void aMissingOrUnusableReportNeverFailsTheBuild() {
        BuildReport.Extracted none = BuildReport.extract(PACKAGE + "}");
        assertNull(none.report);
        assertEquals(PACKAGE + "}", none.packageJson);
        for (String report : List.of("\"done\"", "[]", "5", "null", "{}", "{\"summary\":\"  \",\"done\":[],\"notDone\":[]}", "{\"summary\":7,\"done\":\"x\"}")) {
            BuildReport.Extracted extracted = BuildReport.extract(PACKAGE + ",\"report\":" + report + "}");
            assertNull(report, extracted.report);
            assertEquals("Bird calls", ProjectBundle.parse(extracted.packageJson).name);
        }
        // Not JSON, or not an object: returned unchanged for the package parser to reject.
        for (String text : List.of("Sorry, I can't.", "[]", "{")) {
            assertEquals(text, BuildReport.extract(text).packageJson);
            assertNull(BuildReport.extract(text).report);
        }
        assertNull(BuildReport.extract(null).report);
    }

    @Test public void entriesAreCleanedShortenedAndBounded() {
        StringBuilder done = new StringBuilder();
        for (int i = 0; i < 20; i++) done.append(i > 0 ? "," : "").append("\"Item ").append(i).append("\"");
        String response = PACKAGE + ",\"report\":{\"summary\":\"" + "s".repeat(900) + "\",\"done\":[" + done + ",\"\",5],"
                + "\"notDone\":[\"Plain gap\",{\"what\":\"A\\u0000B\",\"why\":\"" + "w".repeat(500) + "\"},{\"why\":\"No what\"},7],\"mood\":\"fine\"}}";
        BuildReport report = BuildReport.extract(response).report;
        assertEquals(BuildReport.MAX_SUMMARY, report.summary.length());
        assertEquals(BuildReport.MAX_DONE, report.done.size());
        assertEquals(2, report.notDone.size());
        assertEquals("Plain gap", report.notDone.get(0).what);
        assertEquals("", report.notDone.get(0).why);
        assertEquals("A B", report.notDone.get(1).what);
        assertEquals(BuildReport.MAX_ITEM, report.notDone.get(1).why.length());
        assertTrue(report.toText().contains("\n• Plain gap\n"));
        // An oversized report is ignored rather than trusted in part.
        String huge = PACKAGE + ",\"report\":{\"summary\":\"" + "h".repeat(BuildReport.MAX_JSON_CHARS) + "\"}}";
        assertNull(BuildReport.extract(huge).report);
    }

    @Test public void hostReportsFormatLikeModelReports() {
        BuildReport report = BuildReport.of("Updated.", List.of("Bigger total"), List.of(new String[]{"Sync", "No network"}, new String[]{"Widgets"}));
        assertEquals("Updated.\n\nDone:\n• Bigger total\n\nCouldn't do:\n• Sync: No network\n• Widgets", report.toText());
        assertEquals("Couldn't do:\n• Sync: No network", BuildReport.of("", List.of(), List.<String[]>of(new String[]{"Sync", "No network"})).toText());
        assertThrows(IllegalArgumentException.class, () -> BuildReport.of(" ", List.of(), List.of()));
    }
}
