package app.pub.core;

import app.pub.core.ModelRouting.Role;
import java.util.List;
import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class ModelRoutingTest {
    private static final List<String> CATALOG = List.of("a", "b", "c");

    @Test public void theUsersChoiceWinsThenTheAgentsThenTheSelectedModel() {
        assertEquals("b", ModelRouting.resolve(Role.BUILD, Map.of("build", "b"), "c", "a", true, CATALOG));
        assertEquals("c", ModelRouting.resolve(Role.BUILD, Map.of("plan", "b"), "c", "a", true, CATALOG));
        assertEquals("a", ModelRouting.resolve(Role.BUILD, Map.of(), null, "a", true, CATALOG));
        assertEquals("The agent cannot override a model the user selected", "a", ModelRouting.resolve(Role.BUILD, Map.of(), "c", "a", false, CATALOG));
        assertEquals("Models the account does not have are ignored", "a", ModelRouting.resolve(Role.BUILD, Map.of("build", "gone"), "invented", "a", true, CATALOG));
    }

    @Test public void aRefusedModelIsReplacedOnlyWhenTheChoiceIsAutomatic() {
        assertEquals("a", ModelRouting.fallback(Role.BUILD, Map.of(), "c", "a", true, CATALOG, List.of("c")));
        assertEquals("b", ModelRouting.fallback(Role.BUILD, Map.of(), "a", "a", true, CATALOG, List.of("a")));
        assertEquals("c", ModelRouting.fallback(Role.BUILD, Map.of(), "a", "a", true, CATALOG, List.of("a", "b")));
        assertNull(ModelRouting.fallback(Role.BUILD, Map.of(), "a", "a", true, CATALOG, CATALOG));
        assertNull(ModelRouting.fallback(Role.BUILD, Map.of(), "a", "a", false, CATALOG, List.of()));
        assertNull(ModelRouting.fallback(Role.BUILD, Map.of("build", "b"), "b", "a", true, CATALOG, List.of()));
    }

    @Test public void theRecordDescribesWhatHappenedAndSurvivesStorage() {
        ModelRouting.Record record = new ModelRouting.Record();
        assertEquals("", record.describe("a"));
        record.request(Role.BUILD, "a", true, 20_000); record.request(Role.BUILD, "a", true, 40_000); record.request(Role.BUILD, "a", false, 5);
        record.request(Role.RESEARCH, "a", true, 7_000);
        record.build("a", true); record.build("a", false);
        String text = "research: 1 done, 7 s on average; build: 2 done, 30 s on average, 1 refused, 1 of 2 passed every check at once";
        assertEquals(text, record.describe("a"));
        assertEquals(text, ModelRouting.Record.parse(record.toJson()).describe("a"));
        for (String bad : new String[]{null, "", "[]", "{\"a\":{}}", "x"}) assertEquals("{}", ModelRouting.Record.parse(bad).toJson());
        for (int i = 0; i < 200; i++) record.request(Role.PLAN, "m".repeat(190) + i, true, 3_600_000);
        assertEquals("A full record can still be read", record.toJson(), ModelRouting.Record.parse(record.toJson()).toJson());
    }

    @Test public void aDecisionCarriesOnlyUsableModelChoices() {
        AgentDecision decision = AgentDecision.parseModelOutput("{\"action\":\"build\",\"models\":{\"build\":\"b\",\"lead\":\"c\",\"cook\":\"c\",\"plan\":\"\",\"review\":{}}}");
        assertEquals(Map.of("build", "b"), decision.models);
        assertEquals(Map.of("build", "b"), decision.asBuild().models);
        assertTrue(AgentDecision.parseModelOutput("{\"action\":\"build\",\"models\":[]}").models.isEmpty());
        assertTrue(AgentDecision.defaultBuild().models.isEmpty());
    }
}
