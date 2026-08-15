# Provider integrations

Vozumi sends each stage directly to the provider selected for that stage. Audio is never sent to the cleanup provider, and the cleanup prompt/transcript are never sent to the STT provider as part of cleanup. Model identifiers remain editable because provider catalogs change independently of the app.

## Speech-to-text

| Provider | Default base URL | Endpoint | Authentication | Request |
|---|---|---|---|---|
| OpenAI | `https://api.openai.com/v1/` | `audio/transcriptions` | `Authorization: Bearer …` | multipart: `file`, `model`, optional `language`, optional `prompt`, `response_format=json` |
| Groq | `https://api.groq.com/openai/v1/` | `audio/transcriptions` | `Authorization: Bearer …` | OpenAI-compatible multipart. Current documented presets include `whisper-large-v3` and `whisper-large-v3-turbo`. |
| Mistral | `https://api.mistral.ai/v1/` | `audio/transcriptions` | `Authorization: Bearer …` | multipart file upload with model and optional language/context bias. Current documented transcription alias is `voxtral-mini-latest`. |
| Generic OpenAI-compatible | user supplied | `audio/transcriptions` relative to the supplied versioned base URL | configurable Bearer credential and custom headers | OpenAI-compatible multipart |

Official references verified 2026-08-15:

- [OpenAI create transcription](https://developers.openai.com/api/reference/resources/audio/subresources/transcriptions/methods/create/)
- [OpenAI file transcription guide](https://developers.openai.com/api/docs/guides/speech-to-text)
- [Groq speech-to-text](https://console.groq.com/docs/speech-to-text)
- [Groq API reference](https://console.groq.com/docs/api-reference)
- [Mistral offline transcription](https://docs.mistral.ai/studio/audio/speech_to_text/offline_transcription)
- [Mistral audio transcriptions endpoint](https://docs.mistral.ai/api/endpoint/audio/transcriptions)

## Cleanup

| Provider | Default base URL | Endpoint | Authentication | Request/response mapping |
|---|---|---|---|---|
| OpenAI | `https://api.openai.com/v1/` | `responses` | `Authorization: Bearer …`; optional organization/project headers | `model`, developer/system instructions, user transcript; extracts textual response output |
| Anthropic | `https://api.anthropic.com/v1/` | `messages` | `x-api-key`, `anthropic-version: 2023-06-01` | top-level `system`, one user message, `max_tokens`; concatenates returned text content blocks |
| Google Gemini | `https://generativelanguage.googleapis.com/v1beta/` | `models/{model}:generateContent` | `x-goog-api-key` | `system_instruction` plus user `contents`; concatenates candidate text parts |
| OpenRouter | `https://openrouter.ai/api/v1/` | `chat/completions` | `Authorization: Bearer …`; optional attribution headers | OpenAI-compatible system/user messages; reads first assistant message text |
| Generic OpenAI-compatible | user supplied | `chat/completions` relative to the supplied versioned base URL | configurable Bearer credential and custom headers | OpenAI-compatible chat completions |

Official references verified 2026-08-15:

- [OpenAI Responses API overview](https://developers.openai.com/api/reference/responses/overview/)
- [OpenAI create response](https://developers.openai.com/api/reference/resources/responses/methods/create/)
- [Anthropic Messages API](https://platform.claude.com/docs/en/api/messages)
- [Anthropic API errors](https://platform.claude.com/docs/en/api/errors)
- [Gemini generateContent API](https://ai.google.dev/api/generate-content)
- [OpenRouter quickstart](https://openrouter.ai/docs/quickstart)
- [OpenRouter authentication](https://openrouter.ai/docs/api_reference/authentication)

## Generic provider URL rules

- Production builds accept HTTPS URLs only.
- The URL must have a host, no user-info credentials, and no fragment.
- A versioned base URL is recommended, for example `https://example.com/v1/`.
- Redirects from HTTPS to cleartext are rejected by Android network security policy.
- Custom headers cannot replace or inject hop-by-hop headers (`Host`, `Content-Length`, `Connection`) and values containing CR/LF are rejected.

## Errors

Adapters normalize connectivity failures, HTTP 401/403, HTTP 429, timeout, non-success HTTP responses, missing output, malformed/oversized responses, and unexpected failures to the shared `ProviderError` hierarchy. Error bodies are bounded and credentials/authorization headers are never logged.
