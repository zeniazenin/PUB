package app.pub.core;

import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class AgentMemoryTest {
    @Test public void notesAreAddedOnceForgottenAndStored() {
        AgentMemory memory = AgentMemory.EMPTY.plus("Uses metric units", 5).plus("Wants\nbig buttons", 6);
        assertSame("The same note again changes nothing", memory, memory.plus("uses  METRIC units.", 9));
        assertEquals("- [m1] Uses metric units\n- [m2] Wants big buttons", memory.toPromptText());
        AgentMemory read = AgentMemory.parse(memory.toJson());
        assertEquals(memory.toJson(), read.toJson());
        AgentMemory less = read.without("m1");
        assertEquals("- [m2] Wants big buttons", less.toPromptText());
        assertSame(less, less.without("m9"));
        assertEquals("m3", less.plus("Speaks Dutch", 7).notes.get(1).id);
        assertSame(AgentMemory.EMPTY, AgentMemory.parse(AgentMemory.EMPTY.toJson()));
    }

    @Test public void aFullMemoryRejectsInsteadOfDroppingNotes() {
        AgentMemory memory = AgentMemory.EMPTY;
        for (int i = 0; i < AgentMemory.MAX_NOTES; i++) memory = memory.plus(i + " " + "\u0001é\"".repeat(70), i);
        assertTrue(memory.toJson().length() <= AgentMemory.MAX_JSON_CHARS);
        AgentMemory full = memory;
        assertThrows(IllegalArgumentException.class, () -> full.plus("One more", 1));
        assertThrows(IllegalArgumentException.class, () -> AgentMemory.EMPTY.plus("  ", 1));
        assertThrows(IllegalArgumentException.class, () -> AgentMemory.EMPTY.plus("x".repeat(AgentMemory.MAX_TEXT + 1), 1));
    }

    @Test public void onlyTheUsersOwnWordsCountAsAQuote() {
        List<String> said = List.of("A bird journal", "Please always use metric units, thanks!");
        assertTrue(AgentMemory.quoted("always use  Metric units", said));
        assertTrue(AgentMemory.quoted("“metric units, thanks”", said));
        assertFalse(AgentMemory.quoted("always use imperial units", said));
        assertFalse("Not joined across messages", AgentMemory.quoted("journal please", said));
        assertFalse("Whole words only", AgentMemory.quoted("etric unit", said));
        assertFalse(AgentMemory.quoted("a", said));
        assertFalse(AgentMemory.quoted("", said));
    }

    @Test public void damagedFilesAreRejected() {
        for (String bad : new String[]{null, "", "[]", "{}", "{\"version\":2,\"notes\":[]}", "{\"version\":1,\"notes\":[],\"x\":1}",
                "{\"version\":1,\"notes\":[{\"id\":\"m0\",\"text\":\"a\",\"created\":1}]}", "{\"version\":1,\"notes\":[{\"id\":\"m1\",\"text\":\"\",\"created\":1}]}",
                "{\"version\":1,\"notes\":[{\"id\":\"m1\",\"text\":\"a\",\"created\":1},{\"id\":\"m1\",\"text\":\"b\",\"created\":1}]}"}) {
            assertThrows(String.valueOf(bad), IllegalArgumentException.class, () -> AgentMemory.parse(bad));
        }
    }
}
