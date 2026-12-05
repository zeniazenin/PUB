package app.pub.core;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class BuildRepliesTest {
    private static final String BIRD_DECISION = "{\"action\":\"build\",\"reply\":\"I'll add a Listen button.\",\"requirements\":["
            + "{\"text\":\"Listen to bird calls with the microphone\",\"verdict\":\"partial\",\"note\":\"Shows the call's frequency and level; it cannot name the bird\"},"
            + "{\"text\":\"Mine bitcoin\",\"verdict\":\"impossible\",\"note\":\"Apps get 150 ms per event and never run in the background\"}],"
            + "\"research\":false,\"planUi\":true,\"directive\":\"Add a Listen button that shows live loudness.\"}";

    private static BuildReport report(String summary, List<String> done, List<String[]> notDone) { return BuildReport.of(summary, done, notDone); }

    @Test public void theBuildersReportIsTheReplyAndLimitsAreNeverLost() {
        AgentDecision decision = AgentDecision.parseModelOutput(BIRD_DECISION);
        // The builder accounted for what it could not do: its report is the whole reply.
        BuildReport full = report("Added a Listen button.", List.of("Listen button"), List.<String[]>of(new String[] {"Name the bird", "No raw audio"}));
        assertEquals(full.toText(), BuildReplies.built(decision, full, "Bird calls", true, false));
        // The builder named no gaps, but the lead agent found limits: the user still hears them.
        BuildReport rosy = report("Added a Listen button.", List.of("Listen button"), List.of());
        String reply = BuildReplies.built(decision, rosy, "Bird calls", true, false);
        assertTrue(reply.startsWith(rosy.toText()));
        assertTrue(reply.contains("Only partly: Listen to bird calls with the microphone. Shows the call's frequency"));
        assertTrue(reply.contains("Can't do: Mine bitcoin. Apps get 150 ms per event"));
        // Without a report the lead agent's own words are used, then a plain line.
        assertTrue(BuildReplies.built(decision, null, "Bird calls", true, false).startsWith("I'll add a Listen button.\n\nOnly partly:"));
        assertEquals("Updated Bird calls.", BuildReplies.built(AgentDecision.defaultBuild(), null, "Bird calls", true, false));
        assertEquals("Built Bird calls.", BuildReplies.built(AgentDecision.defaultBuild(), null, "Bird calls", false, false));
        assertEquals("Updated Bird calls.\n\n" + BuildReplies.LABEL_ONLY, BuildReplies.built(AgentDecision.defaultBuild(), null, "Bird calls", true, true));
    }

    @Test public void anUnchangedAppIsSaidPlainlyWithTheBestReasonAvailable() {
        AgentDecision decision = AgentDecision.parseModelOutput(BIRD_DECISION);
        BuildReport gaps = report("Nothing to change.", List.of(), List.<String[]>of(new String[] {"Microphone input", "It is already there"}, new String[] {"Bird names", ""}));
        assertEquals(BuildReplies.UNCHANGED + "\n\n• Microphone input: It is already there\n• Bird names", BuildReplies.unchanged(decision, gaps));
        // A report that claims work was done is not repeated for an app that did not change.
        BuildReport claims = report("Added a Listen button.", List.of("Listen button"), List.of());
        String reply = BuildReplies.unchanged(decision, claims);
        assertFalse(reply.contains("Added a Listen button"));
        assertTrue(reply.startsWith(BuildReplies.UNCHANGED + "\n\nOnly partly: Listen to bird calls"));
        assertEquals(BuildReplies.UNCHANGED + "\n\n" + BuildReplies.UNCHANGED_UNEXPLAINED, BuildReplies.unchanged(AgentDecision.defaultBuild(), null));
    }

    @Test public void reviewersAndRepairsSeeEverythingTheUserAskedFor() {
        Conversation talk = Conversation.EMPTY.plusUser("A bird call journal").plusPub(Conversation.BUILT, "Built Bird calls.")
                .plusUser("Add microphone input").plusPub(Conversation.UNCHANGED, "I didn't change the app.");
        // One request is passed on as it is.
        assertEquals("A counter", BuildReplies.userInstructions(null, Conversation.EMPTY, "A counter"));
        assertEquals("A counter", BuildReplies.userInstructions("A counter", Conversation.EMPTY.plusUser("A counter"), "A counter"));
        // Several are numbered oldest first, PUB's replies are not instructions, and the latest is marked.
        assertEquals("1. A bird call journal\n2. Add microphone input\n3. (latest) Let it listen to birds with the microphone",
                BuildReplies.userInstructions("A bird call journal", talk, "Let it listen to birds with the microphone"));
        // A repeated instruction moves to the end as the latest.
        assertEquals("1. A bird call journal\n2. (latest) Add microphone input", BuildReplies.userInstructions(null, talk, "Add microphone input"));
        // Past the limit the first request and the latest survive, and what was dropped is counted.
        Conversation many = Conversation.EMPTY.plusUser("A bird call journal");
        for (int i = 0; i < 30; i++) many = many.plusUser("Change " + i + " " + "x".repeat(150));
        String clipped = BuildReplies.userInstructions(null, many, "Make the Listen button bigger", 1000);
        assertTrue(clipped.length() <= 1000);
        assertTrue(clipped.startsWith("1. A bird call journal\n["));
        assertTrue(clipped.contains(" earlier instructions left out]"));
        assertTrue(clipped.endsWith("(latest) Make the Listen button bigger"));
        assertEquals("", BuildReplies.userInstructions(null, Conversation.EMPTY, " "));
    }

    @Test public void aNewAppsFirstRequestIncludesWhatLedToIt() {
        assertEquals("A counter", BuildReplies.firstRequest(Conversation.EMPTY, "A counter"));
        Conversation asked = Conversation.EMPTY.plusUser("A bird app").plusPub(Conversation.ASK, "Identify birds or keep a journal?");
        assertEquals("A bird app\n\nA journal with a Listen button", BuildReplies.firstRequest(asked, "A journal with a Listen button"));
        // Build it anyway: the message is already in the conversation and is not repeated.
        assertEquals("A bird app", BuildReplies.firstRequest(asked, "A bird app"));
        // Always within what a saved app's spec accepts, with the built request kept whole.
        Conversation longTalk = Conversation.EMPTY.plusUser("a".repeat(7000)).plusPub(Conversation.ASK, "Which?");
        String first = BuildReplies.firstRequest(longTalk, "b".repeat(3000));
        assertTrue(first.length() <= AppSpec.MAX_REQUEST);
        assertTrue(first.endsWith("\n\n" + "b".repeat(3000)));
        assertEquals(AppSpec.MAX_REQUEST, BuildReplies.firstRequest(longTalk, "c".repeat(AppSpec.MAX_REQUEST)).length());
    }

    @Test public void aPackageWithTheSameSourceAndAccessIsTheSameApp() {
        String source = "function dispatch(e){return JSON.stringify({ui:{type:'text',text:'Hi'},effects:[]});}";
        ProjectBundle app = ProjectBundle.parse("{\"name\":\"Bird calls\",\"description\":\"A journal\",\"capabilities\":[\"microphone.pitch\"],\"source\":\"" + source + "\"}");
        ProjectBundle reworded = ProjectBundle.parse("{\"name\":\"Bird Calls Pro\",\"description\":\"A journal with listening\",\"capabilities\":[\"microphone.pitch\"],\"source\":\"" + source + "\"}");
        ProjectBundle changed = ProjectBundle.parse("{\"name\":\"Bird calls\",\"description\":\"A journal\",\"capabilities\":[\"microphone.pitch\"],\"source\":\"" + source.replace("Hi", "Listening") + "\"}");
        ProjectBundle lessAccess = ProjectBundle.parse("{\"name\":\"Bird calls\",\"description\":\"A journal\",\"capabilities\":[],\"source\":\"" + source + "\"}");
        assertTrue(app.sameAppAs(app));
        assertTrue("A new name and description alone change nothing the app does", app.sameAppAs(reworded));
        assertFalse(app.sameAppAs(changed));
        assertFalse(app.sameAppAs(lessAccess));
    }
}
