# Testing

## Automated suites

Run local JVM tests:

```bash
./gradlew testDebugUnitTest
```

The suite covers WAV headers, state-machine success/fallback/retry and temporary-file lifecycle, request serialization, OpenAI/Groq STT parsing, OpenAI Responses cleanup, Anthropic/Gemini/OpenRouter cleanup, Unicode payloads, custom prompt forwarding, URL validation, protected custom headers, malformed JSON, and normalized HTTP/transport errors.

Run Android instrumentation tests on an API 26+ emulator/device:

```bash
./gradlew connectedDebugAndroidTest
```

Instrumentation covers the declared IME service, keyboard view construction and state rendering, Unicode/multiline `InputConnection.commitText()` behavior, selected-text replacement, and Android Keystore encrypted credential round-trip/masking/deletion.

Run lint and package both variants:

```bash
./gradlew lintDebug assembleDebug assembleRelease
```

Reports are generated under `app/build/reports/`. APKs are generated under `app/build/outputs/apk/`.

## Manual device acceptance

1. Install the debug APK on an API 36 device/emulator; also smoke-test the newest available API 37 system image without using preview-only APIs.
2. Open Vozumi, enable the IME, select it, grant microphone access, and configure valid STT and cleanup credentials.
3. In a simple single-line field, tap MIC, speak, tap STOP, and verify cleaned text appears at the cursor without clipboard interaction.
4. Repeat in multiline, email, browser, Notes, Gmail, chat, selected-text, split-screen, portrait, and landscape fields.
5. Verify all of these commit unchanged through the pipeline:
   - `Hello, how are you?`
   - `お世話になります。\nご確認をお願いいたします。`
   - `Mujhe kal booking confirm karni hai.`
   - `مجھے کل بکنگ کنفرم کرنی ہے۔`
   - mixed English/Japanese and English/Urdu
6. Disable cleanup and verify raw text inserts. Force cleanup failure and verify raw fallback. Disable fallback and verify a readable retry/cancel state.
7. Disable automatic insertion and verify **INSERT** appears only after processing.
8. Focus password and numeric-password fields; verify MIC is disabled and active dictation is cancelled without inserting.
9. Remove connectivity, use a bad key, trigger a rate limit where feasible, and verify normalized errors without an IME crash.
10. Inspect app cache after success, cancellation, lifecycle loss, and terminal setup failure; no WAV should remain. A recoverable STT error may keep one WAV until retry/cancel.

Provider integration tests use MockWebServer and do not need real API credentials. Live provider behavior still requires a user-owned key and account-entitled model because provider catalogs and permissions change independently of the app.
