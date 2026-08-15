package com.daisen.voicekeyboard.ime

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import android.text.InputType
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.daisen.voicekeyboard.domain.DictationState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImeDeclarationAndViewTest {
    @Test
    fun imeServiceRequiresSystemBindPermission() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, VoiceKeyboardService::class.java),
            0,
        )

        assertEquals(Manifest.permission.BIND_INPUT_METHOD, info.permission)
        assertTrue(info.exported)
    }

    @Test
    fun keyboardRendersRecordingAndProcessingStates() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val view = ImeKeyboardView(context, NoOpActions)

        view.render(DictationState.Recording(7_000))
        assertTrue(view.allText().any { it.contains("00:07") })
        assertTrue(view.allText().any { it == "STOP" })

        view.render(DictationState.Transcribing)
        assertTrue(view.allText().any { it == "Transcribing…" })
        assertTrue(view.allText().any { it == "CANCEL" })
    }

    @Test
    fun passwordInputTypesAreSensitiveButEmailIsNot() {
        assertTrue(isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(isPasswordInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertTrue(!isPasswordInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
    }

    @Test
    fun manualInsertModeRendersInsertAction() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val view = ImeKeyboardView(context, NoOpActions)

        view.configureInput(
            voiceAllowed = true,
            insertAutomatically = false,
            state = DictationState.ReadyToInsert("日本語 and اردو"),
        )

        assertTrue(view.allText().any { it == "INSERT" })
        assertTrue(view.allText().any { it == "Transcript ready" })
    }

    private fun ViewGroup.allText(): List<String> = buildList {
        for (index in 0 until childCount) {
            when (val child = getChildAt(index)) {
                is TextView -> add(child.text.toString())
                is ViewGroup -> addAll(child.allText())
            }
        }
    }

    private object NoOpActions : KeyboardActions {
        override fun onMic() = Unit
        override fun onInsert() = Unit
        override fun onCancel() = Unit
        override fun onRetry() = Unit
        override fun onCharacter(value: String) = Unit
        override fun onBackspace() = Unit
        override fun onSpace() = Unit
        override fun onEnter() = Unit
        override fun onSwitchKeyboard() = Unit
        override fun onOpenSettings() = Unit
    }
}
