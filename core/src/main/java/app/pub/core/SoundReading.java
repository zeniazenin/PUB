package app.pub.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * One microphone reading as an app receives it: the low fundamental ({@link PitchDetector}) and the spectrum
 * ({@link SoundAnalyzer}) of the same moment. Apps get these numbers and nothing else: no samples, no recording.
 */
public final class SoundReading {
    /** The band in which {@link PitchDetector} looks for a fundamental. */
    public static final double PITCH_MIN_HZ = 65, PITCH_MAX_HZ = 400;
    /** Samples in the frame each reading is measured from, and how far the frame advances between readings. */
    public static final int FRAME = 4096, HOP = SoundAnalyzer.WINDOW;

    public final PitchDetector.Result pitch;
    public final SoundAnalyzer.Result spectrum;

    public SoundReading(PitchDetector.Result pitch, SoundAnalyzer.Result spectrum) { this.pitch = pitch; this.spectrum = spectrum; }

    /**
     * Adds the reading's fields to a {@code pitch} event. hz, confidence and rms are as they always were; the spectrum
     * fields are rounded (0.1 Hz, 0.001 of the level scale) to keep the 20-odd events a second small, and anything not
     * finite is sent as 0 so a script can always parse the event.
     */
    public void writeTo(JsonObject event) {
        event.addProperty("hz", finite(pitch.hz));
        event.addProperty("confidence", finite(pitch.confidence));
        event.addProperty("rms", finite(pitch.rms));
        event.addProperty("peakHz", round(spectrum.peakHz, 10));
        event.addProperty("peakLevel", round(spectrum.peakLevel, 1000));
        event.addProperty("peakShare", round(spectrum.peakShare, 1000));
        JsonArray bands = new JsonArray();
        for (double band : spectrum.bands) bands.add(round(band, 1000));
        event.add("bands", bands);
    }

    /**
     * The range a {@code microphone.start} effect asks the strongest frequency to be searched in: its optional
     * {@code peakRange:[fromHz,toHz]}, or null for the whole range. Anything else in that field is rejected.
     */
    public static double[] peakRange(JsonObject effect) {
        JsonElement field = effect.get("peakRange");
        if (field == null) return null;
        if (!field.isJsonArray() || field.getAsJsonArray().size() != 2) throw new IllegalArgumentException("peakRange must be [fromHz,toHz]");
        double[] range = new double[2];
        for (int i = 0; i < 2; i++) {
            JsonElement value = field.getAsJsonArray().get(i);
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("peakRange must be [fromHz,toHz]");
            range[i] = value.getAsDouble();
        }
        if (!SoundAnalyzer.validPeakRange(range[0], range[1])) throw new IllegalArgumentException("Unsupported peakRange");
        return range;
    }

    private static double finite(double value) { return Double.isFinite(value) ? value : 0; }

    private static double round(double value, int steps) { return Double.isFinite(value) ? Math.round(value * steps) / (double) steps : 0; }
}
