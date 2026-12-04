# Somnium

**Layered sound for sleep, focus and calm.**

Somnium does not play back a file. It builds a sound out of layers: a noise bed you
draw yourself, a beat that can sit on top of that bed or hide underneath it, nineteen
field recordings, a rhythm track and a wake-up ramp. All of them meet in one mix bus,
so one warmth curve and one limiter act on the whole picture instead of separate
tracks that clip on their own. The ambient layers keep their own level: they follow
neither the session's volume nor its breath.

- Android 8.0 (API 26) and up, target API 36
- One free build, everything included: no subscription, no ads, no account
- No internet permission, so the app cannot phone home
- GPL-3.0-only

English · [中文](README.zh-CN.md)

---

## Contents

- [The layers](#the-layers)
- [Presets](#presets)
- [The interface](#the-interface)
- [How the sound is made](#how-the-sound-is-made)
- [Export and sharing](#export-and-sharing)
- [Install](#install)
- [Build from source](#build-from-source)
- [Project layout](#project-layout)
- [Versioning](#versioning)
- [Licence and credits](#licence-and-credits)
- [Changelog](#changelog)

---

## The layers

### Session — phases with a frequency each

A session is a list of phases. Every phase carries its own beat frequency (0.1–40 Hz),
its own length (1–180 min), its modulation and its tone type, so a night can start in
beta and end in delta without a seam. The curve above the play button shows the whole
arc; the waveform underneath shows what is playing right now.

Two ways to produce the beat:

- **Binaural** — one carrier per ear, and the difference between them is the beat.
  Needs headphones.
- **Isochronic** — one carrier pulsed at the beat rate. Works on a speaker, which is
  why the wake alarm uses it.

Phases are joined by a constant-power crossfade that also glides the frequency, so a
transition is a change of colour rather than a step or a hole.

### Noise bed

Five colours, one of them drawable:

| Colour | Shape |
|---|---|
| White | flat |
| Pink | about −3 dB/oct |
| Brown | about −6 dB/oct |
| Speech mask | about −5 dB/oct across 125 Hz–8 kHz, following where speech lives |
| Custom | 32 bands, drawn with a finger |

The custom curve is 32 log-spaced bands from 100 Hz to 20 kHz. A band at zero is
silence; the mapping from bar to amplitude is cubic in dB, borrowed from Chroma Doze,
so the middle of the slider is usable instead of everything being loud.

### Beat presence

The beat is placed relative to the bed, not at an absolute volume:

| Mode | What you hear |
|---|---|
| Prominent | beat clearly above the noise — meditation, active guidance |
| Balanced | roughly level with the noise |
| Embedded | well under the noise: a swell rather than a tone — long work sessions |
| Modulation only | no tone at all; the bed itself swells at the beat rate |

Masking the beat does not change the measured entrainment effect, so these four are
about comfort and how long you want to keep listening, not about efficacy.

### Carrier

- **Frequency** — 100–500 Hz. The brain follows a beat below roughly 1000 Hz, most
  clearly near 440 Hz; above that it disappears.
- **Pure** — a plain sine.
- **Warble** — the carrier drifts a percent or two at a few Hz, the audiometric warble
  tone; depth and rate are separate controls.
- **Narrow band** — band-limited noise around the carrier instead of a sine.

### Ambient mixer — nineteen recordings

The ambient layer is independent of the session: pausing or stopping the session does
not touch it, and it has its own start and stop at the bottom of the mixer. Its
loudness comes from its own sliders; the session volume and the breath swell do not
move it. A sleep timer fades everything out together.

| | | | |
|---|---|---|---|
| Rain | Ocean waves | Wind | Campfire |
| Stream | Water | Birds | Crickets |
| Fan | Thunder | Heavy storm | Train |
| City traffic | Coffee shop | Library | Countryside |
| Rainforest | Winter wind | Dark drone | |

The coloured noises are deliberately **not** here. White, pink and brown belong to the
noise bed, where the spectrum painter lives; having them twice was duplication.

All nineteen are the original Whisper Noise recordings, included unchanged apart from
the file names. At the same slider position they are meant to sound equally loud: each
layer carries a calibration trim towards −19.8 LUFS, limited to −1 dB at the 99.9th
amplitude percentile so an isolated click cannot hold a whole recording back. The trims
are static, which keeps the loop seamless and lets the export path use the same numbers
as the live bus.

### Rhythm

An audible beat, independent of the session, for walking meditation, breath pacing or
steady movement.

- **Tempo** — 40–200 BPM, with an accent every 2, 4, 6 or 8 beats, or none.
- **Breath** — one cue per breath phase, in step with the breathing guide.
- **Program** — a list of steps (BPM plus minutes) that warms up, holds and winds down,
  then ends by itself.
- **Announcements** — optional spoken tempo at every step change, using the system
  text-to-speech voice.

The sleep timer fades the rhythm out with everything else.

### Sound alarm

A frequency ramp leads you out of sleep before the alarm rings, then a singing bowl
takes over. The ramps are isochronic on purpose: in the morning the headphones are
usually out and the sound comes from a speaker, where a binaural beat does not exist.

| Ramp | Bands | Character |
|---|---|---|
| Gentle | 4 → 7 → 10 Hz | long, low |
| Fresh | 6 → 10 → 14 Hz | the default |
| Energetic | 8 → 12 → 18 Hz | short, bright |

- Lengths of 10, 20 or 30 minutes; band proportions are kept, and each band glides into
  the next over the last 30 % of its phase.
- The carrier is G4 (392 Hz), a fourth under the bowl's C5, chosen because a phone
  speaker gives off very little below 300–500 Hz.
- Loudness rises on a power curve (exponent 2.5), which sounds even; a linear rise
  sounds loud immediately and then barely changes.
- At the wake time the pulse steps back so the bowl stands clear; the bowl repeats and
  quickens from every 10 s to every 3 s until you stop it.
- Per alarm: weekday selection (once, daily, Mon–Fri, weekend), volume, ambient
  fade-in, vibration, and a snooze delay of 5, 9, 15 or 20 minutes.
- The alarm screen turns the display on and shows over the lock screen. Without the
  exact-alarm permission it still rings, but only once that permission is granted.

### Breathing guide

Four patterns, each defined by inhale, hold, exhale, hold in seconds:

| Pattern | Cycle |
|---|---|
| Box | 4 · 4 · 4 · 4 |
| 4-7-8 | 4 · 7 · 8 |
| Calming | 4 · 2 · 6 |
| Energizing | 2 · 2 |

The noise bed can follow the guide instead of running on a free period, so what you
hear and what you watch are one cue. Without the guide the bed swells on a slow
period — 10 s is six breaths a minute, the pace where heart rate and breathing
resonate.

---

## Presets

35 built-in sessions in nine areas, plus your own:

| Area | Presets |
|---|---|
| Sleep & Recovery | 6 |
| Focus & Productivity | 4 |
| Meditation & Relaxation | 4 |
| Energy & Activation | 3 |
| Creativity | 2 |
| Sports & Training | 3 |
| Relaxation & Regeneration | 3 |
| Solfeggio Frequencies | 6 |
| Isochronic Tones | 4 |

Any preset can be loaded into the phase editor, changed and saved under a new name. A
saved preset remembers the phases and the sound profile, so it reproduces the same
sound rather than just the same numbers.

---

## The interface

Seven tools, all on the main screen: the alarm sits beside the headphone hint with the
next wake time, and six icon buttons share the row underneath — journal, statistics,
ambient mixer, Sound Lab, rhythm, settings.

- **Sound Lab** is where the sound is shaped: beat presence, carrier, noise bed with the
  spectrum painter, warmth, breath, master level and crossfade. Its cards are collapsed
  by default and open one at a time, and the four scene cards (Focus, Relax, Sleep,
  Meditate) are starting points, not prescriptions.
- The **four sliders on the main screen** (carrier frequency, volume, background noise,
  transition) are the same parameters as in the Sound Lab, shown in two places; moving
  either one moves both.
- **Warmth** rolls the highs off every layer at once, from 18 kHz down to 2.2 kHz.
- **Sheets** rise from the bottom. Drag down from the top edge to close one, or press
  back: both return to the main screen instead of leaving the app.
- **Appearance** lives in settings: a light/dark mode plus six accent palettes and four
  surface moods (Night, Charcoal, Slate, Plum).
- **Languages** English, Deutsch and 中文, default English, switchable in settings.

### Journal and statistics

After a session you can rate it from one to five stars, pick a mood (relaxed, focused,
sleepy, energetic, creative, calm, neutral) and add a note. The journal lists the
entries and lets you delete them.

Statistics build on the same data: total sessions, total time, average rating, current
and best streak, this week, and the presets you use most.

Everything stays on the device; nothing is uploaded anywhere.

---

## How the sound is made

One `AudioTrack`, every layer summed into it per sample:

1. A phase clock yields the current beat frequency and the position inside the phase.
2. `ToneVoice` renders the carrier — one voice per ear for binaural, a pulsed single
   voice for isochronic — with phase accumulation, so a gliding frequency is heard as a
   glide and not as a jump.
3. `NoiseVoice` renders the bed from the 32-band curve, white, pink, brown, speech mask
   or drawn.
4. `AmbientVoice` decodes the bundled mp3 through `MediaCodec` straight from the APK
   (the assets are stored uncompressed for that reason), loops it and applies the
   calibration trim.
5. `RhythmVoice` and `ChimeVoice` add the beat and the bowl.
6. The bed and the beat take the breath envelope, the warmth curve and the session
   level. The ambient bus takes the same warmth curve at its own level, and the
   sleep-timer fade applies to both. They meet after the session level, and the
   limiter sees the finished mix.

A few decisions that came out of listening rather than theory:

- Layers are summed per sample instead of per track, because only then can a relative
  level between the beat and the bed be expressed at all.
- The track buffer holds three seconds of audio and is filled in blocks; long sessions
  run with the screen off, and queued audio is what survives a doze hiccup.
- UI callbacks are posted back to the main thread, so the render thread never does
  snapshot bookkeeping.

---

## Export and sharing

| Format | Details | One hour, stereo |
|---|---|---|
| WAV | 44.1 kHz, 16-bit | about 600 MB |
| M4A | AAC-LC, 192 kbit/s | about 85 MB |
| OGG | Opus, 128 kbit/s, needs Android 10+ | about 55 MB |

Files land in `Music/Somnium` with artist and album tags, and are rendered through the
same voices and trims as live playback, so the export sounds like what you heard.

A session can also be shared as a link (`somnium://session?carrier=…&phases=…`); opening
it loads the phases and the carrier into the app.

---

## Install

Grab the APK from [Releases](https://github.com/YvesWost/Somnium/releases) and open it on
the phone. Android will ask once for permission to install from this source.

Upgrading over an existing install keeps presets, journal and settings, as long as the
signature matches — every release here is signed with the same project key.

---

## Build from source

Requirements:

- JDK 17
- Android SDK platform 36 and build-tools 36.1.0
- Gradle 8.13 (the wrapper pins it)

```bat
gradlew.bat assembleDebug
gradlew.bat assembleRelease
```

The release APK appears in `app/build/outputs/apk/release/`. Release builds need a
keystore; credentials are read from `keystore.properties` in the repository root
(gitignored), with environment fallbacks:

```properties
storeFile=F:/path/to/release.jks
storePassword=…
keyAlias=…
keyPassword=…
```

Without that file the release build is simply unsigned, which is fine for a local test
but not for distribution.

---

## Project layout

```
app/src/main/java/io/github/somnium/
  audio/       mix bus, tone/noise/ambient/rhythm/chime voices, exporters
  data/        presets, sound profile, ambient catalogue, settings, journal
  alarm/       scheduling, ramps, foreground service, wake screen
  service/     playback foreground service and notification
  ui/          Compose screens, sheets, theme, breathing guide
  billing/     entitlement plumbing (single free build: everything unlocked)
app/src/main/assets/ambient/   19 recordings plus provenance notice
app/src/main/res/values*/      strings: default English, en, de, zh
docs/                          design notes (German)
VERSION                        the one place the version number lives
```

---

## Versioning

`VERSION` in the repository root is the single source of truth. The build reads it and
derives both numbers:

- `versionName` is the file's content, for example `1.0.1`
- `versionCode` is major × 10000 + minor × 100 + patch, so `1.0.1` becomes `10001`

The tag `vX.Y.Z` points at the commit that was built, and the release APK is named
`Somnium-<version>-<short sha>-release.apk`. The version shown in settings comes from
the installed package, never from a hard-coded string.

---

## Licence and credits

Somnium is free software under **GPL-3.0-only**. It stands on other people's work:

| Author | Project | Licence |
|---|---|---|
| YvesWost | Somnium | GPL-3.0-only |
| mandres747 | [DeepWave](https://github.com/mandres747/DeepWave) | GPL-3.0-only |
| pmarks-net | [Chroma Doze](https://github.com/pmarks-net/chromadoze) | GPL-3.0-only |
| Google | [Jetpack Compose](https://github.com/androidx/androidx) | Apache-2.0 |
| Google | [AndroidX](https://github.com/androidx/androidx) | Apache-2.0 |
| JetBrains | [Kotlin](https://github.com/JetBrains/kotlin) | Apache-2.0 |

Sound:

| Recording or layer | Source | Licence |
|---|---|---|
| Ambient recordings (19 layers) | [Whisper Noise](https://gitlab.com/the-phoenix-project0/whisper-noise), ilyas mutlu | MIT |
| Nature and city ambience | Mixkit | Mixkit Free License |
| Library room tone | el mar, TU Delft Library, Wikimedia Commons | CC BY 3.0 |
| Fan hum and synthetic layers | Somnium, ffmpeg | GPL-3.0-only |
| Fraunces typeface | The Fraunces Project Authors | SIL OFL 1.1 |

The full texts ship inside the app (settings → Licences, and the `assets` directory).

---

## Changelog

### 1.0.1

- Ambient layers calibrated to BS.1770 and lifted to the loudest layer in the set
  (−19.8 LUFS, ceiling at −1 dB of the 99.9th percentile), so equal slider positions
  sound equally loud.
- The version number moved into a single `VERSION` file.
- The licence list became a table of author, project and licence, with this project on
  its own card and a link to this repository.
- The alarm clears its notification when stopped, so dismissing or snoozing no longer
  leaves a tile behind.

### 1.0.0

- Rebranded from DeepWave onto a single mix bus, so the beat can sit under the bed and
  one limiter and one warmth filter serve the whole mix.
- Nineteen whisper-noise recordings integrated as ambient layers, independent of the
  session and with a shared sleep timer.
- Sound Lab: beat presence, carrier modes, spectrum painter, warmth, breath, output.
- Export as WAV, M4A or OGG with metadata.
- Sound alarm with three ramps, per-alarm snooze and a full-screen wake screen.
- Journal, statistics, licence table, four-language resources, sheet motion and the
  pull-down-to-close gesture.

---

## Contributing

Issues and pull requests are welcome. A few things that keep the app coherent:

- Strings exist in four resource directories (default, `en`, `de`, `zh`) and are kept in
  step; a new key needs all of them.
- Anything that changes the sound belongs in `audio/`, not in a screen. The UI reads the
  profile, it does not compute levels.
- The ambient recordings are the originals; they are not re-encoded or normalised in
  place. Level differences are handled by the trims in `AmbientSound`.
