package com.daisen.voicekeyboard.providers

import com.daisen.voicekeyboard.BuildConfig
import com.daisen.voicekeyboard.data.ProviderConfig
import com.daisen.voicekeyboard.data.ProviderConfigRepository
import com.daisen.voicekeyboard.data.SecretCredentialStore
import com.daisen.voicekeyboard.domain.AudioInput
import com.daisen.voicekeyboard.domain.CleanupConfiguration
import com.daisen.voicekeyboard.domain.CleanupProvider
import com.daisen.voicekeyboard.domain.CleanupResult
import com.daisen.voicekeyboard.domain.ProviderError
import com.daisen.voicekeyboard.domain.ProviderRegistry
import com.daisen.voicekeyboard.domain.ProviderType
import com.daisen.voicekeyboard.domain.SpeechToTextProvider
import com.daisen.voicekeyboard.domain.SttConfiguration
import com.daisen.voicekeyboard.domain.TranscriptionResult
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.Headers
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

class HttpProviderRegistry(
    private val configs: ProviderConfigRepository,
    private val secrets: SecretCredentialStore,
    client: OkHttpClient = OkHttpClient.Builder()
        .followSslRedirects(true)
        .followRedirects(false)
        .retryOnConnectionFailure(true)
        .build(),
) : ProviderRegistry {
    private val http = ProviderHttp(client)

    override fun speechToText(providerConfigId: String): SpeechToTextProvider =
        RoutedSttProvider(providerConfigId)

    override fun cleanup(providerConfigId: String): CleanupProvider =
        RoutedCleanupProvider(providerConfigId)

    private inner class RoutedSttProvider(private val id: String) : SpeechToTextProvider {
        override suspend fun transcribe(
            audio: AudioInput,
            configuration: SttConfiguration,
        ): Result<TranscriptionResult> = providerResult {
            val config = requireConfig(id, requireStt = true)
            require(audio.file.isFile && audio.file.length() > 44L) { "Recorded audio is empty." }
            val secret = credential(config)
            try {
                val base = baseUrl(config)
                val url = endpoint(base, "audio/transcriptions")
                val multipart = MultipartBody.Builder().setType(MultipartBody.FORM)
                    .addFormDataPart("file", audio.fileName, audio.file.asRequestBody(audio.mimeType.toMediaType()))
                    .addFormDataPart("model", configuration.model)
                    .addFormDataPart("response_format", "json")
                configuration.language?.takeUnless { it.equals("auto", true) || it.isBlank() }
                    ?.let { multipart.addFormDataPart("language", it) }
                if (configuration.promptHints.isNotEmpty()) {
                    when (config.providerType) {
                        ProviderType.MISTRAL -> multipart.addFormDataPart(
                            "context_bias",
                            JsonArray(configuration.promptHints.map(::JsonPrimitive)).toString(),
                        )
                        else -> multipart.addFormDataPart("prompt", configuration.promptHints.joinToString(", "))
                    }
                }
                val request = Request.Builder().url(url)
                    .headers(headers(config, secret, AuthStyle.BEARER))
                    .post(multipart.build()).build()
                parseTranscription(http.execute(request, configuration.timeoutMs), audio)
            } finally {
                secret.fill('\u0000')
            }
        }
    }

    private inner class RoutedCleanupProvider(private val id: String) : CleanupProvider {
        override suspend fun cleanup(
            transcript: String,
            systemPrompt: String,
            configuration: CleanupConfiguration,
        ): Result<CleanupResult> = providerResult {
            val config = requireConfig(id, requireCleanup = true)
            val secret = credential(config)
            try {
                val (relativeEndpoint, authStyle, payload) = when (config.providerType) {
                    ProviderType.OPENAI -> Triple("responses", AuthStyle.BEARER, openAiResponsePayload(configuration.model, systemPrompt, transcript))
                    ProviderType.ANTHROPIC -> Triple("messages", AuthStyle.ANTHROPIC, anthropicPayload(configuration.model, systemPrompt, transcript))
                    ProviderType.GEMINI -> Triple(
                        "models/${configuration.model.removePrefix("models/")}:generateContent",
                        AuthStyle.GEMINI,
                        geminiPayload(systemPrompt, transcript),
                    )
                    ProviderType.OPENROUTER, ProviderType.GENERIC_OPENAI_COMPATIBLE,
                    ProviderType.GROQ, ProviderType.MISTRAL -> Triple(
                        "chat/completions", AuthStyle.BEARER, chatPayload(configuration.model, systemPrompt, transcript),
                    )
                }
                val request = Request.Builder().url(endpoint(baseUrl(config), relativeEndpoint))
                    .headers(headers(config, secret, authStyle))
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE)).build()
                val response = http.execute(request, configuration.timeoutMs)
                CleanupResult(
                    text = parseCleanup(config.providerType, response).trim(),
                    model = configuration.model,
                ).also { if (it.text.isBlank()) throw ProviderError.ProviderResponseError("Provider returned empty text.") }
            } finally {
                secret.fill('\u0000')
            }
        }
    }

    private suspend fun requireConfig(id: String, requireStt: Boolean = false, requireCleanup: Boolean = false): ProviderConfig {
        val value = configs.get(id) ?: throw ProviderError.ProviderResponseError("Provider configuration not found.")
        if (!value.enabled || (requireStt && !value.capabilityStt) || (requireCleanup && !value.capabilityCleanup)) {
            throw ProviderError.ProviderResponseError("Provider capability is disabled.")
        }
        return value
    }

    private suspend fun credential(config: ProviderConfig): CharArray {
        val ref = config.encryptedCredentialReference
            ?: throw ProviderError.Authentication
        return secrets.get(ref)?.takeIf { it.isNotEmpty() } ?: throw ProviderError.Authentication
    }

    private fun baseUrl(config: ProviderConfig): String = config.baseUrl ?: when (config.providerType) {
        ProviderType.OPENAI -> "https://api.openai.com/v1/"
        ProviderType.GROQ -> "https://api.groq.com/openai/v1/"
        ProviderType.MISTRAL -> "https://api.mistral.ai/v1/"
        ProviderType.ANTHROPIC -> "https://api.anthropic.com/v1/"
        ProviderType.GEMINI -> "https://generativelanguage.googleapis.com/v1beta/"
        ProviderType.OPENROUTER -> "https://openrouter.ai/api/v1/"
        ProviderType.GENERIC_OPENAI_COMPATIBLE -> throw ProviderError.ProviderResponseError("Custom provider URL is required.")
    }

    private fun endpoint(base: String, relative: String) = ProviderUrlValidator.validate(
        if (base.endsWith('/')) base else "$base/",
        allowLocalhost = BuildConfig.DEBUG,
    )
        .getOrElse { throw ProviderError.ProviderResponseError(it.message ?: "Invalid provider URL.") }
        .resolve(relative) ?: throw ProviderError.ProviderResponseError("Invalid provider endpoint.")

    private fun headers(config: ProviderConfig, secret: CharArray, auth: AuthStyle): Headers {
        val builder = Headers.Builder().add("Accept", "application/json")
        val value = String(secret)
        when (auth) {
            AuthStyle.BEARER -> builder.add("Authorization", "Bearer $value")
            AuthStyle.ANTHROPIC -> builder.add("x-api-key", value).add("anthropic-version", "2023-06-01")
            AuthStyle.GEMINI -> builder.add("x-goog-api-key", value)
        }
        parseCustomHeaders(config.customHeadersJson).forEach { (name, headerValue) ->
            require(name.lowercase() !in BLOCKED_HEADERS && !headerValue.contains('\r') && !headerValue.contains('\n')) {
                "Unsafe custom header."
            }
            builder.set(name, headerValue)
        }
        return builder.build()
    }

    private fun parseCustomHeaders(value: String?): Map<String, String> {
        if (value.isNullOrBlank()) return emptyMap()
        val objectValue = JSON.parseToJsonElement(value).jsonObject
        return objectValue.mapValues { (_, v) -> v.jsonPrimitive.content }
    }

    private fun parseTranscription(body: String, audio: AudioInput): TranscriptionResult {
        val root = parseObject(body)
        val text = root["text"]?.jsonPrimitive?.contentOrNull
            ?: throw ProviderError.ProviderResponseError("Transcription response did not contain text.")
        val language = root["language"]?.jsonPrimitive?.contentOrNull
            ?: root["languages"]?.let { languages ->
                (languages as? JsonArray)?.firstOrNull()?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
            }
        return TranscriptionResult(text, language, audio.durationMs)
    }

    private fun parseCleanup(type: ProviderType, body: String): String {
        val root = parseObject(body)
        return when (type) {
            ProviderType.OPENAI -> root["output_text"]?.jsonPrimitive?.contentOrNull
                ?: root["output"]?.jsonArray?.asSequence()
                    ?.flatMap { it.jsonObject["content"]?.jsonArray?.asSequence() ?: emptySequence() }
                    ?.mapNotNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
                    ?.joinToString("")
            ProviderType.ANTHROPIC -> root["content"]?.jsonArray?.mapNotNull {
                it.jsonObject["text"]?.jsonPrimitive?.contentOrNull
            }?.joinToString("")
            ProviderType.GEMINI -> root["candidates"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("content")?.jsonObject?.get("parts")?.jsonArray?.mapNotNull {
                    it.jsonObject["text"]?.jsonPrimitive?.contentOrNull
                }?.joinToString("")
            else -> root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
        } ?: throw ProviderError.ProviderResponseError("Cleanup response did not contain text.")
    }

    private fun openAiResponsePayload(model: String, prompt: String, transcript: String) = buildJsonObject {
        put("model", model)
        put("instructions", prompt)
        put("input", taggedTranscript(transcript))
    }

    private fun anthropicPayload(model: String, prompt: String, transcript: String) = buildJsonObject {
        put("model", model); put("system", prompt); put("max_tokens", 4096)
        put("messages", buildJsonArray { add(message("user", taggedTranscript(transcript))) })
    }

    private fun geminiPayload(prompt: String, transcript: String) = buildJsonObject {
        put("system_instruction", buildJsonObject {
            put("parts", buildJsonArray { add(buildJsonObject { put("text", prompt) }) })
        })
        put("contents", buildJsonArray { add(buildJsonObject {
            put("role", "user")
            put("parts", buildJsonArray { add(buildJsonObject { put("text", taggedTranscript(transcript)) }) })
        }) })
    }

    private fun chatPayload(model: String, prompt: String, transcript: String) = buildJsonObject {
        put("model", model)
        put("messages", buildJsonArray {
            add(message("system", prompt)); add(message("user", taggedTranscript(transcript)))
        })
    }

    private fun message(role: String, content: String) = buildJsonObject { put("role", role); put("content", content) }
    private fun taggedTranscript(value: String) = "<transcript>\n$value\n</transcript>"
    private fun parseObject(value: String): JsonObject = try { JSON.parseToJsonElement(value).jsonObject } catch (error: Throwable) {
        throw ProviderError.ProviderResponseError("Provider returned malformed JSON.")
    }

    private suspend inline fun <T> providerResult(crossinline block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: ProviderError) {
        Result.failure(error)
    } catch (error: IOException) {
        Result.failure(ProviderHttp.mapTransportError(error))
    } catch (error: Throwable) {
        Result.failure(ProviderError.Unknown(error))
    }

    private enum class AuthStyle { BEARER, ANTHROPIC, GEMINI }

    companion object {
        private val JSON = Json { ignoreUnknownKeys = true; isLenient = false }
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val BLOCKED_HEADERS = setOf(
            "authorization", "x-api-key", "x-goog-api-key", "host", "content-length",
            "content-type", "connection", "transfer-encoding",
        )
    }
}
