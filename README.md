<p align="center">
  <img src="docs/assets/hero.png" alt="Ember: a voice keyboard for Android" width="100%">
</p>

<p align="center">
  <a href="https://github.com/realcgslav/ember/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/realcgslav/ember?color=e8583f"></a>
  <img alt="Android 13+" src="https://img.shields.io/badge/Android-13%2B-3ddc84">
  <img alt="Kotlin and Jetpack Compose" src="https://img.shields.io/badge/Kotlin-Compose-7f52ff">
  <a href="LICENSE"><img alt="MIT License" src="https://img.shields.io/badge/license-MIT-blue"></a>
</p>

# Ember

Ember is a voice keyboard for Android. You tap the ember, talk, and your words show up in the text field as you speak. Tap ✨ and an AI model turns rambling speech into a clean message. Tap the translate button and the same message comes out in German, Spanish or eight other languages.

Ember works in any app with a text field: chat, email, notes, the browser.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/dictate-live.png" width="240"><br><sub>Text appears while you talk</sub></td>
    <td align="center"><img src="docs/screenshots/magic-before.png" width="240"><br><sub>Raw dictation…</sub></td>
    <td align="center"><img src="docs/screenshots/magic-after.png" width="240"><br><sub>…after one tap on ✨</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/translate-languages.png" width="240"><br><sub>Pick a target language</sub></td>
    <td align="center"><img src="docs/screenshots/translate-after.png" width="240"><br><sub>The field, translated</sub></td>
    <td align="center"><img src="docs/screenshots/settings-keys.png" width="240"><br><sub>Keys and a connection check</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/settings-models.png" width="240"><br><sub>DeepSeek or Claude</sub></td>
    <td align="center"><img src="docs/screenshots/settings-appearance.png" width="240"><br><sub>Toolbar and theme</sub></td>
    <td align="center"><img src="docs/screenshots/settings-light.png" width="240"><br><sub>Light theme</sub></td>
  </tr>
</table>

## Features

- **Live dictation.** [ElevenLabs Scribe v3 Live](https://elevenlabs.io/docs/overview/models) streams your speech over a WebSocket, so text lands in the field mid-sentence. Prefer to see the result at the end? Switch to batch mode and Ember sends the whole recording to Scribe v3 once you stop.
- **Magic fix (✨).** The AI model cuts filler words, false starts and repetitions, keeps what you meant after a self-correction ("Thursday, no, Friday" becomes "Friday"), fixes punctuation and grammar, and leaves your tone alone.
- **Translation.** Translate the whole field with one tap, or turn on auto-translate and every dictation arrives in the target language. A long press on the language chip opens a picker with ten languages; settings accept any ISO code.
- **Command mode.** Speak an instruction instead of content. With text in the field, "make this more formal" rewrites it. With an empty field, "write that I'll be late for the meeting" writes the message for you.
- **Your choice of model.** DeepSeek V4 Flash, or Claude Haiku 5.5, Sonnet 5.5 or Opus 5.5. Ember switches extended thinking off where the API allows it, because rewriting a message needs speed more than reasoning.
- **90+ speech languages** with automatic detection, or a fixed language from a searchable list.
- **Your keyboard, your way.** Hide toolbar buttons you don't use, change their alignment, pick a light, dark or system theme, and edit the system prompts behind magic fix and command mode.
- **English and Polish interface.** Android picks one from your system language; you can override it in the system's per-app language settings.

## Ember never loses what you said

Your train goes into a tunnel halfway through a one-minute message. Ember still gets every word to the field:

- The microphone writes every recording to a WAV file on disk (16 kHz mono PCM) from the first millisecond.
- The microphone starts before the server connection opens. A buffer holds the audio until the session is up, so your first word arrives too.
- If the WebSocket drops mid-sentence, recording continues. When you stop, Ember sends the full file to the batch API and swaps the partial live text for the complete transcript.
- With no signal at all, the recording goes into a persistent queue. It survives the app being killed, and Ember transcribes it as soon as the network comes back. You insert the text with one tap.
- If Android kills Ember during a recording, Ember picks up the file on the next start.
- A wrong key or an empty account never deletes a recording. Ember only discards audio the server itself rejected.
- If you switch to another field while a transcript is on its way, the text waits for you instead of landing in the wrong place.
- Magic fix, translation and commands keep your original text until the model sends a successful answer.

## Privacy and security

- Ember stores API keys encrypted with AES-GCM under a key from the Android Keystore (hardware-backed on most phones). Plain-text keys never touch SharedPreferences.
- Backups and device-to-device transfer are off (`allowBackup="false"` plus `data_extraction_rules.xml`), so keys and recordings stay on the phone.
- Ember talks HTTPS only and trusts system certificate authorities only. A user-installed certificate can't intercept your keys.
- Keys travel in headers (`xi-api-key`, `x-api-key`, `Authorization`), never in URLs.
- Ember writes nothing to logcat.
- In password fields and fields marked as private, the keyboard records nothing and sends nothing.

Audio goes to ElevenLabs for transcription. Text goes to the provider you picked (DeepSeek or Anthropic) for magic fix, translation and commands. Ember has no server of its own and collects no analytics.

## What you need

- Android 13 or newer.
- An [ElevenLabs](https://elevenlabs.io) API key with speech-to-text access. Without it Ember can't transcribe.
- For magic fix, translation and command mode: a [DeepSeek](https://platform.deepseek.com) or [Anthropic](https://console.anthropic.com) API key.

Each provider bills you at its own API rates.

## Install

1. Download `Ember-X.Y.Z.apk` from the [latest release](https://github.com/realcgslav/ember/releases/latest) and install it.
2. Open Ember, tap **Enable the Ember keyboard** and allow microphone access.
3. Paste your API keys and tap **Check connection and keys**.
4. Switch to Ember from the keyboard picker in any text field.

### Updates with Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs updates straight from GitHub Releases. Choose *Add App*, paste `https://github.com/realcgslav/ember` and tap *Add*. Every release carries a `vX.Y.Z` tag and one signed APK.

## Build from source

You need JDK 17 or newer and the Android SDK with platform 37.

```bash
./gradlew testDebugUnitTest       # unit tests
./gradlew assembleDebug           # debug build
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

`./gradlew assembleRelease` produces a minified R8 build of about 2.5 MB. Without a `keystore.properties` file it stays unsigned instead of falling back to the debug key.

### Signing

Point `keystore.properties` in the project root at your keystore. Git ignores the file.

```properties
storeFile=/home/you/.ember-signing/ember-release.jks
storePassword=…
keyAlias=ember
keyPassword=…
```

Back up the keystore and its passwords. Android installs an update only when its signature matches the installed app, so a lost key forces every user to uninstall and set Ember up again.

### Releases

Bump `versionName` and `versionCode` in `app/build.gradle.kts`, commit, then run:

```bash
scripts/release.sh             # tests, build, signature check, tag, GitHub release
scripts/release.sh --dry-run   # same, without publishing
```

The script refuses to publish an APK signed with a key other than the one in `CERT_SHA256`. Builds run locally on purpose, so the signing key never leaves your machine.

### Xiaomi HyperOS and MIUI

These systems ask for confirmation on screen during `adb install` and fail with `INSTALL_FAILED_USER_RESTRICTED` if nobody taps it. `pm install` skips the prompt:

```bash
adb push app/build/outputs/apk/release/app-release.apk /data/local/tmp/ember.apk
adb shell pm install -r /data/local/tmp/ember.apk
```

## Architecture

```
ime/EmberImeService        InputMethodService and the bridge to the text field (InputConnection)
session/SessionController  state machine: record → transcribe → (translate) → insert
session/PendingQueue       on-disk queue of recordings waiting for the network
session/Spacing            spaces and punctuation between dictations
audio/AudioRecorder        AudioRecord → WAV on disk, chunks for streaming, RMS for the animation
audio/Wav                  recording format, header repair after a sudden process death
net/ElevenLabsRealtime     Scribe v3 Live WebSocket (base64 PCM in JSON frames)
net/ElevenLabsBatch        POST /v1/speech-to-text with scribe_v3 (multipart)
net/TextAiClient           shared interface for the AI providers
net/AnthropicClient        Messages API over plain HTTP (the Java SDK is 40 MB and breaks under R8)
net/DeepSeekClient         chat completions, deepseek-v4-flash, thinking off
net/Prompts                magic fix and translation prompts
net/Http, net/Connectivity one connection pool, cancellable calls, real network detection
net/UiText                 user-facing messages resolved from string resources at display time
settings/Secrets           API key encryption with the Android Keystore
settings/Prefs             settings and keys
settings/SettingsScreen    settings UI (Compose)
ui/KeyboardScreen          keyboard layout (Compose)
ui/EmberBlob               the animated ember: an AGSL shader with metaballs and procedural noise
ui/Theme, ui/Press         light and dark palettes, springy buttons with haptics
```

Ember has two runtime dependencies besides AndroidX: OkHttp and kotlinx.coroutines.

## License

[MIT](LICENSE) © 2026 Łukasz Dudzic, JLD Group · [lukaszdudzic.pl](https://lukaszdudzic.pl)

Ember is an independent project with no affiliation to ElevenLabs, Anthropic or DeepSeek.
