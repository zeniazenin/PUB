package app.pub.core;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class ConversationTest {
    @Test public void keepsWhatWasSaidInOrderAndRoundTrips() {
        Conversation talk = Conversation.EMPTY.plusUser("  A bird call journal  ")
                .plusPub(Conversation.ASK, "Should it listen with the microphone, or take dictated notes?")
                .plusUser("Listen with the microphone")
                .plusPub(Conversation.BUILT, "Added a Listen button.\n\nCouldn't do:\n• Name the species: PUB apps get no raw audio");
        assertEquals(4, talk.size());
        assertEquals("A bird call journal", talk.turns.get(0).text);
        assertTrue(talk.turns.get(0).fromUser());
        assertEquals(List.of("A bird call journal", "Listen with the microphone"), talk.userMessages());
        assertEquals(Conversation.BUILT, talk.lastReply().kind);
        assertEquals("Listen with the microphone", talk.lastUserMessage());
        Conversation parsed = Conversation.parse(talk.toJson());
        assertEquals(talk.toJson(), parsed.toJson());
        assertSame(Conversation.EMPTY, Conversation.parse("[]"));
        // The user's turn is last: there is no reply to it yet.
        assertNull(talk.plusUser("And a notes field").lastReply());
        assertNull(Conversation.EMPTY.lastReply());
        assertNull(Conversation.EMPTY.lastUserMessage());
    }

    @Test public void blankTextAddsNothingAndControlCharactersAreRemoved() {
        assertSame(Conversation.EMPTY, Conversation.EMPTY.plusUser("   \n "));
        assertSame(Conversation.EMPTY, Conversation.EMPTY.plusPub(Conversation.ANSWER, null));
        Conversation talk = Conversation.EMPTY.plusUser("Line one\nLine\u0000two‮!");
        assertEquals("Line one\nLine two !", talk.turns.get(0).text);
        assertThrows(IllegalArgumentException.class, () -> Conversation.EMPTY.plusPub("message", "x"));
        assertThrows(IllegalArgumentException.class, () -> Conversation.EMPTY.plusPub("system", "x"));
    }

    @Test public void longTextIsShortenedAndTheFirstAndLatestTurnsSurviveTheBounds() {
        Conversation talk = Conversation.EMPTY.plusUser("The idea " + "x".repeat(9000));
        assertEquals(Conversation.MAX_USER_TEXT, talk.turns.get(0).text.length());
        assertTrue(talk.turns.get(0).text.endsWith("…"));
        talk = talk.plusPub(Conversation.BUILT, "y".repeat(5000));
        assertEquals(Conversation.MAX_PUB_TEXT, talk.turns.get(1).text.length());
        for (int i = 0; i < 100; i++) talk = talk.plusUser("Change " + i).plusPub(Conversation.BUILT, "Did change " + i);
        assertEquals(Conversation.MAX_TURNS, talk.size());
        assertTrue(talk.turns.get(0).text.startsWith("The idea"));
        assertEquals("Did change 99", talk.turns.get(talk.size() - 1).text);
        // The total is bounded too: long turns push out the middle, never the idea or the newest.
        Conversation big = Conversation.EMPTY.plusUser("First");
        for (int i = 0; i < 12; i++) big = big.plusUser(i + " " + "z".repeat(7000));
        int total = 0;
        for (Conversation.Turn turn : big.turns) total += turn.text.length();
        assertTrue(total <= Conversation.MAX_TOTAL_CHARS);
        assertEquals("First", big.turns.get(0).text);
        assertTrue(big.turns.get(big.size() - 1).text.startsWith("11 "));
        assertEquals(big.toJson(), Conversation.parse(big.toJson()).toJson());
        assertTrue(big.toJson().length() <= Conversation.MAX_JSON_CHARS);
    }

    @Test public void promptTextIsLabelledBoundedAndKeepsTheEnds() {
        Conversation talk = Conversation.EMPTY.plusUser("A bird call journal")
                .plusPub(Conversation.BUILT, "Built the journal.")
                .plusUser("Can it record?")
                .plusPub(Conversation.ANSWER, "No.")
                .plusUser("Add microphone input")
                .plusPub(Conversation.UNCHANGED, "Nothing changed.")
                .plusPub(Conversation.ASK, "Dictation or listening?");
        String text = talk.toPromptText(4000);
        assertEquals("User: A bird call journal\nPUB built: Built the journal.\nUser: Can it record?\nPUB answered: No.\n"
                + "User: Add microphone input\nPUB changed nothing: Nothing changed.\nPUB asked: Dictation or listening?", text);
        assertEquals("", Conversation.EMPTY.toPromptText(4000));
        Conversation longer = Conversation.EMPTY.plusUser("The idea");
        for (int i = 0; i < 40; i++) longer = longer.plusUser("Change number " + i + " " + "w".repeat(200));
        String clipped = longer.toPromptText(1200);
        assertTrue(clipped.length() <= 1200);
        assertTrue(clipped.startsWith("User: The idea\n["));
        assertTrue(clipped.contains("earlier turns left out]"));
        assertTrue(clipped.contains("Change number 39"));
        assertFalse(clipped.contains("Change number 0 "));
        assertThrows(IllegalArgumentException.class, () -> talk.toPromptText(50));
    }

    @Test public void invalidStoredConversationsAreRejectedWithoutEchoingThem() {
        List<String> invalid = List.of("", "null", "{}", "[1]", "[[]]",
                "[{\"role\":\"user\",\"kind\":\"message\"}]",
                "[{\"role\":\"user\",\"kind\":\"message\",\"text\":\"\"}]",
                "[{\"role\":\"user\",\"kind\":\"message\",\"text\":5}]",
                "[{\"role\":\"user\",\"kind\":\"built\",\"text\":\"x\"}]",
                "[{\"role\":\"pub\",\"kind\":\"message\",\"text\":\"x\"}]",
                "[{\"role\":\"system\",\"kind\":\"message\",\"text\":\"x\"}]",
                "[{\"role\":\"user\",\"kind\":\"message\",\"text\":\"x\",\"extra\":\"y\"}]",
                "[{\"role\":\"user\",\"role\":\"pub\",\"kind\":\"message\",\"text\":\"x\"}]",
                "[{\"role\":\"user\",\"kind\":\"message\",\"text\":\" padded \"}]",
                "[{\"role\":\"user\",\"kind\":\"message\",\"text\":\"a\\u0000b\"}]",
                "[{\"role\":\"pub\",\"kind\":\"answer\",\"text\":\"" + "p".repeat(Conversation.MAX_PUB_TEXT + 1) + "\"}]",
                "[] []");
        for (String json : invalid) assertThrows(json, IllegalArgumentException.class, () -> Conversation.parse(json));
        assertThrows(IllegalArgumentException.class, () -> Conversation.parse(null));
        StringBuilder many = new StringBuilder("[");
        for (int i = 0; i <= Conversation.MAX_TURNS; i++) many.append(i > 0 ? "," : "").append("{\"role\":\"user\",\"kind\":\"message\",\"text\":\"x\"}");
        assertThrows(IllegalArgumentException.class, () -> Conversation.parse(many + "]"));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
                () -> Conversation.parse("[{\"role\":\"private-marker\",\"kind\":\"message\",\"text\":\"x\"}]"));
        assertFalse(error.getMessage().contains("private-marker"));
        assertNull(error.getCause());
    }

    @Test public void aQuestionKeepsItsFormOnlyWhileItIsTheLatestTurn() {
        AskSurface form = AskSurface.parse(AskGuide.EXAMPLE);
        Conversation asked = Conversation.EMPTY.plusUser("A bird app").plusAsk("Keep a journal, or play recorded calls?", form);
        assertEquals(Conversation.ASK, asked.lastReply().kind);
        assertEquals(form.toJson(), asked.lastReply().form);
        assertNull(asked.turns.get(0).form);
        // Stored and read back with the form.
        Conversation restored = Conversation.parse(asked.toJson());
        assertEquals(asked.toJson(), restored.toJson());
        assertEquals(form.toJson(), restored.lastReply().form);
        assertTrue(asked.toJson().length() <= Conversation.MAX_JSON_CHARS);
        // The model reads the question; the form is for the user.
        assertEquals("User: A bird app\nPUB asked: Keep a journal, or play recorded calls?", asked.toPromptText(4000));
        // Once anything follows, the question's text is what is remembered.
        Conversation answered = asked.plusUser("What should it do? Keep a journal");
        assertNull(answered.turns.get(1).form);
        assertFalse(answered.toJson().contains("form"));
        assertEquals("The earlier conversation is not changed", form.toJson(), asked.lastReply().form);
        assertNull(asked.plusPub(Conversation.ANSWER, "It can do both.").turns.get(1).form);
        // A question without a form is a question.
        Conversation plain = Conversation.EMPTY.plusUser("A bird app").plusAsk("Which one?", null);
        assertNull(plain.lastReply().form);
        assertEquals(plain.toJson(), Conversation.EMPTY.plusUser("A bird app").plusPub(Conversation.ASK, "Which one?").toJson());
    }

    @Test public void aStoredFormThatCannotBeReadIsDroppedAndTheConversationKept() {
        String form = AskSurface.parse(AskGuide.EXAMPLE).toJson();
        String user = "{\"role\":\"user\",\"kind\":\"message\",\"text\":\"A bird app\"}";
        String ask = "{\"role\":\"pub\",\"kind\":\"ask\",\"text\":\"Which one?\",\"form\":";
        java.util.function.Function<String, String> quoted = text -> new com.google.gson.JsonPrimitive(text).toString();
        // A form no longer in the catalog, not JSON at all, or far too long: the question stays.
        for (String broken : List.of(form.replace("ChoicePicker", "Image"), "{", "", "x".repeat(40_000))) {
            Conversation talk = Conversation.parse("[" + user + "," + ask + quoted.apply(broken) + "}]");
            assertEquals(2, talk.size());
            assertEquals("Which one?", talk.lastReply().text);
            assertNull(talk.lastReply().form);
        }
        // Not the latest turn, or not a question: the form is not kept.
        Conversation earlier = Conversation.parse("[" + user + "," + ask + quoted.apply(form) + "}," + user.replace("A bird app", "The first") + "]");
        assertEquals(3, earlier.size());
        assertNull(earlier.turns.get(1).form);
        Conversation answer = Conversation.parse("[" + user + "," + ask.replace("\"ask\"", "\"answer\"") + quoted.apply(form) + "}]");
        assertNull(answer.lastReply().form);
        // A form that is not text is still not a stored conversation.
        assertThrows(IllegalArgumentException.class, () -> Conversation.parse("[" + user + "," + ask + form + "}]"));
        // What is kept is the form's normal text, whatever spelling was stored.
        Conversation spaced = Conversation.parse("[" + user + "," + ask + quoted.apply(" " + AskGuide.EXAMPLE + " ") + "}]");
        assertEquals(form, spaced.lastReply().form);
    }
}
