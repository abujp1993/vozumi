# Architecture

Vozumi ships as one Android application module. Package boundaries preserve a clean dependency direction while avoiding the build and integration cost of multiple Gradle modules for the MVP.

## Dependency direction

`IME / Settings UI -> domain contracts <- audio / providers / security / data`

Android entry points may resolve application-scoped dependencies through `AppContainer`. Domain code never references an Activity, Service, `InputConnection`, Retrofit/OkHttp type, Room DAO, or Android UI type. Provider adapters consume normalized domain inputs and return normalized domain results.

## Packages

| Package | Responsibility |
| --- | --- |
| `domain` | Provider contracts, normalized results/errors, dictation state and orchestration contract |
| `ime` | `InputMethodService`, keyboard rendering, key events and `InputConnection.commitText()` |
| `audio` | Explicit tap-to-record lifecycle, PCM capture and WAV finalization in app cache |
| `providers` | Provider registry, common HTTP policy and first-party/generic adapters |
| `security` | Android Keystore AES-GCM and encrypted credential persistence |
| `data` | Room entities/repositories, DataStore settings, privacy-safe session metadata |
| `settings` / `ui` | Onboarding and user configuration surfaces |

## Dictation pipeline

The single `DictationOrchestrator.state` is the source of truth. Legal progress is:

`Idle -> Recording -> PreparingAudio -> Transcribing -> RawTranscriptReady -> Cleaning -> ReadyToInsert -> Idle`

Cleanup-disabled sessions move from `RawTranscriptReady` to `ReadyToInsert`. Cleanup failure moves to `ReadyToInsert(raw)` only when `autoFallbackToRaw` is enabled; otherwise it produces a recoverable `Error`. Cancellation closes the active request, deletes the cache audio, and returns to `Idle`.

The IME observes `ReadyToInsert`, inserts Unicode text through the current `InputConnection`, and then calls `markInserted()`. This keeps Android text-field access out of the domain pipeline and naturally replaces an active selection according to `InputConnection.commitText()` semantics.

## Provider isolation

`SpeechToTextProvider` receives audio and STT configuration only. `CleanupProvider` receives transcript, user prompt and cleanup configuration only. The registry resolves each stage independently by saved provider-config ID. Consequently audio is never exposed to a cleanup-only provider and prompts/transcripts are never sent to the STT adapter unless that API itself supports an explicit STT hint.

## Persistence

Room schema version 1 stores provider configuration metadata, prompt profiles, dictionary entries and privacy-safe session metadata. API keys are referenced by opaque aliases and encrypted separately using an Android Keystore AES-GCM key. DataStore owns simple active selections and toggles. Audio and text are not persisted by default.

## Composition

`VoiceKeyboardApplication` owns one `AppContainer`. Activities and the IME are the only allowed composition-root consumers. Concrete container wiring is manual constructor injection: sufficiently explicit for this application and avoids a DI framework in the latency-sensitive service.

## Android compatibility

The project compiles and targets API 36 with minSdk 26. It uses no preview API. IME UI should derive dimensions from the current configuration, avoid fixed screen widths, preserve RTL/Unicode, and be recreated safely across orientation, split-screen, tablet and foldable window changes.
