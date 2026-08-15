package com.daisen.voicekeyboard.providers

import com.daisen.voicekeyboard.data.ProviderConfig
import com.daisen.voicekeyboard.data.ProviderConfigRepository
import com.daisen.voicekeyboard.data.SecretCredentialStore
import com.daisen.voicekeyboard.domain.AudioInput
import com.daisen.voicekeyboard.domain.CleanupConfiguration
import com.daisen.voicekeyboard.domain.ProviderError
import com.daisen.voicekeyboard.domain.ProviderType
import com.daisen.voicekeyboard.domain.SttConfiguration
import java.io.File
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class HttpProviderRegistryTest {
    private lateinit var server: MockWebServer
    private lateinit var repository: FakeProviderRepository
    private lateinit var registry: HttpProviderRegistry
    private val secretStore = FakeSecrets()

    @Before fun setUp() {
        server = MockWebServer().also { it.start() }
        repository = FakeProviderRepository()
        registry = HttpProviderRegistry(repository, secretStore)
    }

    @After fun tearDown() = server.shutdown()

    @Test fun `OpenAI STT serializes multipart and parses response`() = runTest {
        addConfig(ProviderType.OPENAI, stt = true)
        server.enqueue(MockResponse().setBody("""{"text":"Hello","language":"en"}""").setHeader("Content-Type", "application/json"))
        val audio = wavFile()
        val result = registry.speechToText(ID).transcribe(
            AudioInput(audio, durationMs = 700),
            SttConfiguration(ID, "gpt-4o-mini-transcribe", language = "en"),
        ).getOrThrow()
        assertEquals("Hello", result.text)
        assertEquals("en", result.detectedLanguage)
        val request = server.takeRequest()
        assertEquals("/v1/audio/transcriptions", request.path)
        assertEquals("Bearer test-secret", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("gpt-4o-mini-transcribe"))
        assertTrue(body.contains("dictation.wav"))
        audio.delete()
    }

    @Test fun `Groq STT uses compatible request`() = runTest {
        addConfig(ProviderType.GROQ, stt = true)
        server.enqueue(MockResponse().setBody("""{"text":"Assalamualaikum"}"""))
        val audio = wavFile()
        assertEquals("Assalamualaikum", registry.speechToText(ID).transcribe(
            AudioInput(audio), SttConfiguration(ID, "whisper-large-v3-turbo"),
        ).getOrThrow().text)
        assertTrue(server.takeRequest().body.readUtf8().contains("whisper-large-v3-turbo"))
        audio.delete()
    }

    @Test fun `Mistral STT sends editable model and context bias`() = runTest {
        addConfig(ProviderType.MISTRAL, stt = true)
        server.enqueue(MockResponse().setBody("""{"text":"Daisen Logitem NACCS"}"""))
        val audio = wavFile()

        val result = registry.speechToText(ID).transcribe(
            AudioInput(audio),
            SttConfiguration(
                ID,
                "voxtral-mini-latest",
                promptHints = listOf("Daisen Logitem", "NACCS"),
            ),
        ).getOrThrow()

        assertEquals("Daisen Logitem NACCS", result.text)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("voxtral-mini-latest"))
        assertTrue(body.contains("context_bias"))
        assertTrue(body.contains("Daisen Logitem"))
        audio.delete()
    }

    @Test fun `generic STT uses configured endpoint and custom headers`() = runTest {
        addConfig(
            ProviderType.GENERIC_OPENAI_COMPATIBLE,
            stt = true,
            headers = """{"X-Company":"Daisen"}""",
        )
        server.enqueue(MockResponse().setBody("""{"text":"お世話になります。"}"""))
        val audio = wavFile()

        val result = registry.speechToText(ID).transcribe(
            AudioInput(audio),
            SttConfiguration(ID, "company-transcriber"),
        ).getOrThrow()

        assertEquals("お世話になります。", result.text)
        val request = server.takeRequest()
        assertEquals("/v1/audio/transcriptions", request.path)
        assertEquals("Daisen", request.getHeader("X-Company"))
        audio.delete()
    }

    @Test fun `OpenAI cleanup uses Responses API and custom prompt`() = runTest {
        addConfig(ProviderType.OPENAI, cleanup = true)
        server.enqueue(MockResponse().setBody("""{"output":[{"content":[{"type":"output_text","text":"This is a test."}]}]}"""))
        val result = registry.cleanup(ID).cleanup(
            "this is um a test", "REMOVE FILLERS", CleanupConfiguration(ID, "gpt-5-mini"),
        ).getOrThrow()
        assertEquals("This is a test.", result.text)
        val request = server.takeRequest()
        assertEquals("/v1/responses", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("REMOVE FILLERS"))
        assertTrue(body.contains("<transcript>\\nthis is um a test\\n</transcript>"))
    }

    @Test fun `Anthropic cleanup maps headers and text blocks`() = runTest {
        addConfig(ProviderType.ANTHROPIC, cleanup = true)
        server.enqueue(MockResponse().setBody("""{"content":[{"type":"text","text":"日本語です。"}]}"""))
        val result = registry.cleanup(ID).cleanup("日本語です", "Fix punctuation", CleanupConfiguration(ID, "claude-model")).getOrThrow()
        assertEquals("日本語です。", result.text)
        val request = server.takeRequest()
        assertEquals("test-secret", request.getHeader("x-api-key"))
        assertEquals("2023-06-01", request.getHeader("anthropic-version"))
    }

    @Test fun `Gemini cleanup maps system instruction and unicode`() = runTest {
        addConfig(ProviderType.GEMINI, cleanup = true)
        server.enqueue(MockResponse().setBody("""{"candidates":[{"content":{"parts":[{"text":"مجھے کل بکنگ کنفرم کرنی ہے۔"}]}}]}"""))
        val result = registry.cleanup(ID).cleanup("مجھے کل بکنگ کنفرم کرنی ہے", "Preserve Urdu", CleanupConfiguration(ID, "gemini-test")).getOrThrow()
        assertEquals("مجھے کل بکنگ کنفرم کرنی ہے۔", result.text)
        val request = server.takeRequest()
        assertEquals("/v1/models/gemini-test:generateContent", request.path)
        assertEquals("test-secret", request.getHeader("x-goog-api-key"))
        assertTrue(request.body.readUtf8().contains("system_instruction"))
    }

    @Test fun `OpenRouter uses chat completions`() = runTest {
        addConfig(ProviderType.OPENROUTER, cleanup = true)
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"Mujhe kal booking confirm karni hai."}}]}"""))
        val text = registry.cleanup(ID).cleanup("Mujhe kal booking confirm karni hai", "Clean", CleanupConfiguration(ID, "openai/model")).getOrThrow().text
        assertEquals("Mujhe kal booking confirm karni hai.", text)
        assertEquals("/v1/chat/completions", server.takeRequest().path)
    }

    @Test fun `generic cleanup parses compatible response`() = runTest {
        addConfig(ProviderType.GENERIC_OPENAI_COMPATIBLE, cleanup = true)
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"Hello.\n日本語です。"}}]}"""))

        val text = registry.cleanup(ID).cleanup(
            "hello 日本語です",
            "Preserve mixed languages",
            CleanupConfiguration(ID, "custom-cleaner"),
        ).getOrThrow().text

        assertEquals("Hello.\n日本語です。", text)
        assertEquals("/v1/chat/completions", server.takeRequest().path)
    }

    @Test fun `HTTP authentication is normalized`() = runTest {
        addConfig(ProviderType.OPENAI, cleanup = true)
        server.enqueue(MockResponse().setResponseCode(401).setBody("invalid"))
        val error = registry.cleanup(ID).cleanup("x", "x", CleanupConfiguration(ID, "x")).exceptionOrNull()
        assertTrue(error is ProviderError.Authentication)
    }

    @Test fun `HTTP rate limit is normalized`() = runTest {
        addConfig(ProviderType.OPENAI, cleanup = true)
        server.enqueue(MockResponse().setResponseCode(429))
        val error = registry.cleanup(ID).cleanup("x", "x", CleanupConfiguration(ID, "x")).exceptionOrNull()
        assertTrue(error is ProviderError.RateLimited)
    }

    @Test fun `malformed JSON is normalized`() = runTest {
        addConfig(ProviderType.OPENAI, cleanup = true)
        server.enqueue(MockResponse().setBody("not-json"))
        val error = registry.cleanup(ID).cleanup("x", "x", CleanupConfiguration(ID, "x")).exceptionOrNull()
        assertTrue(error is ProviderError.ProviderResponseError)
    }

    @Test fun `custom headers cannot override authorization`() = runTest {
        addConfig(ProviderType.OPENAI, cleanup = true, headers = """{"Authorization":"Bearer stolen"}""")
        val error = registry.cleanup(ID).cleanup("x", "x", CleanupConfiguration(ID, "x")).exceptionOrNull()
        assertTrue(error is ProviderError.Unknown)
        assertEquals(0, server.requestCount)
    }

    @Test fun `URL validator rejects cleartext remote host`() {
        assertTrue(ProviderUrlValidator.validate("http://example.com/v1/").isFailure)
        assertTrue(ProviderUrlValidator.validate("https://example.com/v1/").isSuccess)
    }

    private suspend fun addConfig(type: ProviderType, stt: Boolean = false, cleanup: Boolean = false, headers: String? = null) {
        secretStore.put("secret-ref", "test-secret".toCharArray())
        repository.upsert(
            ProviderConfig(
                id = ID, displayName = "Test", providerType = type, capabilityStt = stt,
                capabilityCleanup = cleanup, baseUrl = server.url("/v1/").toString(), model = "editable-model",
                encryptedCredentialReference = "secret-ref", customHeadersJson = headers, settingsJson = null,
                enabled = true, createdAtEpochMs = 1, updatedAtEpochMs = 1,
            ),
        )
    }

    private fun wavFile(): File = File.createTempFile("provider-test", ".wav").apply { writeBytes(ByteArray(100) { it.toByte() }) }

    private class FakeProviderRepository : ProviderConfigRepository {
        private val values = MutableStateFlow<List<ProviderConfig>>(emptyList())
        override fun observeEnabled(): Flow<List<ProviderConfig>> = values
        override suspend fun get(id: String) = values.value.firstOrNull { it.id == id }
        override suspend fun upsert(config: ProviderConfig) { values.value = values.value.filterNot { it.id == config.id } + config }
        override suspend fun delete(id: String) { values.value = values.value.filterNot { it.id == id } }
    }

    private class FakeSecrets : SecretCredentialStore {
        private val values = mutableMapOf<String, CharArray>()
        override suspend fun put(reference: String, secret: CharArray) { values[reference] = secret.copyOf(); secret.fill('\u0000') }
        override suspend fun get(reference: String) = values[reference]?.copyOf()
        override suspend fun delete(reference: String) { values.remove(reference)?.fill('\u0000') }
        override fun masked(reference: String) = values[reference]?.takeLast(4)?.joinToString("")?.let { "••••••••••••$it" }
    }

    companion object { private const val ID = "provider-id" }
}
