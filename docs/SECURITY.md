# Security

## Credential protection

Provider API keys are never written to Room or DataStore. `KeystoreCredentialStore` creates a non-exportable 256-bit AES key in Android Keystore and encrypts each credential with AES-GCM and a fresh randomized IV. SharedPreferences contains only Base64 ciphertext (`IV || ciphertext || GCM tag`) and the last four display characters. Decrypted byte/character buffers are cleared on a best-effort basis after use.

Application backup and device-transfer rules exclude shared preferences, databases, and secret paths. Complete keys are not restored, displayed, or logged.

## Network boundaries

- Release provider URLs must use HTTPS.
- Cleartext traffic is disabled in both the manifest and network-security configuration.
- HTTP localhost is accepted only in debug builds for MockWebServer/developer testing.
- URLs containing embedded credentials, fragments, or queries are rejected.
- Custom headers cannot override credentials, framing, host, or hop-by-hop headers and cannot contain CR/LF.
- Provider responses are limited to 1 MiB.
- Connect/read/write/call timeouts are bounded to 5–300 seconds and calls are coroutine-cancellable.
- HTTP 401/403, 429, timeouts, offline conditions, malformed output, and other HTTP failures map to user-safe normalized errors.

The HTTP client does not install a body or header logging interceptor. Release minification is enabled, and application code does not print credentials, prompts, transcripts, response bodies, or authorization headers.

## Android components

`VoiceKeyboardService` is exported only because Android must bind it as an IME; it is protected by the signature-level `android.permission.BIND_INPUT_METHOD` permission. The launcher activity is exported for its launcher intent. No content provider, broadcast receiver, Accessibility Service, storage permission, or background-recording service is declared.

Recording starts only from an explicit MIC press after `RECORD_AUDIO` permission. It stops on STOP, cancellation, maximum duration, input/window loss, microphone failure, or service destruction. Password-type editor fields disable voice capture and cancel any active dictation before insertion.

## Secret lifecycle limitations

Android/Kotlin immutable strings created by platform and HTTP APIs cannot be deterministically erased from managed memory. The implementation therefore minimizes their lifetime, never persists or logs them, clears mutable buffers, and relies on Android process isolation and Keystore for data at rest. A compromised/unlocked device or rooted process is outside the application's threat boundary.
