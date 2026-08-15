package com.daisen.voicekeyboard.ime

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import com.daisen.voicekeyboard.R
import com.daisen.voicekeyboard.domain.DictationState
import kotlin.math.roundToInt

internal interface KeyboardActions {
    fun onMic()
    fun onInsert()
    fun onCancel()
    fun onRetry()
    fun onCharacter(value: String)
    fun onBackspace()
    fun onSpace()
    fun onEnter()
    fun onSwitchKeyboard()
    fun onOpenSettings()
}

/** Lightweight View-based IME UI so it remains reliable outside an Activity lifecycle. */
@SuppressLint("ViewConstructor")
internal class ImeKeyboardView(
    context: Context,
    private val actions: KeyboardActions,
) : LinearLayout(context) {
    private val dark =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
    private val surface = if (dark) Color.rgb(28, 30, 34) else Color.rgb(245, 246, 249)
    private val keySurface = if (dark) Color.rgb(54, 57, 63) else Color.WHITE
    private val keyText = if (dark) Color.WHITE else Color.rgb(26, 30, 36)
    private val secondaryText = if (dark) Color.rgb(198, 201, 207) else Color.rgb(74, 79, 87)
    private val accent = Color.rgb(73, 92, 255)

    private val statusText = label(context.getString(R.string.ime_status_ready))
    private val micButton = button(context.getString(R.string.ime_action_mic)) { actions.onMic() }
    private val cleanupText = label("CLEANUP ON")
    private val keyArea = LinearLayout(context).apply { orientation = VERTICAL }
    private var shifted = false
    private var symbols = false
    private var voiceInputAllowed = true
    private var autoInsert = true

    fun setCleanupEnabled(enabled: Boolean) {
        cleanupText.text = if (enabled) "CLEANUP ON" else "RAW MODE"
        cleanupText.contentDescription = if (enabled) "Dictation cleanup enabled" else "Cleanup disabled"
    }

    init {
        orientation = VERTICAL
        setPadding(dp(5), dp(5), dp(5), dp(7))
        setBackgroundColor(surface)
        addView(buildToolbar(), LayoutParams(LayoutParams.MATCH_PARENT, dp(54)))
        addView(keyArea, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        rebuildKeys()
    }

    fun render(state: DictationState) {
        when (state) {
            DictationState.Idle -> {
                statusText.text = if (voiceInputAllowed) "Ready" else "Voice disabled in password fields"
                micButton.setText(R.string.ime_action_mic)
                micButton.contentDescription = "Start voice recording"
                micButton.isEnabled = voiceInputAllowed
                micButton.setOnClickListener { actions.onMic() }
            }
            is DictationState.Recording -> {
                micButton.isEnabled = true
                statusText.text = context.getString(R.string.ime_status_recording, formatDuration(state.durationMs))
                micButton.setText(R.string.ime_action_stop)
                micButton.contentDescription = "Stop voice recording"
                micButton.setOnClickListener { actions.onMic() }
            }
            DictationState.PreparingAudio -> processing("Preparing audio…")
            DictationState.Transcribing -> processing("Transcribing…")
            is DictationState.RawTranscriptReady -> processing("Transcript ready…")
            DictationState.Cleaning -> processing("Cleaning…")
            is DictationState.ReadyToInsert -> {
                if (autoInsert) {
                    processing("Inserting…")
                } else {
                    statusText.setText(R.string.ime_status_transcript_ready)
                    micButton.isEnabled = true
                    micButton.setText(R.string.ime_action_insert)
                    micButton.contentDescription = "Insert dictated text"
                    micButton.setOnClickListener { actions.onInsert() }
                }
            }
            is DictationState.Error -> {
                micButton.isEnabled = true
                statusText.text = state.message
                micButton.text = if (state.recoverable) "RETRY" else "SETUP"
                micButton.contentDescription = if (state.recoverable) "Retry dictation" else "Open settings"
                micButton.setOnClickListener {
                    if (state.recoverable) actions.onRetry() else actions.onOpenSettings()
                }
            }
        }
    }

    fun configureInput(voiceAllowed: Boolean, insertAutomatically: Boolean, state: DictationState) {
        voiceInputAllowed = voiceAllowed
        autoInsert = insertAutomatically
        render(state)
    }

    private fun processing(message: String) {
        statusText.text = message
        micButton.isEnabled = true
        micButton.setText(R.string.ime_action_cancel)
        micButton.contentDescription = "Cancel dictation"
        micButton.setOnClickListener { actions.onCancel() }
    }

    private fun buildToolbar(): View = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(statusText, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(micButton, LayoutParams(dp(112), LayoutParams.MATCH_PARENT).apply {
            marginStart = dp(4)
            marginEnd = dp(4)
        })
        addView(cleanupText, LayoutParams(0, LayoutParams.MATCH_PARENT, 0.8f))
        addView(button("SET") { actions.onOpenSettings() }, LayoutParams(dp(52), LayoutParams.MATCH_PARENT))
    }

    private fun rebuildKeys() {
        keyArea.removeAllViews()
        val rows = if (symbols) {
            listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("@", "#", "\$", "_", "&", "-", "+", "(", ")", "/"),
                listOf("*", "\"", "'", ":", ";", "!", "?", "%", "=", "."),
            )
        } else {
            listOf(
                "qwertyuiop".map(Char::toString),
                "asdfghjkl".map(Char::toString),
                "zxcvbnm".map(Char::toString),
            )
        }
        rows.forEachIndexed { index, keys ->
            keyArea.addView(buildCharacterRow(keys, index), LayoutParams(LayoutParams.MATCH_PARENT, dp(47)))
        }
        keyArea.addView(buildControlRow(), LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
    }

    private fun buildCharacterRow(keys: List<String>, rowIndex: Int): View =
        LinearLayout(context).apply {
            gravity = Gravity.CENTER
            if (!symbols && rowIndex == 1) {
                addView(Space(context), LayoutParams(0, 1, 0.45f))
            }
            if (!symbols && rowIndex == 2) {
                addView(button(if (shifted) "SHIFT ON" else "SHIFT") {
                    shifted = !shifted
                    rebuildKeys()
                }, LayoutParams(0, dp(43), 1.35f).withMargins())
            }
            keys.forEach { raw ->
                val visible = if (shifted && !symbols) raw.uppercase() else raw
                addView(button(visible) {
                    tapFeedback()
                    actions.onCharacter(visible)
                    if (shifted && !symbols) {
                        shifted = false
                        rebuildKeys()
                    }
                }, LayoutParams(0, dp(43), 1f).withMargins())
            }
            if (!symbols && rowIndex == 1) {
                addView(Space(context), LayoutParams(0, 1, 0.45f))
            }
            if (!symbols && rowIndex == 2) {
                addView(button("DEL") { actions.onBackspace() }, LayoutParams(0, dp(43), 1.35f).withMargins())
            }
        }

    private fun buildControlRow(): View = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        addView(button("GLOBE") { actions.onSwitchKeyboard() }, LayoutParams(0, dp(46), 1.05f).withMargins())
        addView(button(if (symbols) "ABC" else "?123") {
            symbols = !symbols
            shifted = false
            rebuildKeys()
        }, LayoutParams(0, dp(46), 1.05f).withMargins())
        addView(button(",") { actions.onCharacter(",") }, LayoutParams(0, dp(46), 0.75f).withMargins())
        addView(button("SPACE") { actions.onSpace() }, LayoutParams(0, dp(46), 3.5f).withMargins())
        addView(button(".") { actions.onCharacter(".") }, LayoutParams(0, dp(46), 0.75f).withMargins())
        addView(button("ENTER") { actions.onEnter() }, LayoutParams(0, dp(46), 1.25f).withMargins())
    }

    private fun label(value: String) = TextView(context).apply {
        text = value
        gravity = Gravity.CENTER
        setTextColor(secondaryText)
        textSize = 12f
        maxLines = 2
    }

    private fun button(value: String, onClick: () -> Unit) = Button(context).apply {
        text = value
        isAllCaps = false
        setTextColor(keyText)
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        gravity = Gravity.CENTER
        minWidth = 0
        minimumWidth = 0
        minHeight = 0
        minimumHeight = 0
        setPadding(dp(2), 0, dp(2), 0)
        background = roundedBackground(keySurface)
        setOnClickListener { onClick() }
    }

    private fun roundedBackground(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(9).toFloat()
        setStroke(dp(1), if (dark) Color.rgb(70, 73, 80) else Color.rgb(224, 226, 232))
    }

    private fun LayoutParams.withMargins() = apply {
        marginStart = dp(2)
        marginEnd = dp(2)
        topMargin = dp(2)
        bottomMargin = dp(2)
    }

    private fun tapFeedback() {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun formatDuration(durationMs: Long): String {
        val totalSeconds = durationMs / 1_000L
        return "%02d:%02d".format(totalSeconds / 60, totalSeconds % 60)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()
}
