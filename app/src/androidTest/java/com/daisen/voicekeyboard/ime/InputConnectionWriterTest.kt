package com.daisen.voicekeyboard.ime

import android.text.Editable
import android.text.Selection
import android.text.SpannableStringBuilder
import android.view.View
import android.view.inputmethod.BaseInputConnection
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InputConnectionWriterTest {
    @Test
    fun commitsMultilineUnicodeAtCursor() {
        val editable = SpannableStringBuilder("Start: ")
        Selection.setSelection(editable, editable.length)
        val connection = editableConnection(editable)
        val value = "Hello\nお世話になります。\nMujhe booking confirm karni hai.\nمجھے کل بکنگ کنفرم کرنی ہے۔"

        assertTrue(InputConnectionWriter().commit(connection, value))

        assertEquals("Start: $value", editable.toString())
    }

    @Test
    fun replacesSelectedText() {
        val editable = SpannableStringBuilder("Replace this please")
        Selection.setSelection(editable, 8, 12)

        assertTrue(InputConnectionWriter().commit(editableConnection(editable), "selection"))

        assertEquals("Replace selection please", editable.toString())
    }

    private fun editableConnection(editable: Editable) = object : BaseInputConnection(
        View(ApplicationProvider.getApplicationContext()),
        true,
    ) {
        override fun getEditable(): Editable = editable
    }
}
