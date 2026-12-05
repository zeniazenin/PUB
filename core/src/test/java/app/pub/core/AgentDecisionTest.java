package app.pub.core;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AgentDecisionTest {
    @Test public void readsABuildDecisionWithItsRequirementsAndBrief() {
        AgentDecision decision = AgentDecision.parseModelOutput("```json\n{\"action\":\"build\",\"reply\":\"I'll add a Listen button.\","
                + "\"requirements\":[{\"text\":\"Microphone input for bird calls\",\"verdict\":\"partial\",\"note\":\"Shows the frequency and level of a call; it cannot name the species\"},"
                + "{\"text\":\"Name the species\",\"verdict\":\"impossible\",\"note\":\"No raw audio or recognition\"},"
                + "{\"text\":\"Notes field\",\"verdict\":\"present\",\"note\":\"On the New entry screen\"},"
                + "{\"text\":\"Bigger title\",\"verdict\":\"FULL\"}],"
                + "\"research\":false,\"planUi\":true,\"directive\":\"Add a Listen button that starts the microphone and shows loudness.\"}\n```");
        assertTrue(decision.builds());
        assertEquals("I'll add a Listen button.", decision.reply);
        assertEquals(4, decision.requirements.size());
        assertEquals(AgentDecision.PARTIAL, decision.requirements.get(0).verdict);
        assertTrue(decision.requirements.get(0).buildable());
        assertFalse(decision.requirements.get(1).buildable());
        assertFalse(decision.requirements.get(2).buildable());
        assertEquals(AgentDecision.FULL, decision.requirements.get(3).verdict);
        assertEquals("", decision.requirements.get(3).note);
        assertFalse(decision.research);
        assertTrue(decision.planUi);
        assertEquals("Only partly: Microphone input for bird calls. Shows the frequency and level of a call; it cannot name the species\n"
                + "Can't do: Name the species. No raw audio or recognition", decision.limitsText());
        String prompt = decision.toPromptJson();
        assertTrue(prompt.startsWith("{\"task\":\"Add a Listen button"));
        assertTrue(prompt.contains("\"userInstructions\":[{\"instruction\":\"Microphone input for bird calls\",\"verdict\":\"partial\""));
        assertFalse("The reply is for the user, not the specialists", prompt.contains("I'll add a Listen button."));
    }

    @Test public void answersAndQuestionsNeedAReplyAndBuildNothing() {
        AgentDecision answer = AgentDecision.parseModelOutput("{\"action\":\"answer\",\"reply\":\"No. PUB apps cannot mine bitcoin: they have no network.\"}");
        assertFalse(answer.builds());
        assertEquals(AgentDecision.ANSWER, answer.action);
        assertEquals("", answer.limitsText());
        assertNull(answer.toPromptJson());
        AgentDecision ask = AgentDecision.parseModelOutput("{\"action\":\"ASK\",\"reply\":\"Dictated notes, or listening for sound?\"}");
        assertEquals(AgentDecision.ASK, ask.action);
        // Told to build anyway, a reply becomes a full build that keeps what the agent worked out.
        AgentDecision forced = answer.asBuild();
        assertTrue(forced.builds());
        assertTrue(forced.research);
        assertTrue(forced.planUi);
        assertEquals("The answer already given is not repeated as the build's reply", "", forced.reply);
        assertEquals(answer.requirements.size(), forced.requirements.size());
        assertSame(forced, forced.asBuild());
        for (String text : List.of("{\"action\":\"answer\"}", "{\"action\":\"ask\",\"reply\":\"  \"}", "{\"action\":\"answer\",\"reply\":5}")) {
            assertThrows(text, IllegalArgumentException.class, () -> AgentDecision.parseModelOutput(text));
        }
    }

    @Test public void aBuildWithNothingBuildableBecomesAnAnswer() {
        AgentDecision decision = AgentDecision.parseModelOutput("{\"action\":\"build\",\"reply\":\"PUB apps cannot mine bitcoin.\","
                + "\"requirements\":[{\"text\":\"Mine bitcoin\",\"verdict\":\"impossible\",\"note\":\"No network and 150 ms per event\"}]}");
        assertEquals(AgentDecision.ANSWER, decision.action);
        assertEquals("Can't do: Mine bitcoin. No network and 150 ms per event", decision.limitsText());
        // Without a reply there is nothing to say, so the build goes ahead and its report explains.
        AgentDecision silent = AgentDecision.parseModelOutput("{\"action\":\"build\",\"requirements\":[{\"text\":\"Mine bitcoin\",\"verdict\":\"impossible\"}]}");
        assertTrue(silent.builds());
        // One buildable instruction is enough to build.
        AgentDecision mixed = AgentDecision.parseModelOutput("{\"action\":\"build\",\"reply\":\"Partly.\","
                + "\"requirements\":[{\"text\":\"Mine bitcoin\",\"verdict\":\"impossible\"},{\"text\":\"Show a hash rate calculator\",\"verdict\":\"full\"}]}");
        assertTrue(mixed.builds());
    }

    @Test public void toleratesWhatAModelGetsSlightlyWrong() {
        AgentDecision decision = AgentDecision.parseModelOutput("{\"action\":\"build\",\"confidence\":0.9,\"research\":\"yes\",\"planUi\":null,"
                + "\"reply\":\"" + "r".repeat(3000) + "\",\"directive\":\"Line one\\u0000two\","
                + "\"requirements\":[\"just a string\",{\"text\":\"\",\"verdict\":\"full\"},{\"text\":\"Odd verdict\",\"verdict\":\"maybe\"},"
                + "{\"text\":\"" + "t".repeat(500) + "\",\"verdict\":\"full\",\"note\":7}]}");
        assertTrue(decision.builds());
        assertTrue("A flag that is not a boolean runs the specialist", decision.research);
        assertTrue(decision.planUi);
        assertEquals(AgentDecision.MAX_REPLY, decision.reply.length());
        assertEquals("Line one two", decision.directive);
        assertEquals(1, decision.requirements.size());
        assertEquals(AgentDecision.MAX_REQUIREMENT_TEXT, decision.requirements.get(0).text.length());
        StringBuilder many = new StringBuilder("{\"action\":\"build\",\"requirements\":[");
        for (int i = 0; i < 30; i++) many.append(i > 0 ? "," : "").append("{\"text\":\"R").append(i).append("\",\"verdict\":\"full\"}");
        assertEquals(AgentDecision.MAX_REQUIREMENTS, AgentDecision.parseModelOutput(many + "]}").requirements.size());
    }

    @Test public void unreadableOutputIsRejectedWithoutEchoingIt() {
        for (String text : List.of("", "Sure, I'll build that.", "[]", "{", "{\"action\":\"delete\"}", "{\"reply\":\"x\"}", "{\"action\":7}",
                "{".repeat(40) + "}".repeat(40), " ".repeat(AgentDecision.MAX_OUTPUT_CHARS + 1))) {
            assertThrows(text.length() > 60 ? "long" : text, IllegalArgumentException.class, () -> AgentDecision.parseModelOutput(text));
        }
        assertThrows(IllegalArgumentException.class, () -> AgentDecision.parseModelOutput(null));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> AgentDecision.parseModelOutput("{\"action\":\"private-marker\"}"));
        assertFalse(error.getMessage().contains("private-marker"));
        assertNull(error.getCause());
    }

    @Test public void theDefaultIsAFullBuildWithNothingToSay() {
        AgentDecision decision = AgentDecision.defaultBuild();
        assertTrue(decision.builds());
        assertTrue(decision.research);
        assertTrue(decision.planUi);
        assertEquals("", decision.reply);
        assertTrue(decision.requirements.isEmpty());
        assertNull(decision.toPromptJson());
    }

    @Test public void aQuestionMayCarryAFormAndABadFormNeverCostsTheQuestion() {
        String ask = "{\"action\":\"ask\",\"reply\":\"Keep a journal, or play recorded calls?\",\"requirements\":[],\"form\":";
        AgentDecision decision = AgentDecision.parseModelOutput(ask + AskGuide.EXAMPLE + "}");
        assertEquals(AgentDecision.ASK, decision.action);
        assertEquals("Keep a journal, or play recorded calls?", decision.reply);
        assertNotNull(decision.form);
        assertEquals(3, decision.form.items.size());
        assertNull("Built anyway, there is nothing left to answer", decision.asBuild().form);
        // A form outside the catalog, of another shape or of no shape at all: the question is asked in words.
        for (String form : List.of(AskGuide.EXAMPLE.replace("ChoicePicker", "Image"), AskGuide.EXAMPLE.replace("\"1.0\"", "\"v0.9\""),
                "{}", "[]", "null", "\"a form\"", "7", "{\"version\":\"1.0\",\"createSurface\":{\"surfaceId\":\"s\",\"components\":[{\"id\":\"root\"}]}}")) {
            AgentDecision plain = AgentDecision.parseModelOutput(ask + form + "}");
            assertEquals(form, AgentDecision.ASK, plain.action);
            assertEquals(form, "Keep a journal, or play recorded calls?", plain.reply);
            assertNull(form, plain.form);
        }
        // Only a question has a form.
        assertNull(AgentDecision.parseModelOutput("{\"action\":\"answer\",\"reply\":\"Yes.\",\"form\":" + AskGuide.EXAMPLE + "}").form);
        assertNull(AgentDecision.parseModelOutput("{\"action\":\"build\",\"reply\":\"\",\"form\":" + AskGuide.EXAMPLE + "}").form);
        assertNull(AgentDecision.parseModelOutput("{\"action\":\"ask\",\"reply\":\"Which one?\"}").form);
        assertNull(AgentDecision.defaultBuild().form);
        // A form still needs its question.
        assertThrows(IllegalArgumentException.class, () -> AgentDecision.parseModelOutput("{\"action\":\"ask\",\"reply\":\"\",\"form\":" + AskGuide.EXAMPLE + "}"));
    }
}
