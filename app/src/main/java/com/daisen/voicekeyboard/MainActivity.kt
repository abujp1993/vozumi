package com.daisen.voicekeyboard

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.daisen.voicekeyboard.data.AppSettings
import com.daisen.voicekeyboard.data.PromptProfile
import com.daisen.voicekeyboard.data.ProviderConfig
import com.daisen.voicekeyboard.domain.AudioInput
import com.daisen.voicekeyboard.domain.CleanupConfiguration
import com.daisen.voicekeyboard.domain.DEFAULT_CLEANUP_PROMPT
import com.daisen.voicekeyboard.domain.ProviderType
import com.daisen.voicekeyboard.domain.SttConfiguration
import com.daisen.voicekeyboard.audio.WavFileHeader
import java.io.RandomAccessFile
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = (application as VoiceKeyboardApplication).container
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    VoiceKeyboardSettings(
                        container = container,
                        openImeSettings = {
                            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                        },
                        showImePicker = {
                            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                                .showInputMethodPicker()
                        },
                        permissionGranted = {
                            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceKeyboardSettings(
    container: AppContainer,
    openImeSettings: () -> Unit,
    showImePicker: () -> Unit,
    permissionGranted: () -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val savedProviders by container.providerConfigs.observeEnabled().collectAsState(initial = emptyList())
    var hasMicPermission by rememberSaveable { mutableStateOf(permissionGranted()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { hasMicPermission = it }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var sttType by rememberSaveable { mutableStateOf(ProviderType.OPENAI) }
    var sttId by rememberSaveable { mutableStateOf<String?>(null) }
    var sttName by rememberSaveable { mutableStateOf("OpenAI Personal") }
    var sttUrl by rememberSaveable { mutableStateOf("https://api.openai.com/v1") }
    var sttModel by rememberSaveable { mutableStateOf("gpt-4o-mini-transcribe") }
    var sttHeaders by rememberSaveable { mutableStateOf("") }
    // Secrets deliberately do not enter saved-instance state, which is not a secret store.
    var sttKey by remember { mutableStateOf("") }
    var cleanupType by rememberSaveable { mutableStateOf(ProviderType.OPENAI) }
    var cleanupId by rememberSaveable { mutableStateOf<String?>(null) }
    var cleanupName by rememberSaveable { mutableStateOf("OpenAI Cleanup") }
    var cleanupUrl by rememberSaveable { mutableStateOf("https://api.openai.com/v1") }
    var cleanupModel by rememberSaveable { mutableStateOf("gpt-4.1-mini") }
    var cleanupHeaders by rememberSaveable { mutableStateOf("") }
    var cleanupKey by remember { mutableStateOf("") }
    var cleanupEnabled by rememberSaveable { mutableStateOf(true) }
    var autoInsert by rememberSaveable { mutableStateOf(true) }
    var fallbackRaw by rememberSaveable { mutableStateOf(true) }
    var language by rememberSaveable { mutableStateOf("") }
    var prompt by rememberSaveable { mutableStateOf(DEFAULT_CLEANUP_PROMPT) }

    LaunchedEffect(Unit) {
        val settings = container.settings.settings.first()
        cleanupEnabled = settings.cleanupEnabled
        autoInsert = settings.autoInsert
        fallbackRaw = settings.autoFallbackToRaw
        language = settings.language.orEmpty()
        settings.activePromptProfileId?.let { id ->
            container.promptProfiles.get(id)?.let { profile -> prompt = profile.systemPrompt }
        }
        settings.activeSttProviderId?.let { id ->
            container.providerConfigs.get(id)?.let { config ->
                sttId = id
                sttType = config.providerType
                sttName = config.displayName
                sttUrl = config.baseUrl ?: defaultBaseUrl(config.providerType)
                sttModel = config.model
                sttHeaders = config.customHeadersJson.orEmpty()
            }
        }
        settings.activeCleanupProviderId?.let { id ->
            container.providerConfigs.get(id)?.let { config ->
                cleanupId = id
                cleanupType = config.providerType
                cleanupName = config.displayName
                cleanupUrl = config.baseUrl ?: defaultBaseUrl(config.providerType)
                cleanupModel = config.model
                cleanupHeaders = config.customHeadersJson.orEmpty()
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Vozumi", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Voice typing powered directly by your own AI providers.",
            style = MaterialTheme.typography.bodyLarge,
        )

        SettingsCard("1 · Enable keyboard") {
            Text("Android requires you to enable each third-party keyboard yourself.")
            Button(onClick = openImeSettings) { Text("Open keyboard settings") }
        }
        SettingsCard("2 · Select keyboard") {
            Button(onClick = showImePicker) { Text("Open input-method picker") }
        }
        SettingsCard("3 · Microphone permission") {
            Text(if (hasMicPermission) "Microphone access granted" else "Required only after you tap MIC.")
            Button(
                enabled = !hasMicPermission,
                onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            ) { Text(if (hasMicPermission) "Granted" else "Grant microphone access") }
        }

        SavedProviderPicker(
            title = "Saved speech configurations",
            providers = savedProviders.filter { it.capabilityStt },
            activeId = sttId,
            onSelect = { config ->
                sttId = config.id
                sttType = config.providerType
                sttName = config.displayName
                sttUrl = config.baseUrl ?: defaultBaseUrl(config.providerType)
                sttModel = config.model
                sttHeaders = config.customHeadersJson.orEmpty()
                sttKey = ""
                scope.launch { container.settings.update { it.copy(activeSttProviderId = config.id) } }
            },
            onNew = {
                sttId = null
                sttType = ProviderType.OPENAI
                sttName = "OpenAI Personal"
                sttUrl = defaultBaseUrl(ProviderType.OPENAI)
                sttModel = defaultSttModel(ProviderType.OPENAI)
                sttHeaders = ""
                sttKey = ""
            },
        )
        ProviderEditor(
            title = "4 · Speech-to-text provider",
            allowedTypes = STT_TYPES,
            type = sttType,
            onType = {
                sttType = it
                sttUrl = defaultBaseUrl(it)
                sttModel = defaultSttModel(it)
            },
            name = sttName,
            onName = { sttName = it },
            baseUrl = sttUrl,
            onBaseUrl = { sttUrl = it },
            model = sttModel,
            onModel = { sttModel = it },
            customHeaders = sttHeaders,
            onCustomHeaders = { sttHeaders = it },
            apiKey = sttKey,
            onApiKey = { sttKey = it },
            maskedKey = sttId?.let { id ->
                savedProviders.firstOrNull { it.id == id }?.encryptedCredentialReference
                    ?.let(container.secrets::masked)
            },
            onSave = {
                scope.launch {
                    val id = sttId ?: UUID.randomUUID().toString()
                    val secretReference = savedProviders.firstOrNull { it.id == id }
                        ?.encryptedCredentialReference ?: "credential-$id"
                    message = saveProvider(
                        container = container,
                        id = id,
                        secretReference = secretReference,
                        displayName = sttName,
                        type = sttType,
                        baseUrl = sttUrl,
                        model = sttModel,
                        apiKey = sttKey,
                        isStt = true,
                        customHeadersJson = sttHeaders,
                    ).fold(
                        onSuccess = { sttId = id; sttKey = ""; "Speech provider saved." },
                        onFailure = { it.message ?: "Could not save provider." },
                    )
                }
            },
            onTest = {
                scope.launch {
                    val id = sttId ?: UUID.randomUUID().toString()
                    val secretReference = savedProviders.firstOrNull { it.id == id }
                        ?.encryptedCredentialReference ?: "credential-$id"
                    val saved = saveProvider(
                        container, id, secretReference, sttName, sttType, sttUrl, sttModel, sttKey,
                        isStt = true, customHeadersJson = sttHeaders,
                    )
                    message = saved.fold(
                        onSuccess = {
                            sttId = id
                            sttKey = ""
                            testSpeechProvider(container, id, sttModel).fold(
                                onSuccess = { "Speech provider connection succeeded." },
                                onFailure = { it.message ?: "Speech provider test failed." },
                            )
                        },
                        onFailure = { it.message ?: "Could not save provider." },
                    )
                }
            },
            onDelete = {
                scope.launch {
                    val id = sttId
                    if (id == null) {
                        message = "No saved speech configuration selected."
                        return@launch
                    }
                    container.providerConfigs.get(id)?.encryptedCredentialReference
                        ?.let { container.secrets.delete(it) }
                    container.providerConfigs.delete(id)
                    container.settings.update { settings ->
                        if (settings.activeSttProviderId == id) {
                            settings.copy(activeSttProviderId = null)
                        } else settings
                    }
                    sttId = null
                    sttKey = ""
                    message = "Speech provider deleted."
                }
            },
        )

        SettingsCard("5 · Cleanup") {
            ToggleRow("Enable cleanup", cleanupEnabled) { enabled ->
                cleanupEnabled = enabled
                scope.launch { container.settings.update { it.copy(cleanupEnabled = enabled) } }
            }
            ToggleRow("Insert automatically", autoInsert) { enabled ->
                autoInsert = enabled
                scope.launch { container.settings.update { it.copy(autoInsert = enabled) } }
            }
            ToggleRow("Fallback to raw transcript", fallbackRaw) { enabled ->
                fallbackRaw = enabled
                scope.launch { container.settings.update { it.copy(autoFallbackToRaw = enabled) } }
            }
            OutlinedTextField(
                value = language,
                onValueChange = { language = it },
                label = { Text("Language code (blank = Auto)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        }
        SavedProviderPicker(
            title = "Saved cleanup configurations",
            providers = savedProviders.filter { it.capabilityCleanup },
            activeId = cleanupId,
            onSelect = { config ->
                cleanupId = config.id
                cleanupType = config.providerType
                cleanupName = config.displayName
                cleanupUrl = config.baseUrl ?: defaultBaseUrl(config.providerType)
                cleanupModel = config.model
                cleanupHeaders = config.customHeadersJson.orEmpty()
                cleanupKey = ""
                scope.launch { container.settings.update { it.copy(activeCleanupProviderId = config.id) } }
            },
            onNew = {
                cleanupId = null
                cleanupType = ProviderType.OPENAI
                cleanupName = "OpenAI Cleanup"
                cleanupUrl = defaultBaseUrl(ProviderType.OPENAI)
                cleanupModel = defaultCleanupModel(ProviderType.OPENAI)
                cleanupHeaders = ""
                cleanupKey = ""
            },
        )
        ProviderEditor(
            title = "Cleanup provider",
            allowedTypes = CLEANUP_TYPES,
            type = cleanupType,
            onType = {
                cleanupType = it
                cleanupUrl = defaultBaseUrl(it)
                cleanupModel = defaultCleanupModel(it)
            },
            name = cleanupName,
            onName = { cleanupName = it },
            baseUrl = cleanupUrl,
            onBaseUrl = { cleanupUrl = it },
            model = cleanupModel,
            onModel = { cleanupModel = it },
            customHeaders = cleanupHeaders,
            onCustomHeaders = { cleanupHeaders = it },
            apiKey = cleanupKey,
            onApiKey = { cleanupKey = it },
            maskedKey = cleanupId?.let { id ->
                savedProviders.firstOrNull { it.id == id }?.encryptedCredentialReference
                    ?.let(container.secrets::masked)
            },
            onSave = {
                scope.launch {
                    val id = cleanupId ?: UUID.randomUUID().toString()
                    val secretReference = savedProviders.firstOrNull { it.id == id }
                        ?.encryptedCredentialReference ?: "credential-$id"
                    message = saveProvider(
                        container = container,
                        id = id,
                        secretReference = secretReference,
                        displayName = cleanupName,
                        type = cleanupType,
                        baseUrl = cleanupUrl,
                        model = cleanupModel,
                        apiKey = cleanupKey,
                        isStt = false,
                        customHeadersJson = cleanupHeaders,
                    ).fold(
                        onSuccess = { cleanupId = id; cleanupKey = ""; "Cleanup provider saved." },
                        onFailure = { it.message ?: "Could not save provider." },
                    )
                }
            },
            onTest = {
                scope.launch {
                    val id = cleanupId ?: UUID.randomUUID().toString()
                    val secretReference = savedProviders.firstOrNull { it.id == id }
                        ?.encryptedCredentialReference ?: "credential-$id"
                    val saved = saveProvider(
                        container, id, secretReference, cleanupName, cleanupType,
                        cleanupUrl, cleanupModel, cleanupKey,
                        isStt = false, customHeadersJson = cleanupHeaders,
                    )
                    message = saved.fold(
                        onSuccess = {
                            cleanupId = id
                            cleanupKey = ""
                            testCleanupProvider(container, id, cleanupModel, prompt).fold(
                                onSuccess = { "Cleanup provider succeeded: ${it.take(100)}" },
                                onFailure = { it.message ?: "Cleanup provider test failed." },
                            )
                        },
                        onFailure = { it.message ?: "Could not save provider." },
                    )
                }
            },
            onDelete = {
                scope.launch {
                    val id = cleanupId
                    if (id == null) {
                        message = "No saved cleanup configuration selected."
                        return@launch
                    }
                    container.providerConfigs.get(id)?.encryptedCredentialReference
                        ?.let { container.secrets.delete(it) }
                    container.providerConfigs.delete(id)
                    container.settings.update { settings ->
                        if (settings.activeCleanupProviderId == id) {
                            settings.copy(activeCleanupProviderId = null)
                        } else settings
                    }
                    cleanupId = null
                    cleanupKey = ""
                    message = "Cleanup provider deleted."
                }
            },
        )

        SettingsCard("6 · Cleanup prompt") {
            Text("Completely editable · approximately ${prompt.length / 4} tokens")
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("System prompt") },
                modifier = Modifier.fillMaxWidth().height(280.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { prompt = DEFAULT_CLEANUP_PROMPT }) { Text("Reset default") }
                Button(onClick = {
                    scope.launch {
                        val now = System.currentTimeMillis()
                        container.promptProfiles.upsert(
                            PromptProfile(
                                id = PROMPT_ID,
                                name = "Default cleanup",
                                systemPrompt = prompt,
                                isDefault = true,
                                enabled = true,
                                createdAtEpochMs = now,
                                updatedAtEpochMs = now,
                            ),
                        )
                        container.settings.update {
                            it.copy(
                                activePromptProfileId = PROMPT_ID,
                                cleanupEnabled = cleanupEnabled,
                                autoInsert = autoInsert,
                                autoFallbackToRaw = fallbackRaw,
                                language = language.ifBlank { null },
                            )
                        }
                        message = "Prompt and dictation settings saved."
                    }
                }) { Text("Save prompt") }
            }
        }

        SettingsCard("7 · Test dictation") {
            Text("Open any text field, select Vozumi, tap MIC, speak, then tap STOP.")
            Button(onClick = showImePicker) { Text("Select Vozumi") }
        }

        message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        Text(
            "Privacy: audio goes only to the selected STT provider. The transcript and prompt go only to the selected cleanup provider. Audio is deleted after processing.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SavedProviderPicker(
    title: String,
    providers: List<ProviderConfig>,
    activeId: String?,
    onSelect: (ProviderConfig) -> Unit,
    onNew: () -> Unit,
) {
    SettingsCard(title) {
        if (providers.isEmpty()) {
            Text("No saved configurations yet.")
        } else {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                providers.forEach { config ->
                    TextButton(onClick = { onSelect(config) }) {
                        Text(if (config.id == activeId) "✓ ${config.displayName}" else config.displayName)
                    }
                }
            }
        }
        TextButton(onClick = onNew) { Text("Add another configuration") }
    }
}

@Composable
private fun ProviderEditor(
    title: String,
    allowedTypes: List<ProviderType>,
    type: ProviderType,
    onType: (ProviderType) -> Unit,
    name: String,
    onName: (String) -> Unit,
    baseUrl: String,
    onBaseUrl: (String) -> Unit,
    model: String,
    onModel: (String) -> Unit,
    customHeaders: String,
    onCustomHeaders: (String) -> Unit,
    apiKey: String,
    onApiKey: (String) -> Unit,
    maskedKey: String?,
    onSave: () -> Unit,
    onTest: () -> Unit,
    onDelete: () -> Unit,
) {
    SettingsCard(title) {
        Text("Provider: ${type.displayName()}")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            allowedTypes.forEach { candidate ->
                TextButton(onClick = { onType(candidate) }) { Text(candidate.shortName()) }
            }
        }
        OutlinedTextField(name, onName, label = { Text("Configuration name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(baseUrl, onBaseUrl, label = { Text("HTTPS base URL") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(model, onModel, label = { Text("Model (editable)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            customHeaders,
            onCustomHeaders,
            label = { Text("Advanced headers (JSON object, optional)") },
            modifier = Modifier.fillMaxWidth(),
            minLines = 2,
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = onApiKey,
            label = { Text(if (maskedKey == null) "API key" else "Replace API key ($maskedKey)") },
            modifier = Modifier.fillMaxWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onSave) { Text("Save") }
            TextButton(onClick = onTest) { Text("Test connection") }
        }
        TextButton(onClick = onDelete) { Text("Delete saved configuration") }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label)
        Switch(checked = checked, onCheckedChange = onChecked)
    }
}

private suspend fun saveProvider(
    container: AppContainer,
    id: String,
    secretReference: String,
    displayName: String,
    type: ProviderType,
    baseUrl: String,
    model: String,
    apiKey: String,
    isStt: Boolean,
    customHeadersJson: String? = null,
): Result<Unit> = runCatching {
    require(displayName.isNotBlank()) { "Provider name is required." }
    require(model.isNotBlank()) { "Model is required." }
    val uri = java.net.URI(baseUrl)
    require(uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()) {
        "A valid HTTPS base URL is required."
    }
    require(uri.userInfo == null && uri.fragment == null && uri.query == null) {
        "Provider URL cannot contain credentials, a query, or a fragment."
    }
    val existing = container.providerConfigs.get(id)
    require(apiKey.isNotBlank() || existing?.encryptedCredentialReference != null) { "API key is required." }
    val normalizedHeaders = customHeadersJson?.trim()?.takeIf { it.isNotEmpty() }
    normalizedHeaders?.let {
        val parsed = kotlinx.serialization.json.Json.parseToJsonElement(it)
        require(parsed is kotlinx.serialization.json.JsonObject) {
            "Advanced headers must be a JSON object."
        }
        parsed.forEach { (name, value) ->
            require(name.lowercase() !in PROTECTED_HEADER_NAMES) {
                "Authentication and transport headers are managed by the app."
            }
            require(value is kotlinx.serialization.json.JsonPrimitive) {
                "Advanced header values must be strings or primitives."
            }
            require(!value.content.contains('\r') && !value.content.contains('\n')) {
                "Advanced headers cannot contain line breaks."
            }
        }
    }
    if (apiKey.isNotBlank()) container.secrets.put(secretReference, apiKey.toCharArray())
    val now = System.currentTimeMillis()
    container.providerConfigs.upsert(
        ProviderConfig(
            id = id,
            displayName = displayName.trim(),
            providerType = type,
            capabilityStt = isStt,
            capabilityCleanup = !isStt,
            baseUrl = baseUrl.trimEnd('/'),
            model = model.trim(),
            encryptedCredentialReference = secretReference,
            customHeadersJson = normalizedHeaders,
            settingsJson = null,
            enabled = true,
            createdAtEpochMs = existing?.createdAtEpochMs ?: now,
            updatedAtEpochMs = now,
        ),
    )
    container.settings.update { settings: AppSettings ->
        if (isStt) settings.copy(activeSttProviderId = id)
        else settings.copy(activeCleanupProviderId = id)
    }
}

private suspend fun testSpeechProvider(
    container: AppContainer,
    providerId: String,
    model: String,
): Result<Unit> {
    val file = kotlin.io.path.createTempFile("voice-keyboard-provider-test", ".wav").toFile()
    return try {
        RandomAccessFile(file, "rw").use { output ->
            WavFileHeader.write(output, pcmByteCount = 32_000, sampleRateHz = 16_000)
            output.seek(WavFileHeader.SIZE_BYTES.toLong())
            output.write(ByteArray(32_000))
        }
        val provider = container.providers.speechToText(providerId)
            ?: return Result.failure(IllegalStateException("Speech provider is unavailable."))
        provider.transcribe(
            AudioInput(file = file, durationMs = 1_000),
            SttConfiguration(providerConfigId = providerId, model = model, timeoutMs = 30_000),
        ).map { Unit }
    } finally {
        file.delete()
    }
}

private suspend fun testCleanupProvider(
    container: AppContainer,
    providerId: String,
    model: String,
    prompt: String,
): Result<String> {
    val provider = container.providers.cleanup(providerId)
        ?: return Result.failure(IllegalStateException("Cleanup provider is unavailable."))
    return provider.cleanup(
        transcript = "this is um a test",
        systemPrompt = prompt,
        configuration = CleanupConfiguration(
            providerConfigId = providerId,
            model = model,
            timeoutMs = 30_000,
        ),
    ).map { it.text }
}

private fun ProviderType.displayName() = name.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)
private fun ProviderType.shortName() = when (this) {
    ProviderType.GENERIC_OPENAI_COMPATIBLE -> "Generic"
    ProviderType.OPENROUTER -> "OpenRouter"
    else -> name.lowercase().replaceFirstChar(Char::uppercase)
}

private fun defaultBaseUrl(type: ProviderType) = when (type) {
    ProviderType.OPENAI -> "https://api.openai.com/v1"
    ProviderType.GROQ -> "https://api.groq.com/openai/v1"
    ProviderType.MISTRAL -> "https://api.mistral.ai/v1"
    ProviderType.ANTHROPIC -> "https://api.anthropic.com/v1"
    ProviderType.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
    ProviderType.OPENROUTER -> "https://openrouter.ai/api/v1"
    ProviderType.GENERIC_OPENAI_COMPATIBLE -> "https://example.com/v1"
}

private fun defaultSttModel(type: ProviderType) = when (type) {
    ProviderType.OPENAI -> "gpt-4o-mini-transcribe"
    ProviderType.GROQ -> "whisper-large-v3-turbo"
    ProviderType.MISTRAL -> "voxtral-mini-latest"
    else -> "whisper-1"
}

private fun defaultCleanupModel(type: ProviderType) = when (type) {
    ProviderType.OPENAI -> "gpt-4.1-mini"
    ProviderType.ANTHROPIC -> "claude-sonnet-4-20250514"
    ProviderType.GEMINI -> "gemini-2.5-flash"
    ProviderType.OPENROUTER -> "openai/gpt-4.1-mini"
    else -> "gpt-4.1-mini"
}

private val STT_TYPES = listOf(
    ProviderType.OPENAI,
    ProviderType.GROQ,
    ProviderType.MISTRAL,
    ProviderType.GENERIC_OPENAI_COMPATIBLE,
)
private val CLEANUP_TYPES = listOf(
    ProviderType.OPENAI,
    ProviderType.ANTHROPIC,
    ProviderType.GEMINI,
    ProviderType.OPENROUTER,
    ProviderType.GENERIC_OPENAI_COMPATIBLE,
)
private const val PROMPT_ID = "default-cleanup-prompt"
private val PROTECTED_HEADER_NAMES = setOf(
    "authorization", "x-api-key", "x-goog-api-key", "host", "content-length",
    "content-type", "connection", "transfer-encoding",
)
