package app.pub.core;
import org.junit.Test;

public class UiPacketTest {
    @Test(expected=IllegalArgumentException.class) public void malformedOptionalBooleanRejected() { UiPacket.parse("{\"ui\":{\"type\":\"meter\",\"value\":0,\"active\":{}}}"); }
    @Test(expected=IllegalArgumentException.class) public void nestedJsonRejectedBeforeTreeParsing() {
        String array="0";
        for(int i=0;i<1000;i++) array="["+array+"]";
        UiPacket.parse("{\"ui\":"+array+"}");
    }
    @Test(expected=IllegalArgumentException.class) public void unknownEffectRejected() {
        UiPacket.parse("{\"ui\":{\"type\":\"text\",\"text\":\"x\"},\"effects\":[{\"type\":\"camera.start\"}]}");
    }
    /** The former built-in tuner's settings.save effect is gone; apps persist through storage.save. */
    @Test(expected=IllegalArgumentException.class) public void legacySettingsSaveIsAnUnknownEffect() {
        UiPacket.parse("{\"ui\":{\"type\":\"text\",\"text\":\"x\"},\"effects\":[{\"type\":\"settings.save\",\"dropD\":true,\"reference\":440}]}");
    }
    @Test(expected=IllegalArgumentException.class) public void unknownNativeComponentRejected() { UiPacket.parse("{\"ui\":{\"type\":\"WebView\"}}"); }
    @Test(expected=IllegalArgumentException.class) public void invalidMeterRejected() { UiPacket.parse("{\"ui\":{\"type\":\"meter\",\"value\":1e100}}"); }
    /** A live bar chart: a spectrum of the microphone's bands, or a short history of readings. */
    @Test public void barsHoldUpToThirtyTwoFiniteLevelsAndADescription() {
        StringBuilder spectrum = new StringBuilder();
        for (int i = 0; i < SoundAnalyzer.BANDS; i++) spectrum.append(i == 0 ? "" : ",").append(i / 100.0);
        UiPacket.parse("{\"ui\":{\"type\":\"bars\",\"values\":[" + spectrum + "],\"description\":\"Spectrum, 125 Hz to 16 kHz\",\"mark\":9,\"startLabel\":\"125 Hz\",\"endLabel\":\"16 kHz\"}}");
        // Before the first reading there is nothing to draw yet; out-of-range levels are clamped when drawn.
        UiPacket.parse("{\"ui\":{\"type\":\"bars\",\"values\":[],\"description\":\"Level history\"}}");
        UiPacket.parse("{\"ui\":{\"type\":\"bars\",\"values\":[-0.2,1.3,0,1],\"description\":\"Levels\"}}");
        UiPacket.parse("{\"ui\":{\"type\":\"card\",\"action\":\"open\",\"children\":[{\"type\":\"bars\",\"values\":[0.5],\"description\":\"Levels\"}]}}");
        for (String invalid : new String[] {
                "{\"type\":\"bars\",\"description\":\"No values\"}",
                "{\"type\":\"bars\",\"values\":0.5,\"description\":\"Not an array\"}",
                "{\"type\":\"bars\",\"values\":[0.5]}",
                "{\"type\":\"bars\",\"values\":[0.5],\"description\":\"  \"}",
                // JSON.stringify turns NaN and Infinity into null.
                "{\"type\":\"bars\",\"values\":[0.5,null],\"description\":\"A NaN level\"}",
                "{\"type\":\"bars\",\"values\":[\"0.5\"],\"description\":\"Text\"}",
                "{\"type\":\"bars\",\"values\":[1e9],\"description\":\"Absurd\"}",
                "{\"type\":\"bars\",\"values\":[0.5],\"description\":\"Mark\",\"mark\":\"2\"}",
                "{\"type\":\"bars\",\"values\":[0.5],\"description\":\"Label\",\"startLabel\":\"" + "x".repeat(UiPacket.MAX_BARS_LABEL + 1) + "\"}",
                "{\"type\":\"bars\",\"values\":[" + "0,".repeat(UiPacket.MAX_BARS) + "0],\"description\":\"Too many\"}"}) {
            try { UiPacket.parse("{\"ui\":" + invalid + "}"); org.junit.Assert.fail("Accepted " + invalid); }
            catch (RuntimeException expected) { /* rejected */ }
        }
    }
    @Test(expected=IllegalArgumentException.class) public void excessiveDepthRejected() {
        String node="{\"type\":\"text\",\"text\":\"x\"}";
        for(int i=0;i<12;i++) node="{\"type\":\"column\",\"children\":["+node+"]}";
        UiPacket.parse("{\"ui\":"+node+"}");
    }
    private static String input(String fields) { return "{\"ui\":{\"type\":\"input\",\"label\":\"Note\",\"action\":\"note\"," + fields + "}}"; }
    private static String text(String style, int length) { return "{\"ui\":{\"type\":\"text\",\"style\":\"" + style + "\",\"text\":\"" + "x".repeat(length) + "\"}}"; }
    @Test public void multilineInputsHoldLongerTextWithKeyboardAndVoiceOptions() {
        UiPacket.parse(input("\"value\":\"" + "x".repeat(UiPacket.MAX_MULTILINE_VALUE) + "\",\"multiline\":true,\"voice\":true"));
        UiPacket.parse(input("\"value\":\"12.5\",\"keyboard\":\"decimal\""));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> UiPacket.parse(input("\"value\":\"" + "x".repeat(UiPacket.MAX_INPUT_VALUE + 1) + "\"")));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> UiPacket.parse(input("\"value\":\"" + "x".repeat(UiPacket.MAX_INPUT_VALUE + 1) + "\",\"multiline\":false")));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> UiPacket.parse(input("\"value\":\"\",\"multiline\":\"yes\"")));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> UiPacket.parse(input("\"value\":\"\",\"voice\":1")));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> UiPacket.parse(input("\"value\":\"\",\"keyboard\":\"emoji\"")));
    }
    @Test public void onlyParagraphTextHoldsLongReadingText() {
        UiPacket.parse(text("paragraph", UiPacket.MAX_PARAGRAPH));
        UiPacket.parse(text("body", UiPacket.MAX_TEXT));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> UiPacket.parse(text("body", UiPacket.MAX_TEXT + 1)));
        org.junit.Assert.assertThrows(IllegalArgumentException.class, () -> UiPacket.parse(text("paragraph", UiPacket.MAX_PARAGRAPH + 1)));
    }
}
