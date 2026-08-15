package com.daisen.voicekeyboard.ime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.daisen.voicekeyboard.MainActivity
import com.daisen.voicekeyboard.AppContainer
import com.daisen.voicekeyboard.VoiceKeyboardApplication
import com.daisen.voicekeyboard.domain.DictationOrchestrator
import com.daisen.voicekeyboard.domain.DictationState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class VoiceKeyboardService : InputMethodService(), KeyboardActions {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val writer = InputConnectionWriter()
    private lateinit var container: AppContainer
    private lateinit var orchestrator: DictationOrchestrator
    private var keyboardView: ImeKeyboardView? = null
    private var stateJob: Job? = null
    private var settingsJob: Job? = null
    private var cleanupEnabled = true
    private var autoInsert = true
    private var voiceInputAllowed = true

    override fun onCreate() {
        super.onCreate()
        container = (application as VoiceKeyboardApplication).container
        orchestrator = container.dictation
        stateJob = serviceScope.launch {
            orchestrator.state.collectLatest { state ->
                keyboardView?.render(state)
                if (state is DictationState.ReadyToInsert && autoInsert && voiceInputAllowed) {
                    insertIfPossible(state.text)
                }
            }
        }
        settingsJob = serviceScope.launch {
            container.settings.settings.collectLatest { settings ->
                cleanupEnabled = settings.cleanupEnabled
                autoInsert = settings.autoInsert
                keyboardView?.setCleanupEnabled(cleanupEnabled)
                keyboardView?.configureInput(voiceInputAllowed, autoInsert, orchestrator.state.value)
            }
        }
    }

    override fun onCreateInputView(): View = ImeKeyboardView(this, this).also {
        keyboardView = it
        it.setCleanupEnabled(cleanupEnabled)
        it.configureInput(voiceInputAllowed, autoInsert, orchestrator.state.value)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        voiceInputAllowed = info?.let { !isPasswordInputType(it.inputType) } ?: true
        if (!voiceInputAllowed && orchestrator.state.value !is DictationState.Idle) {
            orchestrator.cancel()
        }
        val state = orchestrator.state.value
        keyboardView?.configureInput(voiceInputAllowed, autoInsert, state)
        if (state is DictationState.ReadyToInsert && autoInsert && voiceInputAllowed) {
            insertIfPossible(state.text)
        }
    }

    override fun onFinishInput() {
        if (orchestrator.state.value !is DictationState.Idle) orchestrator.cancel()
        super.onFinishInput()
    }

    override fun onWindowHidden() {
        if (orchestrator.state.value !is DictationState.Idle) orchestrator.cancel()
        super.onWindowHidden()
    }

    override fun onDestroy() {
        orchestrator.cancel()
        stateJob?.cancel()
        settingsJob?.cancel()
        serviceScope.cancel()
        keyboardView = null
        super.onDestroy()
    }

    override fun onMic() {
        if (!voiceInputAllowed) return
        when (orchestrator.state.value) {
            DictationState.Idle, is DictationState.Error -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
                ) {
                    orchestrator.startRecording()
                } else {
                    openOnboarding()
                }
            }
            is DictationState.Recording -> orchestrator.stopAndProcess()
            else -> Unit
        }
    }

    override fun onCancel() = orchestrator.cancel()

    override fun onRetry() = orchestrator.retry()

    override fun onInsert() {
        if (!voiceInputAllowed) return
        val state = orchestrator.state.value
        if (state is DictationState.ReadyToInsert) insertIfPossible(state.text)
    }

    override fun onCharacter(value: String) {
        writer.commit(currentInputConnection, value)
    }

    override fun onBackspace() {
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    override fun onSpace() {
        writer.commit(currentInputConnection, " ")
    }

    override fun onEnter() {
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            currentInputConnection?.performEditorAction(action)
        } else {
            writer.commit(currentInputConnection, "\n")
        }
    }

    override fun onSwitchKeyboard() {
        val inputMethods = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
        val switched = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            switchToNextInputMethod(false)
        } else {
            switchToNextInputMethodCompat(inputMethods)
        }
        if (!switched) {
            inputMethods.showInputMethodPicker()
        }
    }

    @Suppress("DEPRECATION")
    private fun switchToNextInputMethodCompat(inputMethods: InputMethodManager): Boolean {
        val token = window?.window?.decorView?.windowToken ?: return false
        return inputMethods.switchToNextInputMethod(token, false)
    }

    override fun onOpenSettings() {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
            ?: Intent(this, MainActivity::class.java)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        startActivity(launch)
    }

    private fun openOnboarding() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    private fun insertIfPossible(text: String) {
        if (writer.commit(currentInputConnection, text)) orchestrator.markInserted()
    }

}

internal fun isPasswordInputType(inputType: Int): Boolean {
    val inputClass = inputType and InputType.TYPE_MASK_CLASS
    val variation = inputType and InputType.TYPE_MASK_VARIATION
    return when (inputClass) {
        InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
            variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        else -> false
    }
}
