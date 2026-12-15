# Changelog

## 1.6.0

- English interface, with Polish kept as a translation. Android picks the language from your system settings, and you can override it per app.
- Transcription moves to ElevenLabs Scribe v3 (batch) and Scribe v3 Live (real time).
- New signing key. If you have 1.5.0 or older installed, uninstall it before you install 1.6.0, then enter your API keys again.
- The keyboard calls `super` in `onEvaluateInputViewShown`, so the system's "show with a hardware keyboard" setting keeps working.

## 1.5.0

- Full dark theme for the keyboard and settings: system, light or dark.
- Springy buttons with haptics matched to each action.
- Proper system insets, a landscape layout, and one status line under the ember.
- A searchable sheet for the speech language. Settings read keys and the queue off the main thread.

Between 1.4.0 and 1.5.0 the build moved to Android 17 (API 37), AGP 9.5, Gradle 9.9, Kotlin 2.4, Compose 2026.09 and OkHttp 5, with a baseline profile so the keyboard code is compiled right after install.

## 1.4.0

- Audio recorded before `session_started` now waits in a buffer and goes out first, so the start of a sentence no longer disappears.
- After you stop, Ember waits for the server to close the session. Pause keeps the session alive.
- Ember adopts recordings left behind by a killed process. A wrong key or an empty account no longer deletes them.
- Ember detects a missing physical network at once (VPNs included) and recovers the queue when the network returns.
- A result that arrives after you moved to another field waits for you to insert it.
- The microphone opens on its own thread, connections are shared and pre-warmed, and you can cancel every operation.
- Fixed a crash when the keyboard closed with its view open.

## 1.3.1

- Rewritten prompts. Magic fix turns speech into written language and resolves slips of the tongue without changing your style. Translations aim to read like a native speaker wrote them.
- Text goes to the model inside tags, so a dictated question or request is not executed.
- Ember no longer saves the default prompt into settings, so prompt improvements reach everyone who kept the default.

## 1.3.0

- Claude (Haiku 5.5 by default, Sonnet 5.5, Opus 5.5) as an alternative to DeepSeek for magic fix, translation and commands.
- A refusal or a truncated answer from Claude never replaces your text.
- `scripts/release.sh` builds, verifies the signature and publishes a GitHub release that Obtainium can install.

## 1.2.0

- Stopping mid-sentence no longer produces the text twice: Ember waits for the last segment before it closes the socket.
- A list of 95 speech languages with their ISO 639-3 codes replaces the text field. Ember repairs two-letter codes saved earlier.

## 1.1.1

- Ember shows the reason ElevenLabs gives for an error instead of reporting every failure as "no signal", and no longer retries or queues errors a retry can't fix.
- The connection test sends 400 ms of tone to the transcription endpoint, so a key limited to speech-to-text no longer reports as broken.

## 1.1.0

- Network errors name the cause (DNS, timeout, TLS, system block) instead of an obfuscated exception class.
- A connection test in settings tells a bad key from a dead network.
- A queue view in settings with date, length and a text preview for each recording.
- A long press on the auto-translate button opens a list of ten languages.

## 1.0.0

- Voice keyboard with live and batch transcription (ElevenLabs Scribe v2), magic fix, translation and command mode (DeepSeek V4 Flash).
- Audio always lands on disk. A dropped WebSocket falls back to batch, and recordings made without a signal wait in a queue that survives the process being killed.
- API keys encrypted with the Android Keystore, backups off, HTTPS with system CAs only, no logging, and no recording in password fields.
