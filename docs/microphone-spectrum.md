# Microphone spectrum: frequencies up to 16 kHz for apps

Implemented December 5, 2026 in `C:\Projects\PUB_app`.

## Why

`microphone.pitch` gave an app the fundamental between 65 and 400 Hz (for tuners) and the overall loudness. Birdsong, whistles and most instruments' upper notes are higher, so a bird-call app could show that something was sounding but not what frequency it had. The build agent (`docs/build-agent.md`) now says so honestly; this change removes most of the limit.

## What an app receives

The capability name and the permission are unchanged, and `microphone.start` gains one optional field (below). The `pitch` event, about 20 times a second while listening (21.5 at 44.1 kHz, 23.4 at 48 kHz; readings are dropped while the app is busy), has four more fields:

| Field | Meaning |
|---|---|
| `hz`, `confidence`, `rms` | Unchanged: the fundamental between 65 and 400 Hz (0 when there is none), its confidence, and the linear overall level |
| `peakHz` | The strongest frequency in the peak range (100 Hz–16 kHz unless the app narrowed it), or 0 when nothing there registers or stands out |
| `peakLevel` | How loud that component is, 0..1 on the level scale below |
| `peakShare` | The part of the energy in the peak range that is at that frequency, 0..1: near 1 for a pure tone, low for hiss, speech or a clap |
| `bands` | 22 levels, lowest first: third-octave bands centred on 125·2^(i/3) Hz (125, 157, 198, 250 … 16,000) |

The level scale is in decibels: 1 is a full-scale sine, each 0.111 less is 10 dB quieter, and 0 is 90 dB down or silence. It is **not calibrated**: the same sound reads differently on different phones and microphones, so the builder is told never to use fixed thresholds or show sound-level readings, and to measure a quiet baseline instead.

`peakHz` is the strongest component. For a voice or an instrument that can be an overtone and not the note, and for a call that sweeps quickly it is one point of the sweep. `hz` stays the right field for low notes.

### Naming the range: `peakRange`

`peakHz` is one frequency, and outdoors a bird is rarely the loudest thing: wind, traffic and voices are lower and usually louder, and would take the peak. So an app says where it listens:

`{type:'microphone.start',peakRange:[1000,9000]}`

The range must lie within 100–16,000 Hz and be at least 100 Hz wide; `UiPacket` rejects anything else. It applies to `peakHz`, `peakLevel` and `peakShare` until listening stops (`PermissionBroker` keeps it while the user is asked for permission); `hz`, `rms` and `bands` always cover everything. Without the field the whole range is searched, as for apps built before it existed.

A sound just outside the range is not reported as a tone inside it: the loudest bin of the range is then only the skirt of that sound, so a peak must be a local maximum of the spectrum whose estimated frequency lies in the range.

Spectrum numbers are rounded for the event (0.1 Hz, 0.001 of the scale); one event is under 400 characters. Values that are not finite are sent as 0, so a script can always parse the event.

## How it is measured

`SoundAnalyzer` (in `core`, plain Java) runs on the capture thread beside the pitch detector, on the same 4096-sample frame that advances by 2048 samples:

- two Hann windows of 2048 samples that overlap by half, at the end of the frame, each transformed with a radix-2 FFT (23.4 Hz per bin at 48 kHz, 43 ms per window);
- the reading keeps the louder of the two windows for the peak and, per band, the higher level, so a short call is not lost between two events;
- the peak is the strongest bin of the range that is a local maximum; its position between bins comes from the ratio of the two strongest bins (Grandke's estimator, exact for a steady sine under a Hann window);
- a band's level is the power of the bins it covers, with bins on an edge shared in proportion.

Nothing is analysed above 16 kHz (the top band ends near 18 kHz). Below about 500 Hz a band is narrower than the analysis resolves, so a low tone also shows in the neighbouring band.

`PitchDetector` and its 65–400 Hz band are untouched, so saved tuners behave as before. Widening that band was rejected: with a phone microphone's weak bass, a lower minimum lag makes the estimator lock onto an overtone of a low string.

## Showing it: the `bars` component

Graphics are static drawings with at most 16 highlighted shapes, so they cannot draw a live spectrum. `bars` is a new UI component for that:

`{type:'bars',values:[0-32 numbers, each 0..1],description:'…',mark?:index,startLabel?:'…',endLabel?:'…'}`

One bar per value on a quiet track (visible before any reading arrives; the screen check is told that empty tracks, a meter without a needle and placeholder readings are the correct first state), about 100 dp tall; `mark` accents one bar in the third colour; the two labels sit under the first and the last bar. `UiPacket` rejects values that are not finite numbers (a script's `NaN` arrives as `null`); the renderer clamps to 0..1. Behavior checks read a `bars` node as its description.

## What it still cannot do

- No recording, playback or raw samples.
- No recognition of species, instruments, tunes, words or speakers. An app may compare what it hears with frequency ranges or patterns built into it or saved by the user; the builder is told to word that as a rough match, never as an identification.
- No calibrated sound levels (dB SPL).
- A headset microphone, above all over Bluetooth, may carry nothing above 4–8 kHz (`MicrophoneCapture` uses the call-mode source for a chosen audio device).

## Privacy and permissions

- Apps still receive numbers only, computed on the phone. But 22 band levels 20 times a second describe a sound far more closely than pitch and loudness did, and an app can save what it receives to its private files or to a file the user picks.
- The permission dialog, Help and `docs/privacy-policy.md` now say that an app gets pitch, loudness and which frequencies are sounding. **The hosted privacy policy must be updated to match before release.**
- **An app the user already allowed ("Always allow while open") receives the new fields without being asked again.** Help says so and points to Settings → Access.

## Implementation areas

- `core`: `SoundAnalyzer`, `SoundReading` (the event's fields and the shared constants), `UiPacket` (`bars`), `AppTestSuite` (visible text).
- `audio/MicrophoneCapture`, `permissions/PermissionBroker`, `HostModel`: one `SoundReading` per frame instead of a pitch result, and the app's `peakRange` from its start effect.
- `builder/SoundGuide`: the wording for the builder (`Generator`), the researcher and the lead agent (`BuildEnvironment.CANNOT`, `Researcher.platformFacts`), built from the constants the host measures with; `builder/UiGuide`: `bars`.
- `ui/NativeRenderer`: drawing `bars`. `MainActivity`, `ui/HelpScreen`: wording.

## Validation

- `SoundAnalyzerTest` (JVM, synthetic signals, at 44.1 and 48 kHz): steady tones from 110 Hz to 15.9 kHz are found within 1 Hz or 0.05% with the right level; band tones land in their band (within one band below 500 Hz); tones outside the range (20–98 Hz, above 16 kHz, and beside a narrowed range) give no peak; a call 20 dB quieter than a 200 Hz sound is the peak once the app names its range; valid and invalid `peakRange` values; two tones, an overtone-heavy note, a faint tone under the pitch detector's silence threshold, alone and in hiss, hiss, silence, a constant offset, clipping and out-of-range tones; a 30 ms call anywhere in the stream reads within 8 dB of a steady tone in some event; the event's fields, rounding and size.
- `UiPacketTest`, `AppTestSuiteTest`: `bars` validation and visible text.
- **Not tested on a phone.** No device was connected on December 5, 2026: the numbers above come from generated signals, not from a microphone. Real microphones add noise, automatic gain and their own frequency response; levels, the usable range through a headset and how well a distant bird stands out are unknown until tried. The `bars` renderer was compiled, not looked at.
