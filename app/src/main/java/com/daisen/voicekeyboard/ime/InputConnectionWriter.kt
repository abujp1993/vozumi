package com.daisen.voicekeyboard.ime

import android.view.inputmethod.InputConnection

/** Keeps text insertion small, Unicode-safe, and independently testable. */
class InputConnectionWriter {
    fun commit(connection: InputConnection?, text: String): Boolean {
        if (connection == null || text.isEmpty()) return false
        return connection.commitText(text, 1)
    }
}
