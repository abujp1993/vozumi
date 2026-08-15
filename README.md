# Vozumi

**Speak naturally. Write clearly.**

[![Android CI](https://github.com/abujp1993/vozumi/actions/workflows/android.yml/badge.svg)](https://github.com/abujp1993/vozumi/actions/workflows/android.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

Vozumi is a native, open-source Android voice keyboard with bring-your-own-key AI providers. Tap **MIC**, speak, tap **STOP**, and Vozumi sends the WAV recording directly to your selected speech-to-text provider. It can then send only the transcript and your editable prompt to a separately selected cleanup provider before inserting polished text through Android's `InputConnection`.

No account, backend, analytics, advertising, clipboard insertion, Accessibility Service, saved audio, or transcript history is used by default.

## Highlights

- Native Android IME with direct cursor insertion—no clipboard or Accessibility Service
- Independent STT and cleanup providers with editable models and prompts
- OpenAI, Groq, Mistral, Anthropic, Gemini, OpenRouter, and generic-compatible APIs
- Multiple BYOK provider profiles protected by Android Keystore AES-GCM
- Unicode-safe dictation for English, Japanese, Roman Urdu, Urdu script, and mixed text
- No accounts, analytics, ads, proxy backend, retained audio, or transcript history by default

## Build

Requirements: JDK 17 and Android SDK Platform 36 with Build Tools installed.

```bash
./gradlew clean testDebugUnitTest lintDebug assembleDebug assembleRelease
```

Outputs:

- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release-unsigned.apk`
- unit-test HTML: `app/build/reports/tests/testDebugUnitTest/index.html`
- lint HTML: `app/build/reports/lint-results-debug.html`

## Install

With Android Platform Tools and a device attached:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Or copy the APK to the device, open it, and allow installation from that source when Android asks.

## Enable the keyboard

1. Open **Vozumi**.
2. Tap **Open keyboard settings** and enable Vozumi in Android's system screen.
3. Return and tap **Open input-method picker**.
4. Select **Vozumi**.
5. Tap **Grant microphone access**. Android deliberately requires the device owner to complete these security-sensitive steps.

## Provider setup

Under **Speech-to-text provider**, select OpenAI, Groq, Mistral, or Generic; enter an HTTPS base URL, editable model ID, and your API key, then tap **Save** or **Test connection**. Configure cleanup independently with OpenAI, Anthropic, Gemini, OpenRouter, or Generic. A saved key is shown only as a last-four mask. Re-entering a key replaces it.

### OpenAI example

- STT base URL: `https://api.openai.com/v1`
- STT model: `gpt-4o-mini-transcribe` (editable; `gpt-4o-transcribe` and `whisper-1` are also commonly available)
- Cleanup base URL: `https://api.openai.com/v1`
- Cleanup model: any Responses-API text model available to your account

Provider model availability changes. Use an identifier enabled for your provider account.

## Custom cleanup prompt

The complete prompt is editable. Replace it with your own language, terminology, formatting, Roman Urdu/Nastaliq, company-name, or shipping rules and tap **Save prompt**. Cleanup requests contain that prompt and the raw transcript inside `<transcript>` tags. The app trims only surrounding model-output whitespace.

## Privacy

- During STT, the WAV audio, selected model, optional language, and explicit hints go only to the selected STT provider.
- During cleanup, the raw transcript and selected prompt go only to the selected cleanup provider.
- API credentials are sent only to their configured provider and are encrypted locally with AES-GCM using an Android Keystore-backed key.
- Temporary WAV files are app-private and deleted after success, fallback, cancellation, or terminal setup failure. A recoverable STT failure keeps one recording only long enough to retry or cancel.
- No audio or transcript is stored as history by default.

See [docs/PRIVACY.md](docs/PRIVACY.md) and [docs/SECURITY.md](docs/SECURITY.md).

## Architecture

The single app module uses package boundaries for domain, IME, audio, provider, security, and data concerns. `DefaultDictationOrchestrator` is the state-machine owner. Provider-specific HTTP never enters the IME, and STT/cleanup providers are resolved independently. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Troubleshooting

- **401 / Check API key:** replace the saved key, verify the base URL/model, then run Test connection.
- **429 / rate limit:** wait for the provider limit to reset, choose another model/provider configuration, or check provider billing.
- **No internet connection / timeout:** restore connectivity; the audio remains available for retry until you cancel or leave the keyboard.
- **Microphone unavailable:** grant microphone permission in Vozumi or Android App Info, and ensure another app is not exclusively using the microphone.
- **Keyboard not showing:** enable it under Android **System > Keyboard > On-screen keyboard**, then use the globe key or input-method picker.
- **Text not inserting:** focus a normal editable field. Voice input is intentionally disabled in password fields. Some apps can temporarily revoke their `InputConnection`; refocus the field and retry.

## Testing

Run JVM tests with `./gradlew testDebugUnitTest` and device/emulator tests with:

```bash
./gradlew connectedDebugAndroidTest
```

See [docs/TESTING.md](docs/TESTING.md) for coverage and manual acceptance scenarios.

## License

Apache License 2.0. See [LICENSE](LICENSE).
