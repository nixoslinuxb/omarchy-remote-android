package org.omarchyremote

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText

/**
 * An EditText that never shows what is typed.
 *
 * Android only raises the keyboard for a focused text field, but the phone does
 * not need to display the text: it goes straight to the computer. Every commit
 * is forwarded as text, deletions as BackSpace, Enter as Return.
 */
class RemoteKeyField(context: Context) : EditText(context) {

    var onText: ((String) -> Unit)? = null
    var onKey: ((String) -> Unit)? = null

    private var composing = ""

    init {
        background = null
        isSingleLine = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setTextColor(Color.TRANSPARENT)
        setHintTextColor(Color.TRANSPARENT)
        isCursorVisible = false
        setPadding(0, 0, 0, 0)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        outAttrs.inputType =
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        outAttrs.initialCapsMode = 0

        return object : InputConnectionWrapper(base, true) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val value = text?.toString().orEmpty()
                composing = ""
                if (value.isNotEmpty()) onText?.invoke(value)
                return true
            }

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                // Predictive keyboards compose before committing. Hold the text
                // and send it once, instead of sending every intermediate guess.
                composing = text?.toString().orEmpty()
                return true
            }

            override fun finishComposingText(): Boolean {
                if (composing.isNotEmpty()) {
                    onText?.invoke(composing)
                    composing = ""
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (composing.isNotEmpty()) {
                    // Deleting inside a composition only edits the guess; do not
                    // also send BackSpace to the computer. The old code fell
                    // through whenever the guess was still non-empty and deleted
                    // a character on the PC.
                    composing = composing.dropLast(beforeLength.coerceAtLeast(0))
                    return true
                }
                repeat(beforeLength.coerceIn(0, 64)) { onKey?.invoke("BackSpace") }
                return true
            }

            override fun deleteSurroundingTextInCodePoints(
                beforeLength: Int,
                afterLength: Int,
            ): Boolean = deleteSurroundingText(beforeLength, afterLength)

            override fun sendKeyEvent(event: KeyEvent?): Boolean {
                if (event?.action == KeyEvent.ACTION_DOWN) {
                    when (event.keyCode) {
                        KeyEvent.KEYCODE_DEL -> {
                            composing = ""
                            onKey?.invoke("BackSpace")
                            return true
                        }
                        KeyEvent.KEYCODE_ENTER,
                        KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            composing = ""
                            onKey?.invoke("Return")
                            return true
                        }
                        KeyEvent.KEYCODE_TAB -> {
                            onKey?.invoke("Tab")
                            return true
                        }
                        KeyEvent.KEYCODE_ESCAPE -> {
                            onKey?.invoke("Escape")
                            return true
                        }
                    }
                }
                return super.sendKeyEvent(event)
            }
        }
    }
}
