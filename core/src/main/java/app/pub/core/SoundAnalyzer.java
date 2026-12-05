package app.pub.core;

/**
 * What frequencies the newest microphone samples contain: the strongest one and a coarse spectrum. It complements
 * {@link PitchDetector}, which finds a low fundamental precisely; this finds where the energy is from
 * {@link #PEAK_MIN_HZ} to {@link #PEAK_MAX_HZ}, which is where birdsong, whistles and most instruments' upper notes are.
 * The strongest frequency can be searched in a narrower range, so that a louder sound outside it (wind, traffic and
 * voices are lower than most birdsong) does not take its place.
 * <p>
 * Each call analyses the end of the frame as two Hann windows of {@link #WINDOW} samples that overlap by half and keeps
 * the louder reading of the two, so a short sound is not lost between two events as long as the caller advances by at
 * most {@link #WINDOW} samples per call. Levels are on a decibel scale from 0 ({@link #FLOOR_DB} dB below the loudest
 * the microphone can register, or quieter) to 1 (a full-scale sine).
 * <p>
 * Not thread-safe: the work buffers are reused. Every {@link Result} owns its own array.
 */
public final class SoundAnalyzer {
    /** Samples per analysis window. */
    public static final int WINDOW = 2048;
    /** Third-octave bands: band i is centred on {@code FIRST_BAND_HZ * 2^(i / BANDS_PER_OCTAVE)}. */
    public static final int BANDS = 22, BANDS_PER_OCTAVE = 3;
    public static final double FIRST_BAND_HZ = 125;
    /** Centre of the last band (16,000 Hz). */
    public static final double LAST_BAND_HZ = bandCenterHz(BANDS - 1);
    /** The widest range searched for the strongest frequency, and the narrowest an app may ask for. */
    public static final double PEAK_MIN_HZ = 100, PEAK_MAX_HZ = 16000, PEAK_MIN_WIDTH_HZ = 100;
    /** The level scale: this many decibels below a full-scale sine reads 0. */
    public static final double FLOOR_DB = -90;
    /** Bins on each side of the strongest one that belong to it (the Hann window spreads a pure tone over them). */
    private static final int PEAK_HALF_WIDTH = 2;
    /** A tone exactly on an end of the range is estimated a fraction of a hertz to either side; it still counts. */
    private static final double EDGE_SLACK_HZ = 1;

    public static final class Result {
        /** The strongest frequency in the peak range, or 0 when nothing there stands out or reaches the bottom of the level scale. */
        public final double peakHz;
        /** How loud that frequency is, 0..1 on the level scale. */
        public final double peakLevel;
        /** The part of the sound's energy (within the peak range) that sits at the strongest frequency, 0..1: near 1 for a pure tone, near 0 for hiss. */
        public final double peakShare;
        /** Level of each band, 0..1 on the level scale; {@link #BANDS} entries, lowest band first. */
        public final double[] bands;
        Result(double peakHz, double peakLevel, double peakShare, double[] bands) {
            this.peakHz = peakHz; this.peakLevel = peakLevel; this.peakShare = peakShare; this.bands = bands;
        }
    }

    public static double bandCenterHz(int band) { return FIRST_BAND_HZ * Math.pow(2, band / (double) BANDS_PER_OCTAVE); }

    private final double binHz, scale, peakFromHz, peakToHz;
    private final int peakFrom, peakTo;
    private final double[] window = new double[WINDOW], cos = new double[WINDOW / 2], sin = new double[WINDOW / 2];
    private final double[] re = new double[WINDOW], im = new double[WINDOW], power = new double[WINDOW / 2];
    private final int[] reversed = new int[WINDOW];
    /** Band edges in bins: band b covers bandEdge[b]..bandEdge[b + 1], where bin k covers k - 0.5..k + 0.5. */
    private final double[] bandEdge = new double[BANDS + 1];

    /** Whether an app may ask for the strongest frequency between these two. */
    public static boolean validPeakRange(double fromHz, double toHz) {
        return Double.isFinite(fromHz) && Double.isFinite(toHz) && fromHz >= PEAK_MIN_HZ && toHz <= PEAK_MAX_HZ && toHz - fromHz >= PEAK_MIN_WIDTH_HZ;
    }

    public SoundAnalyzer(int sampleRate) { this(sampleRate, PEAK_MIN_HZ, PEAK_MAX_HZ); }

    /** Searches the strongest frequency between {@code peakFromHz} and {@code peakToHz}; the bands always cover everything. */
    public SoundAnalyzer(int sampleRate, double peakFromHz, double peakToHz) {
        if (sampleRate < 8000) throw new IllegalArgumentException("Unsupported sample rate");
        if (!validPeakRange(peakFromHz, peakToHz)) throw new IllegalArgumentException("Unsupported peak range");
        this.peakFromHz = peakFromHz; this.peakToHz = peakToHz;
        binHz = sampleRate / (double) WINDOW;
        double sumSquares = 0;
        for (int i = 0; i < WINDOW; i++) {
            // Periodic Hann: windows half a length apart add up to a constant, and the peak estimate below is exact for it.
            window[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / WINDOW);
            sumSquares += window[i] * window[i];
        }
        // Turns one bin's squared magnitude into power relative to a full-scale sine (whose mean square is 0.5).
        scale = 4 / (WINDOW * sumSquares);
        for (int i = 0; i < WINDOW / 2; i++) { cos[i] = Math.cos(2 * Math.PI * i / WINDOW); sin[i] = -Math.sin(2 * Math.PI * i / WINDOW); }
        int bits = Integer.numberOfTrailingZeros(WINDOW);
        for (int i = 0; i < WINDOW; i++) reversed[i] = Integer.reverse(i) >>> (32 - bits);
        int last = WINDOW / 2 - 1 - PEAK_HALF_WIDTH;
        // The bins that contain the two ends of the range; a peak found in them counts only if it is inside the range.
        peakFrom = Math.max(1 + PEAK_HALF_WIDTH, (int) Math.floor(peakFromHz / binHz + 0.5));
        peakTo = Math.min(last, (int) Math.floor(peakToHz / binHz + 0.5));
        double halfBand = Math.pow(2, 0.5 / BANDS_PER_OCTAVE);
        for (int b = 0; b <= BANDS; b++) bandEdge[b] = Math.min(WINDOW / 2 - 0.5, bandCenterHz(b) / halfBand / binHz);
    }

    /** Analyses the end of {@code samples} (mono, -1..1); at least {@link #WINDOW} samples are required. */
    public Result analyze(float[] samples) {
        if (samples.length < WINDOW) throw new IllegalArgumentException("Frame too short");
        double[] bands = new double[BANDS];
        double peakHz = 0, peakPower = 0, peakShare = 0;
        // The newest window, and the one half a window before it when the frame holds it.
        for (int start = samples.length - WINDOW; start >= 0 && start >= samples.length - WINDOW - WINDOW / 2; start -= WINDOW / 2) {
            transform(samples, start);
            for (int b = 0; b < BANDS; b++) bands[b] = Math.max(bands[b], bandPower(b));
            // The strongest bin that is a peak of its own. The loudest bin of the range can be the skirt of a louder
            // sound just outside it (rumble under 100 Hz, a voice below a birdsong range), which is not a frequency
            // in the range at all: such a bin has a stronger neighbour.
            int best = -1;
            double total = 0, bestHz = 0;
            for (int k = peakFrom; k <= peakTo; k++) {
                total += power[k];
                if (power[k] > power[k - 1] && power[k] >= power[k + 1] && (best < 0 || power[k] > power[best])) {
                    double hz = (k + offset(k)) * binHz;
                    if (hz >= peakFromHz - EDGE_SLACK_HZ && hz <= peakToHz + EDGE_SLACK_HZ) { best = k; bestHz = hz; }
                }
            }
            if (best < 0) continue;
            double around = 0;
            for (int k = best - PEAK_HALF_WIDTH; k <= best + PEAK_HALF_WIDTH; k++) around += power[k];
            if (around > peakPower) {
                peakPower = around;
                peakHz = bestHz;
                // The neighbours of a peak at the edge of the range lie outside the total; never report more than all of it.
                peakShare = total <= 0 ? 0 : Math.min(1, around / total);
            }
        }
        for (int b = 0; b < BANDS; b++) bands[b] = level(bands[b]);
        double peakLevel = level(peakPower);
        return peakLevel == 0 ? new Result(0, 0, 0, bands) : new Result(peakHz, peakLevel, peakShare, bands);
    }

    /** 0..1 for a power relative to a full-scale sine; never NaN or infinite, also for silence. */
    private double level(double binPower) {
        double ratio = binPower * scale;
        if (!(ratio > 1e-9)) return 0;
        return Math.min(1, 1 - 10 * Math.log10(ratio) / FLOOR_DB);
    }

    private double bandPower(int band) {
        double from = bandEdge[band], to = bandEdge[band + 1], sum = 0;
        for (int k = Math.max(1, (int) Math.floor(from + 0.5)); k < WINDOW / 2 && k - 0.5 < to; k++) {
            double overlap = Math.min(k + 0.5, to) - Math.max(k - 0.5, from);
            if (overlap > 0) sum += power[k] * overlap;
        }
        return sum;
    }

    /**
     * Where between bins the peak at {@code k} really is, -0.5..0.5, from the ratio of the two strongest bins
     * (Grandke's estimator, exact for a steady sine under a Hann window).
     */
    private double offset(int k) {
        double centre = Math.sqrt(power[k]);
        if (centre <= 0) return 0;
        double below = Math.sqrt(power[k - 1]), above = Math.sqrt(power[k + 1]);
        double ratio = Math.max(below, above) / centre;
        double shift = Math.max(-0.5, Math.min(0.5, (2 * ratio - 1) / (ratio + 1)));
        return above >= below ? shift : -shift;
    }

    /** Windowed FFT of {@code WINDOW} samples from {@code start}, mean removed; fills {@link #power} for bins below Nyquist. */
    private void transform(float[] samples, int start) {
        double mean = 0;
        for (int i = 0; i < WINDOW; i++) mean += samples[start + i];
        mean /= WINDOW;
        for (int i = 0; i < WINDOW; i++) { re[reversed[i]] = (samples[start + i] - mean) * window[i]; im[i] = 0; }
        for (int size = 2; size <= WINDOW; size <<= 1) {
            int half = size >> 1, step = WINDOW / size;
            for (int block = 0; block < WINDOW; block += size) {
                for (int j = 0, t = 0; j < half; j++, t += step) {
                    int a = block + j, b = a + half;
                    double x = re[b] * cos[t] - im[b] * sin[t], y = re[b] * sin[t] + im[b] * cos[t];
                    re[b] = re[a] - x; im[b] = im[a] - y;
                    re[a] += x; im[a] += y;
                }
            }
        }
        for (int k = 0; k < WINDOW / 2; k++) power[k] = re[k] * re[k] + im[k] * im[k];
    }
}
