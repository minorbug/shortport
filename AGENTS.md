# AGENTS.md

Guidance for AI agents (and humans) working in this repo.

## What this is

Shortport — a Jetpack Compose Android app for the **Meta Portal** that streams
shortwave audio + waterfall from public **KiwiSDR** receivers, styled as a vintage
communications receiver. Single `:app` module. See `README.md` for the feature/
architecture overview.

## Build, test, deploy

```bash
./gradlew :app:compileDebugKotlin   # fast compile check — run this after edits
./gradlew assembleDebug             # build the APK
./gradlew test                      # unit tests (e.g. KiwiParseTest)

# deploy to a connected Portal (metavr wraps adb for Portal/Quest)
metavr device list
metavr app install -r app/build/outputs/apk/debug/app-debug.apk
metavr app launch com.shortport.radio
metavr capture screenshot -o /tmp/s.png   # verify changes visually
```

Always verify UI/behaviour changes on the device with a screenshot — this is a
visual, hardware-bound app.

## Hard-won gotchas (read before touching these areas)

- **`metavr adb logcat` returns nothing on the Portal** (logcat is restricted).
  To debug engine internals, render state into a temporary on-screen overlay in
  `RadioScreen.kt`, screenshot it, then remove it. Don't rely on logcat.
- **KiwiSDR handshake is flaky.** Both the `/SND` (audio) and `/W/F` (waterfall)
  sockets sometimes get no setup MSG from the server. Each has a **timer
  fallback** that sends setup after ~0.7–0.8 s regardless. Don't remove these.
- **Audio won't start without `SET AR OK`.** The server holds audio until the
  client acknowledges the rate; we send it from `sample_rate` (or a default) and
  `out=` must match the AudioTrack rate (12000 Hz), not 44100.
- **DSP commands must use the exact server syntax** or KiwiSDR drops the whole
  channel (locks up audio + waterfall). Verified forms:
  `SET nb algo=N` / `SET nb type=0 en=B`, `SET nr algo=N` / `SET nr type=T en=B`
  (NR_DENOISE=0, NR_AUTONOTCH=1). Source of truth: KiwiSDR `rx_sound_cmd.cpp`,
  `rx_noise.h`.
- **Audio needs a ~2 s jitter buffer.** A small AudioTrack buffer starves over
  the internet → choppy/inaudible audio with thousands of underruns.
- **The connection self-heals.** A live monitor reconnects if audio frames stop
  for >7 s. Keep reconnect logic gentle — hammering a KiwiSDR triggers per-IP
  rate limits and makes things worse.
- **Meter state is throttled to ~11 Hz.** The S-meter/peak updates every audio
  frame but only emits state ~11×/s, or the whole screen recomposes per frame.

## Layout / design

- `design/*.html` are standalone browser playgrounds for laying out the LCD,
  memory deck, keys, and bottom deck on an 8 px grid; they export JSON consumed
  by hand into the Compose layout. Use them for layout changes.
- UI talks only to the `RadioEngine` interface. `MockRadioEngine` drives the UI
  offline (synthetic waterfall + S-meter) — useful for design work without a Kiwi.

## Conventions

- Kotlin + Compose. Match the surrounding style; keep the diff small.
- Commit messages: imperative subject, body explaining the *why*. Branch off
  `main` for feature work.
- Don't commit `app/build/` or `.gradle/` (already in `.gitignore`).
