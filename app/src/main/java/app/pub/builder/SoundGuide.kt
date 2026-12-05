package app.pub.builder

import app.pub.core.SoundAnalyzer
import app.pub.core.SoundReading
import kotlin.math.roundToInt

/**
 * What the microphone gives an app, in words, for the builder ([Generator]), the researcher ([Researcher]) and the lead
 * agent ([BuildEnvironment.capabilitySheet]). Every number comes from the constants the host measures with
 * ([SoundReading], [SoundAnalyzer]), so the prompts cannot promise a range the host does not deliver.
 */
object SoundGuide {
    private val pitchFrom = SoundReading.PITCH_MIN_HZ.roundToInt()
    private val pitchTo = SoundReading.PITCH_MAX_HZ.roundToInt()
    private val peakFrom = SoundAnalyzer.PEAK_MIN_HZ.roundToInt()
    private val peakTo = SoundAnalyzer.PEAK_MAX_HZ.roundToInt()
    private val firstBand = SoundAnalyzer.FIRST_BAND_HZ.roundToInt()
    private val lastBand = SoundAnalyzer.LAST_BAND_HZ.roundToInt()
    private val bands = SoundAnalyzer.BANDS
    private val perOctave = SoundAnalyzer.BANDS_PER_OCTAVE
    private val floorDb = -SoundAnalyzer.FLOOR_DB.roundToInt()
    /** The first band centres, so the formula is unmistakable: "125, 157, 198, 250". */
    private val firstCentres = (0..3).joinToString(", ") { SoundAnalyzer.bandCenterHz(it).roundToInt().toString() }
    /** Ten decibels on the level scale. */
    private val tenDb = "%.2f".format(java.util.Locale.ROOT, 10.0 / floorDb)
    private val octaveWidth = when (perOctave) { 3 -> "a third of an octave"; 1 -> "an octave"; else -> "1/$perOctave of an octave" }

    /** The pitch event of the builder's contract (one line, like the other events). */
    val EVENT = "pitch: {type:'pitch',hz,confidence,rms,peakHz,peakLevel,peakShare,bands:[$bands numbers]}, about 20 times a second while listening (readings are skipped while the app is busy). " +
        "The host measures the sound; the app gets only these numbers. " +
        "hz and confidence (0..1): the fundamental between $pitchFrom and $pitchTo Hz, hz=0 when there is none in that band; use it for low notes (guitar, bass, low voice). " +
        "rms: how loud the input is overall, linear 0..1 (below about 0.004 is silence), for sound of any frequency. " +
        "peakHz: the strongest frequency in the peak range ($peakFrom to $peakTo Hz unless microphone.start set peakRange), 0 when nothing there registers or stands out; for a steady tone it is exact to within 1 Hz or 0.05%. " +
        "It is ONE frequency: whatever is loudest in the peak range takes it, and outdoors wind, traffic and voices (mostly below 1000 Hz) are usually louder than a bird, so an app that listens for something specific must set peakRange to where that sound is; bands still show everything. " +
        "It is the strongest component, not necessarily the note: for a voice or an instrument it can be an overtone (2x, 3x the note), so check it against the expected note and its overtones, and for a call that sweeps quickly it is one point of the sweep. " +
        "peakLevel: how loud that component is. peakShare 0..1: the part of the energy in the peak range that is at that frequency (near 1 for a whistle or a clear tone, low for hiss, wind, speech or a clap), which tells a tone from noise. " +
        "bands: $bands levels, lowest first; band i is centred on $firstBand*Math.pow(2,i/$perOctave) Hz ($firstCentres ... $lastBand) and is $octaveWidth wide; bands below about 500 Hz blur into their neighbours. " +
        "peakLevel and bands share one decibel scale 0..1: 1 is the loudest the microphone registers, every $tenDb less is 10 dB quieter, and 0 is $floorDb dB down or silence. " +
        "The scale is not calibrated and differs between phones and microphones, so never use fixed thresholds and never show sound-level (dB SPL) readings: take a baseline while it is quiet (the first readings after listening starts, or a Calibrate button), react to levels clearly above it and offer a sensitivity choice. " +
        "A headset microphone, especially over Bluetooth, may carry nothing above 4-8 kHz. " +
        "With these readings an app can show a live level and spectrum (bars component), show and log the frequency of a bird call, whistle or note, count and time sounds, follow how a call rises and falls from one reading to the next, and compare what it hears with frequency ranges or patterns built into the app or saved by the user. " +
        "Such a comparison is a rough match and must be worded as one ('in the range of', 'similar to'), never as an identification: PUB has no recognition of species, instruments, tunes, words or speakers, and no recording or playback. " +
        "Readings arrive too fast to keep each one: keep a short summary per sound (when, how long, lowest, highest and strongest frequency) and a bounded history."

    /** The start effect of the builder's contract. */
    val START = "{type:'microphone.start',peakRange?:[fromHz,toHz]} only after explicit user action, requires microphone.pitch capability. User/OS may deny. Wait for status; don't assume permission. " +
        "peakRange narrows where peakHz, peakLevel and peakShare look: any range within $peakFrom..$peakTo Hz that is at least ${SoundAnalyzer.PEAK_MIN_WIDTH_HZ.roundToInt()} Hz wide (an invalid one makes the whole reply invalid). " +
        "Set it to the range your app listens for, for example [1000,9000] for most songbirds or [500,4000] for whistling, so that lower and louder sounds do not take the peak. It applies until listening stops; stop and start again to change it. hz, rms and bands are not affected."

    /** Live listening as one clause of the capability facts for the researcher and the lead agent. */
    val FACT = "live microphone listening as measurements about 20 times a second: the fundamental of low notes ($pitchFrom-$pitchTo Hz), " +
        "the strongest frequency from $peakFrom Hz to ${peakTo / 1000} kHz with how loud and how pure it is, the levels of $bands frequency bands from $firstBand Hz to ${lastBand / 1000} kHz, and overall loudness. " +
        "That is enough to show a live spectrum, show and log the frequency of a bird call, whistle or note, count and time sounds, follow how a call rises and falls, and compare a sound with frequency ranges or patterns that are built into the app or that the user taught it, as a rough match " +
        "(no audio recording, raw audio or playback, no calibrated sound-level readings, and no recognition of species, music, words or speakers; speech reaches an app only as text dictated into an input)"

    /** The sound entry of [BuildEnvironment.CANNOT]. */
    val LIMIT = "Sound: no audio recording, no playing back recordings or audio files, no raw microphone samples, no calibrated sound levels (dB SPL), and no built-in recognition of sounds, species, music, words or speakers. " +
        "The microphone reaches an app in exactly two ways. (1) Listening, with the microphone.pitch capability: after the user taps a button, a live stream of readings about 20 times a second " +
        "{hz: the fundamental between $pitchFrom and $pitchTo Hz, or 0 when there is none in that band; confidence; rms: how loud the input is overall; peakHz: the strongest frequency between $peakFrom Hz and ${peakTo / 1000} kHz; peakLevel and peakShare: how loud and how pure it is; bands: the levels of $bands frequency bands from $firstBand Hz to ${lastBand / 1000} kHz}. " +
        "So an app can show a live level and spectrum, show and log the frequency of a bird call, whistle or note, count and time sounds, follow how a call rises and falls, name low notes exactly, and compare what it hears with frequency ranges or patterns that are built into the app or that the user taught it. " +
        "That comparison is a rough match, never an identification: no PUB app can name a species, a tune or a speaker from sound, save a sound or play it back. Nothing above ${peakTo / 1000} kHz is measured, and a headset microphone may carry much less. " +
        "(2) Dictation: a text input with voice:true gets the words Android's speech service recognised, as text."

    /** The microphone sentence of the build environment contract. */
    val RUNTIME = "Runtime microphone.pitch gives the fundamental only for $pitchFrom..$pitchTo Hz (hz) and the strongest frequency and band levels up to ${peakTo / 1000} kHz (peakHz, bands); " +
        "never promise calibrated sound levels, recording, or recognition of what made a sound."
}
