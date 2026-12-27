package app.pub.core;

import java.util.HashSet;
import java.util.Set;
import org.junit.Test;
import static org.junit.Assert.*;

/** The published table of JavaScript support is what the engine really does. */
public class JsSupportTest {
    /** True when the snippet loads and sets r to true. */
    private static boolean works(String snippet) {
        try {
            ScriptEngine engine = new ScriptEngine();
            engine.load(snippet + "\nfunction dispatch(e) { return String(r === true); }");
            return engine.dispatch("{}").equals("true");
        } catch (RuntimeException | ScriptEngine.BudgetExceeded error) {
            return false;
        }
    }

    @Test public void everyEntryMatchesTheEngine() {
        Set<String> names = new HashSet<>();
        for (JsSupport.Feature feature : JsSupport.FEATURES) {
            assertTrue("Duplicate entry: " + feature.name, names.add(feature.name));
            assertEquals(feature.name, feature.works, works(feature.snippet));
            if (!feature.works) assertNotNull("An unsupported feature says what to write instead: " + feature.name, feature.note);
        }
    }

    @Test public void theTableListsBothSides() {
        String table = JsSupport.markdown();
        assertTrue(table.startsWith("Works:\n- let and const"));
        assertTrue(table.contains("\nDoes not work:\n- default parameter values"));
        assertTrue(table.contains("classes: class A {}. Syntax error."));
    }
}
