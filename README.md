# SHORTPORT

A vintage shortwave radio for the **Meta Portal** that streams live, world-wide
shortwave from the public [KiwiSDR](http://kiwisdr.com/) network — rendered as a
tactile 1980s communications-receiver faceplate.

Tune the HF bands, watch the waterfall, and listen to broadcasters and hams from
~1300 receivers around the planet, all from a tabletop touchscreen.

![Shortport on a Meta Portal](docs/screenshot.png)

## Features

- **Olive dot-matrix LCD** — frequency, mode, band, S-meter, an audio peak bar,
  and a live BW / span readout.
- **Receiver picker** — ~1300 KiwiSDR receivers, searchable and grouped by
  continent; remembers your last one across cold starts.
- **Memory deck** — ten ICF-2010-style presets. Tap to recall a saved
  receiver + frequency; **press-and-hold** to save the current tuning (the LCD
  flashes `SET`). Presets persist.
- **Live waterfall** spectrum, pinch-to-zoom and drag-to-pan.
- **Tuning** — knurled tuning knob (sensitivity tracks the zoom), direct keypad
  entry, band ▲▼ stepping, and AM / LSB / USB / FM modes.
- **Filter / DSP** — bandwidth stepper plus noise-blanker, noise-reduction and
  auto-notch toggles, wired to the KiwiSDR DSP engine.
- **Resilient streaming** — separate audio (`/SND`) and waterfall (`/W/F`)
  WebSockets with handshake timer-fallbacks and a watchdog that self-heals
  stalled connections.

## Hardware

Built for the **Meta Portal** family (discontinued, but ADB sideloading still
works). The Portal is an AOSP tablet **without Google Mobile Services**, landscape,
viewed from ~50–100 cm. `minSdk 28` covers 1st-gen Portal / Portal+; `targetSdk 29`.

It will also run on any Android 9+ device — it's an ordinary Compose app — but the
layout is tuned for the Portal's screen.

## Build & run

```bash
# build
./gradlew assembleDebug

# sideload to a Portal (ADB enabled: Settings → Debug → ADB)
# https://github.com/meta-quest/metavr  — `metavr` wraps adb for Portal/Quest
metavr app install -r app/build/outputs/apk/debug/app-debug.apk
metavr app launch com.shortport.radio
```

Standard `adb install` works too on any device. Needs JDK 17 and the Android SDK
(`compileSdk 35`).

## Architecture

Single `:app` module, Jetpack Compose UI, no extra runtime dependencies beyond
OkHttp (WebSockets) and Compose.

```
com.shortport.radio
├── RadioEngine.kt      interface + RadioState + MockRadioEngine (drives the UI offline)
├── KiwiRadioEngine.kt  real KiwiSDR client — two WebSockets, audio + waterfall
├── Settings.kt         SharedPreferences persistence (last receiver, tuning, memories)
├── MainActivity.kt     wiring
├── kiwi/               KiwiSDR protocol bits — directory parse, IMA-ADPCM, resampling
└── ui/                 Compose faceplate
    ├── RadioScreen.kt    top-level layout (chassis, rails, bays)
    ├── DisplayParts.kt   the LCD (frequency, meters, SIG/peak)
    ├── ControlParts.kt   knobs, keypad, mode/band keys, Filter cluster
    ├── MemoryDeck.kt     preset bank + server label
    ├── WaterfallView.kt  spectrum canvas + gestures
    └── ReceiverModal.kt  the receiver picker
```

The UI talks only to the `RadioEngine` interface, so `MockRadioEngine` paints a
believable synthetic waterfall and S-meter for design/iteration without a network.

`design/` holds the throwaway HTML playgrounds used to design the LCD layout,
memory deck, keys, and bottom deck — handy for further layout work.

## Status

Early — `versionName 0.1`. Audio + waterfall + tuning + presets + filters work;
the KiwiSDR DSP command syntax is verified against the server source.

## Credits

- [KiwiSDR](http://kiwisdr.com/) by John Seamons (jks-prv) and the receiver
  operators who make their Kiwis public.
- Faceplate inspired by the Sony ICF-2010 and Braun/Dieter Rams control language.

## License

[MIT](LICENSE).
