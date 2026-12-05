package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class SoundAnalyzerTest {
    private static final int FRAME = 4096;
    /** A sine of amplitude 0.4 on the level scale: 1 + 20·log10(0.4) / 90. */
    private static final double LEVEL_04 = 1 + 20 * Math.log10(0.4) / 90;

    private static float[] tone(int rate, double hz, double amplitude) { return tone(rate, hz, amplitude, FRAME); }

    private static float[] tone(int rate, double hz, double amplitude, int length) {
        float[] samples = new float[length];
        for (int i = 0; i < length; i++) samples[i] = (float) (amplitude * Math.sin(2 * Math.PI * hz * i / rate + 0.7));
        return samples;
    }

    private static int loudest(double[] bands) {
        int best = 0;
        for (int i = 1; i < bands.length; i++) if (bands[i] > bands[best]) best = i;
        return best;
    }

    private static int bandOf(double hz) {
        return (int) Math.round(SoundAnalyzer.BANDS_PER_OCTAVE * Math.log(hz / SoundAnalyzer.FIRST_BAND_HZ) / Math.log(2));
    }

    @Test public void findsASteadyToneAcrossTheWholeRangeAtBothRates() {
        for (int rate : new int[] {44100, 48000}) {
            SoundAnalyzer analyzer = new SoundAnalyzer(rate);
            // Bird calls, whistles, high instrument notes and the notes just above the tuner's 400 Hz, on and between bins.
            for (double hz : new double[] {100, 101.3, 110, 150, 261.63, 440, 659.26, 987.77, 1000, 1760, 2349.3, 3520, 4186, 5000, 6543.2, 8000, 10000, 12345, 15000, 15900, 16000}) {
                SoundAnalyzer.Result result = analyzer.analyze(tone(rate, hz, 0.4));
                // Within 1 Hz or 0.05%, whichever is larger (a twentieth of a semitone is 0.29%).
                assertEquals("Peak at " + hz + " Hz, " + rate, hz, result.peakHz, Math.max(1, hz * 0.0005));
                assertEquals("Level at " + hz, LEVEL_04, result.peakLevel, 0.01);
                assertTrue("A pure tone is nearly all of the sound at " + hz + ": " + result.peakShare, result.peakShare > 0.97);
            }
        }
    }

    @Test public void theBandsShowWhereTheSoundIs() {
        assertEquals(22, SoundAnalyzer.BANDS);
        assertEquals(1000, SoundAnalyzer.bandCenterHz(9), 1e-9);
        assertEquals(16000, SoundAnalyzer.LAST_BAND_HZ, 1e-6);
        for (int rate : new int[] {44100, 48000}) {
            SoundAnalyzer analyzer = new SoundAnalyzer(rate);
            for (int band = 6; band < SoundAnalyzer.BANDS; band++) {
                double[] bands = analyzer.analyze(tone(rate, SoundAnalyzer.bandCenterHz(band), 0.4)).bands;
                assertEquals(SoundAnalyzer.BANDS, bands.length);
                assertEquals("Loudest band for band " + band, band, loudest(bands));
                assertEquals(LEVEL_04, bands[band], 0.01);
                // Two bands away the tone is at least 40 dB down.
                for (int other = 0; other < bands.length; other++) if (Math.abs(other - band) >= 2) assertTrue(bands[other] < bands[band] - 40 / 90.0);
            }
            // Below about 500 Hz a band is narrower than the analysis can resolve: the tone lands in its band or a neighbour.
            for (int band = 0; band < 6; band++) {
                double[] bands = analyzer.analyze(tone(rate, SoundAnalyzer.bandCenterHz(band), 0.4)).bands;
                assertTrue("Band " + band, Math.abs(loudest(bands) - band) <= 1);
                assertTrue(bands[band] > LEVEL_04 - 0.08);
            }
        }
    }

    @Test public void twoTonesBothShowAndTheLouderOneIsThePeak() {
        SoundAnalyzer analyzer = new SoundAnalyzer(48000);
        float[] low = tone(48000, 500, 0.05), high = tone(48000, 4000, 0.3), both = new float[FRAME];
        for (int i = 0; i < FRAME; i++) both[i] = low[i] + high[i];
        SoundAnalyzer.Result result = analyzer.analyze(both);
        assertEquals(4000, result.peakHz, 2);
        assertEquals(1 + 20 * Math.log10(0.3) / 90, result.bands[bandOf(4000)], 0.01);
        assertEquals(1 + 20 * Math.log10(0.05) / 90, result.bands[bandOf(500)], 0.01);
        assertTrue(result.peakShare > 0.9 && result.peakShare < 0.99);
    }

    /**
     * Rumble, hum and anything else outside the range is not a frequency in it: the loudest bin of the range is then only
     * the skirt of that sound and must not be reported as a clear tone.
     */
    @Test public void aLoudSoundOutsideTheRangeIsNotReportedAsAToneInsideIt() {
        for (int rate : new int[] {44100, 48000}) {
            SoundAnalyzer whole = new SoundAnalyzer(rate), birds = new SoundAnalyzer(rate, 1000, 9000);
            for (double hz = 20; hz <= 98; hz += 0.5) assertNoPeak(whole.analyze(tone(rate, hz, 0.4)), hz, rate);
            for (double hz = 16100; hz <= rate / 2.0 - 200; hz += 37) assertNoPeak(whole.analyze(tone(rate, hz, 0.4)), hz, rate);
            for (double hz = 500; hz <= 998; hz += 2.5) assertNoPeak(birds.analyze(tone(rate, hz, 0.4)), hz, rate);
            for (double hz = 9002; hz <= 12000; hz += 7.5) assertNoPeak(birds.analyze(tone(rate, hz, 0.4)), hz, rate);
            // The bands are not narrowed: the sound is still there for an app that looks.
            assertEquals(LEVEL_04, birds.analyze(tone(rate, 500, 0.4)).bands[bandOf(500)], 0.01);
        }
    }

    private static void assertNoPeak(SoundAnalyzer.Result result, double hz, int rate) {
        assertEquals("Peak for a " + hz + " Hz tone at " + rate, 0, result.peakHz, 0);
        assertEquals(0, result.peakLevel, 0);
        assertEquals(0, result.peakShare, 0);
    }

    /** Outdoors a bird is rarely the loudest thing: an app names the range it listens in. */
    @Test public void aQuietCallIsFoundUnderALouderLowSoundWhenTheAppNamesItsRange() {
        for (int rate : new int[] {44100, 48000}) {
            float[] voice = tone(rate, 200, 0.1), bird = tone(rate, 3500, 0.01), both = new float[FRAME];
            for (int i = 0; i < FRAME; i++) both[i] = voice[i] + bird[i];
            // Everywhere, the louder sound is the peak and the call shows only in its band.
            SoundAnalyzer.Result everywhere = new SoundAnalyzer(rate).analyze(both);
            assertEquals(200, everywhere.peakHz, 1);
            assertEquals(1 + 20 * Math.log10(0.01) / 90, everywhere.bands[bandOf(3500)], 0.01);
            // In the app's range the call is the peak, at its own level, and it is a clear tone there.
            SoundAnalyzer.Result inRange = new SoundAnalyzer(rate, 1000, 9000).analyze(both);
            assertEquals(3500, inRange.peakHz, 2);
            assertEquals(1 + 20 * Math.log10(0.01) / 90, inRange.peakLevel, 0.01);
            assertTrue("Share " + inRange.peakShare, inRange.peakShare > 0.95);
            assertArrayEquals(everywhere.bands, inRange.bands, 0);
        }
    }

    @Test public void anAppMayNarrowThePeakRangeOnlyWithinWhatIsMeasured() {
        assertTrue(SoundAnalyzer.validPeakRange(100, 16000));
        assertTrue(SoundAnalyzer.validPeakRange(1000, 9000));
        assertTrue(SoundAnalyzer.validPeakRange(400, 500));
        for (double[] range : new double[][] {{99, 16000}, {100, 16001}, {400, 499}, {9000, 1000}, {Double.NaN, 9000}, {1000, Double.POSITIVE_INFINITY}}) {
            assertFalse(SoundAnalyzer.validPeakRange(range[0], range[1]));
            try { new SoundAnalyzer(48000, range[0], range[1]); fail("Accepted " + range[0] + ".." + range[1]); }
            catch (IllegalArgumentException expected) { /* rejected */ }
        }
        // The start effect: no field means everywhere; a valid pair is the range; anything else is rejected.
        assertNull(SoundReading.peakRange(JsonParser.parseString("{\"type\":\"microphone.start\"}").getAsJsonObject()));
        assertArrayEquals(new double[] {1000, 9000}, SoundReading.peakRange(JsonParser.parseString("{\"type\":\"microphone.start\",\"peakRange\":[1000,9000]}").getAsJsonObject()), 0);
        String ui = "{\"ui\":{\"type\":\"text\",\"text\":\"x\"},\"effects\":[";
        UiPacket.parse(ui + "{\"type\":\"microphone.start\"}]}");
        UiPacket.parse(ui + "{\"type\":\"microphone.start\",\"peakRange\":[1000,9000]}]}");
        for (String invalid : new String[] {"[1000]", "[1000,9000,1]", "\"1000-9000\"", "[\"1000\",9000]", "[null,9000]", "[50,9000]", "[1000,20000]", "[1000,1050]", "{\"from\":1000}"}) {
            try { UiPacket.parse(ui + "{\"type\":\"microphone.start\",\"peakRange\":" + invalid + "}]}"); fail("Accepted " + invalid); }
            catch (RuntimeException expected) { /* rejected */ }
        }
    }

    /** The peak is the strongest component, which for a voice or an instrument can be an overtone, not the note. */
    @Test public void theStrongestOvertoneIsThePeakWhileThePitchDetectorFindsTheNote() {
        float[] note = new float[FRAME];
        for (int i = 0; i < FRAME; i++) {
            double phase = 2 * Math.PI * 196 * i / 48000;
            note[i] = (float) (.12 * Math.sin(phase) + .35 * Math.sin(2 * phase) + .18 * Math.sin(3 * phase));
        }
        assertEquals(392, new SoundAnalyzer(48000).analyze(note).peakHz, 1);
        assertEquals(196, new PitchDetector(48000, FRAME, 65, 400).detect(note).hz, 1);
    }

    @Test public void aFaintHighToneIsFoundAlthoughThePitchDetectorCallsItSilence() {
        // Amplitude 0.002 is -54 dB: under the pitch detector's silence threshold (rms 0.004).
        float[] faint = tone(48000, 3500, 0.002);
        PitchDetector.Result pitch = new PitchDetector(48000, FRAME, 65, 400).detect(faint);
        assertEquals(0, pitch.hz, 0);
        assertTrue(pitch.rms < 0.004);
        SoundAnalyzer.Result result = new SoundAnalyzer(48000).analyze(faint);
        assertEquals(3500, result.peakHz, 2);
        assertEquals(1 + 20 * Math.log10(0.002) / 90, result.peakLevel, 0.01);
        // And in steady hiss 20 dB louder overall, the tone is still the peak, with a small share.
        Random random = new Random(7);
        float[] noisy = new float[FRAME];
        for (int i = 0; i < FRAME; i++) noisy[i] = (float) (faint[i] * 10 + random.nextGaussian() * 0.02);
        SoundAnalyzer.Result inNoise = new SoundAnalyzer(48000).analyze(noisy);
        assertEquals(3500, inNoise.peakHz, 3);
        assertTrue(inNoise.peakShare > 0.3 && inNoise.peakShare < 0.9);
    }

    @Test public void hissHasNoDominantFrequencyAndFillsTheBandsEvenly() {
        Random random = new Random(42);
        float[] noise = new float[FRAME];
        for (int i = 0; i < FRAME; i++) noise[i] = (float) (random.nextGaussian() * 0.1);
        SoundAnalyzer.Result result = new SoundAnalyzer(48000).analyze(noise);
        assertTrue("Share " + result.peakShare, result.peakShare < 0.08);
        // White noise has equal power per hertz, so each third-octave band up is about 1 dB (0.011) louder.
        for (int band = 8; band < SoundAnalyzer.BANDS; band++) {
            assertTrue(result.bands[band] > 0.4 && result.bands[band] < 0.85);
            assertTrue(Math.abs(result.bands[band] - result.bands[band - 1]) < 0.06);
        }
        assertTrue(result.bands[SoundAnalyzer.BANDS - 1] > result.bands[8]);
    }

    @Test public void silenceAndAConstantOffsetAreZeroAndEveryValueIsFinite() {
        SoundAnalyzer analyzer = new SoundAnalyzer(44100);
        float[] offset = new float[FRAME];
        java.util.Arrays.fill(offset, 0.25f);
        float[] clipped = new float[FRAME];
        for (int i = 0; i < FRAME; i++) clipped[i] = i % 2 == 0 ? 1f : -1f;
        for (float[] frame : new float[][] {new float[FRAME], offset, clipped, tone(44100, 21000, 1), tone(44100, 20, 1), new float[SoundAnalyzer.WINDOW]}) {
            SoundAnalyzer.Result result = analyzer.analyze(frame);
            for (double value : new double[] {result.peakHz, result.peakLevel, result.peakShare}) assertTrue(Double.isFinite(value) && value >= 0);
            assertTrue(result.peakLevel <= 1 && result.peakShare <= 1 && result.peakHz <= SoundAnalyzer.PEAK_MAX_HZ + 24);
            for (double band : result.bands) assertTrue(Double.isFinite(band) && band >= 0 && band <= 1);
        }
        for (float[] frame : new float[][] {new float[FRAME], offset}) {
            SoundAnalyzer.Result result = analyzer.analyze(frame);
            assertEquals(0, result.peakHz, 0);
            assertEquals(0, result.peakLevel, 0);
            assertEquals(0, result.peakShare, 0);
            for (double band : result.bands) assertEquals(0, band, 0);
        }
        // A full-scale sine is the top of the scale.
        assertEquals(1, analyzer.analyze(tone(44100, 2000, 1)).peakLevel, 0.005);
    }

    @Test public void everyResultHasItsOwnArray() {
        SoundAnalyzer analyzer = new SoundAnalyzer(48000);
        SoundAnalyzer.Result first = analyzer.analyze(tone(48000, 2000, 0.4));
        double[] copy = first.bands.clone();
        SoundAnalyzer.Result second = analyzer.analyze(new float[FRAME]);
        assertNotSame(first.bands, second.bands);
        assertArrayEquals(copy, first.bands, 0);
    }

    /**
     * A 30 ms call arriving anywhere in the stream is seen at nearly its real level in some event, when the capture
     * delivers a 4096-sample frame every 2048 samples as MicrophoneCapture does.
     */
    @Test public void aShortCallIsNotLostBetweenEvents() {
        int rate = 48000, burst = rate * 30 / 1000, total = FRAME * 6;
        SoundAnalyzer analyzer = new SoundAnalyzer(rate);
        double worst = 1;
        for (int at = FRAME; at < FRAME + 2048; at += 97) {
            float[] stream = new float[total];
            for (int i = 0; i < burst; i++) stream[at + i] = (float) (0.4 * Math.sin(2 * Math.PI * 3000 * i / rate));
            double best = 0, heardHz = 0;
            for (int end = FRAME; end <= total; end += 2048) {
                SoundAnalyzer.Result result = analyzer.analyze(java.util.Arrays.copyOfRange(stream, end - FRAME, end));
                if (result.peakLevel > best) { best = result.peakLevel; heardHz = result.peakHz; }
            }
            assertEquals(3000, heardHz, 30);
            worst = Math.min(worst, best);
        }
        // A 30 ms burst fills part of a 43 ms window, so it reads a few dB under a steady tone, never tens of dB.
        assertTrue("Worst level " + worst + " against " + LEVEL_04, worst > LEVEL_04 - 8 / 90.0);
    }

    @Test public void theEventCarriesTheOldFieldsUnchangedAndTheSpectrumRounded() {
        float[] samples = tone(48000, 2349.3, 0.4);
        PitchDetector.Result pitch = new PitchDetector(48000, FRAME, 65, 400).detect(samples);
        JsonObject event = new JsonObject();
        event.addProperty("type", "pitch");
        new SoundReading(pitch, new SoundAnalyzer(48000).analyze(samples)).writeTo(event);
        assertEquals(java.util.Set.of("type", "hz", "confidence", "rms", "peakHz", "peakLevel", "peakShare", "bands"), event.keySet());
        assertEquals(pitch.hz, event.get("hz").getAsDouble(), 0);
        assertEquals(pitch.confidence, event.get("confidence").getAsDouble(), 0);
        assertEquals(pitch.rms, event.get("rms").getAsDouble(), 0);
        assertEquals(2349.3, event.get("peakHz").getAsDouble(), 0.2);
        JsonArray bands = event.getAsJsonArray("bands");
        assertEquals(SoundAnalyzer.BANDS, bands.size());
        // Small enough for 20-odd events a second, and plain JSON numbers a script can parse.
        String text = event.toString();
        assertTrue(text.length() + " characters", text.length() < 400);
        assertFalse(text.contains("NaN") || text.contains("Infinity"));
        assertEquals(event, JsonParser.parseString(text));
        for (int i = 0; i < bands.size(); i++) {
            double value = bands.get(i).getAsDouble();
            assertEquals(value, Math.round(value * 1000) / 1000.0, 1e-12);
        }
        // A reading that is somehow not finite still gives a parseable event.
        JsonObject broken = new JsonObject();
        new SoundReading(new PitchDetector.Result(Double.NaN, Double.POSITIVE_INFINITY, Double.NaN),
            new SoundAnalyzer.Result(Double.NaN, Double.NEGATIVE_INFINITY, Double.NaN, new double[] {Double.NaN, 0.5})).writeTo(broken);
        assertEquals("{\"hz\":0.0,\"confidence\":0.0,\"rms\":0.0,\"peakHz\":0.0,\"peakLevel\":0.0,\"peakShare\":0.0,\"bands\":[0.0,0.5]}", broken.toString());
    }
}
