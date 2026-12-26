// GX6 Remote — invisible native-keyboard capture (Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
//
// No empty box, no Send button. This 1dp invisible field exists only so
// Android opens the user's real phone keyboard (Gboard/Samsung/etc.) and
// delivers its callbacks; every keystroke is forwarded to the PC live via
// LiveTextDiffer. Suggestions/autocorrect are disabled at the IME level
// (visible-password variation + NO_SUGGESTIONS) so passwords, code and
// terminal commands arrive exactly as typed — the differ still handles
// composing/swipe/autocorrect replacement correctly if an IME does it.
package com.geniusx6.gx6remote.ui

import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import com.geniusx6.gx6remote.input.AndroidKeyMap
import com.geniusx6.gx6remote.input.LiveTextDiffer
import com.geniusx6.gx6remote.input.TextOp

class LiveKeyboardView(context: Context) : EditText(context) {
    /** Live PC operations from the phone keyboard. */
    var onOps: ((List<TextOp>) -> Unit)? = null
    /** Raw special key (hardware keyboard / IME key events). */
    var onSpecialKey: ((String) -> Unit)? = null

    private val differ = LiveTextDiffer()

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        isCursorVisible = false
        setTextColor(Color.TRANSPARENT)
        setHintTextColor(Color.TRANSPARENT)
        setBackgroundColor(Color.TRANSPARENT)
        setPadding(0, 0, 0, 0)
        // Exact typing: no autocorrect, no suggestions, no auto-cap.
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_ACTION_NONE
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        // Invisible IME capture only — keep it out of the a11y tree so
        // screen readers describe the visible Keys button instead.
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    fun resetDiffer() = differ.reset()

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        val base = super.onCreateInputConnection(outAttrs)
            ?: BaseInputConnection(this, false)
        outAttrs.inputType = inputType
        outAttrs.imeOptions = imeOptions
        outAttrs.initialSelStart = 0
        outAttrs.initialSelEnd = 0
        return object : InputConnectionWrapper(base, true) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                emit(differ.onCommitText(text)); return true
            }
            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                emit(differ.onComposingText(text)); return true
            }
            override fun finishComposingText(): Boolean {
                emit(differ.onFinishComposing()); return true
            }
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                emit(differ.onDeleteSurrounding(beforeLength, afterLength)); return true
            }
            override fun deleteSurroundingTextInCodePoints(
                beforeLength: Int, afterLength: Int): Boolean {
                // Differ counts chars for composing, presses for the PC;
                // code-point counts map 1:1 to PC backspace presses here.
                emit(differ.onDeleteSurrounding(beforeLength, afterLength)); return true
            }
            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) handleKeyEvent(event)
                return true
            }
            override fun performEditorAction(editorAction: Int): Boolean {
                onSpecialKey?.invoke("Enter"); return true
            }
            override fun performContextMenuAction(id: Int): Boolean = true
            override fun setSelection(start: Int, end: Int): Boolean = true
            override fun beginBatchEdit(): Boolean = true
            override fun endBatchEdit(): Boolean = true
        }
    }

    private fun emit(ops: List<TextOp>) {
        if (ops.isNotEmpty()) onOps?.invoke(ops)
    }

    private fun handleKeyEvent(event: KeyEvent) {
        val code = AndroidKeyMap.codeFor(event.keyCode)
        when {
            code == "Backspace" -> emit(differ.onDeleteSurrounding(1, 0))
            code != null -> { differ.onFinishComposing(); onSpecialKey?.invoke(code) }
            event.unicodeChar != 0 ->
                emit(differ.onCommitText(event.unicodeChar.toChar().toString()))
        }
    }

    /** Hardware/Bluetooth keyboard + Samsung DeX style key delivery. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN &&
            (AndroidKeyMap.codeFor(keyCode) != null || event.unicodeChar != 0)) {
            handleKeyEvent(event); return true
        }
        return super.onKeyDown(keyCode, event)
    }
}
