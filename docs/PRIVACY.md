# Privacy

Vozumi is a local bring-your-own-key application. It has no product backend, user account, advertising SDK, analytics SDK, telemetry SDK, or third-party crash reporter.

## Data leaving the device

| User action | Destination | Data sent |
|---|---|---|
| Transcribe | selected STT provider only | temporary WAV audio, editable model, optional language and explicit dictionary/context hints |
| Cleanup | selected cleanup provider only | raw transcript, complete user-selected cleanup prompt, editable model |
| Test STT connection | selected STT provider only | generated one-second silent WAV fixture and selected model |
| Test cleanup connection | selected cleanup provider only | `this is um a test`, current cleanup prompt and selected model |

If STT and cleanup use different providers, the cleanup provider never receives the audio and the STT provider never receives the cleanup request. Requests go directly from the device to the configured HTTPS endpoint.

## Local data

Room stores provider metadata, prompt profiles, optional dictionary entries, and a schema for privacy-safe session metadata. DataStore stores active provider IDs and settings. The actual API credential is separately encrypted with an Android Keystore-backed AES-GCM key.

Audio, raw transcripts, and cleaned transcripts are not persisted as history by default. A temporary app-cache WAV exists only while recording, uploading, or waiting for an explicit retry after a recoverable error. It is deleted after success, raw fallback, cancellation, terminal configuration failure, window/input loss, or service destruction.

## Android privacy behavior

The microphone is used only after an explicit MIC tap, so Android's normal microphone privacy indicator appears. The app requests no storage permission and does not use the clipboard or Accessibility Service for insertion. Text is committed directly into the currently focused editor through the IME `InputConnection`.

Password fields disable recording, do not inspect existing text, and cancel an in-flight dictation before it can be committed there.
