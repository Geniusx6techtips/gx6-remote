// GX6 Remote — live native-keyboard text diffing (pure Kotlin, JVM-testable)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
//
// The phone keyboard is the real keyboard: every keystroke goes to the PC
// immediately. There is no text box and no Send button. Android IMEs speak
// in composing text (the word being built / swipe-typed) and commits; this
// differ turns those callbacks into minimal PC operations:
//
//   composing "h" -> "he" -> "hel"   buffered, NOT mirrored (v1.4)
//   commit "hel"                     Insert "hel" exactly, once
//   autocorrect replacement          never reaches the PC: only the
//                                    final committed text is sent, so
//                                    there are no backspace storms and
//                                    passwords arrive exactly as typed
//   backspace with no composing      Backspace (deletes on the PC)
//   "\n" / "\t" in committed text    Enter / Tab key ops, never raw text
package com.geniusx6.gx6remote.input

sealed class TextOp {
    data class Insert(val text: String) : TextOp()
    data class Backspace(val count: Int) : TextOp()
    data class DeleteForward(val count: Int) : TextOp()
    /** Browser-style key code, e.g. "Enter", "Tab", "ArrowLeft". */
    data class Key(val code: String) : TextOp()
}

class LiveTextDiffer {
    /** Composing text buffered locally, not yet sent to the PC. */
    var composing: String = ""
        private set

    fun reset() { composing = "" }

    /**
     * IME updated the in-progress word. Buffer it only (v1.4 accuracy):
     * mirroring composing live meant an autocorrect/swipe replacement
     * fired backspaces at the PC, which corrupted passwords. With
     * suggestions disabled most IMEs commit per keystroke, so typing
     * still lands live; word-composing IMEs land on commit, exactly.
     */
    fun onComposingText(text: CharSequence?): List<TextOp> {
        composing = text?.toString() ?: ""
        return emptyList()
    }

    /** IME committed final text (word + space, punctuation, paste, emoji). */
    fun onCommitText(text: CharSequence?): List<TextOp> {
        // Committed text replaces any composing buffer; send it once,
        // exactly as committed. No diff, no backspaces.
        val next = text?.toString() ?: ""
        composing = ""
        return insertOps(next)
    }

    /** Composing finished as-is: send the buffered text exactly once. */
    fun onFinishComposing(): List<TextOp> {
        val buffered = composing
        composing = ""
        return insertOps(buffered)
    }

    /**
     * IME asked to delete around the cursor (its backspace key usually
     * arrives here, or as a KEYCODE_DEL key event — both handled).
     * Counts are in chars; while composing, deletion eats composing text
     * first, then continues onto the PC.
     */
    fun onDeleteSurrounding(before: Int, after: Int): List<TextOp> {
        val ops = mutableListOf<TextOp>()
        var b = before.coerceAtLeast(0)
        if (b > 0 && composing.isNotEmpty()) {
            // Buffered text never reached the PC: trimming it needs no
            // PC backspace. Only deletion past the buffer hits the PC.
            val eat = minOf(b, composing.length)
            var cut = composing.length - eat
            if (cut > 0 && composing[cut - 1].isHighSurrogate()) cut--
            composing = composing.substring(0, cut)
            b -= eat
        }
        if (b > 0) ops += TextOp.Backspace(b)
        if (after > 0) ops += TextOp.DeleteForward(after)
        return ops
    }

    companion object {
        /** Minimal ops turning [old] (on PC) into [next]. */
        fun diff(old: String, next: String): List<TextOp> {
            if (old == next) return emptyList()
            var prefix = 0
            val maxPrefix = minOf(old.length, next.length)
            while (prefix < maxPrefix && old[prefix] == next[prefix]) prefix++
            // Don't leave a dangling high surrogate in the kept prefix.
            if (prefix > 0 && prefix < old.length && old[prefix - 1].isHighSurrogate()) prefix--
            var suffix = 0
            while (suffix < minOf(old.length, next.length) - prefix &&
                old[old.length - 1 - suffix] == next[next.length - 1 - suffix]) suffix++
            if (suffix > 0 && old[old.length - suffix].isLowSurrogate() &&
                old.length - suffix > prefix) suffix--

            val ops = mutableListOf<TextOp>()
            val deleteChars = old.length - prefix - suffix
            if (deleteChars > 0) {
                // PC backspace deletes one character per press; count code
                // points so emoji are one press, not two.
                val gone = old.substring(prefix, prefix + deleteChars)
                ops += TextOp.Backspace(gone.codePointCount(0, gone.length))
            }
            val insert = next.substring(prefix, next.length - suffix)
            ops += insertOps(insert)
            return ops
        }

        /** Split inserted text so Enter/Tab go as real keys, not raw text. */
        fun insertOps(text: String): List<TextOp> {
            if (text.isEmpty()) return emptyList()
            val ops = mutableListOf<TextOp>()
            val buf = StringBuilder()
            fun flush() {
                if (buf.isNotEmpty()) { ops += TextOp.Insert(buf.toString()); buf.clear() }
            }
            for (ch in text) {
                when (ch) {
                    '\n', '\r' -> { flush(); ops += TextOp.Key("Enter") }
                    '\t' -> { flush(); ops += TextOp.Key("Tab") }
                    '\b' -> { flush(); ops += TextOp.Backspace(1) }
                    else -> buf.append(ch)
                }
            }
            flush()
            return ops
        }
    }
}

/**
 * Android KeyEvent keyCode -> browser-style code the host understands.
 * Values are the stable android.view.KeyEvent constants, duplicated here
 * so this mapping is unit-testable on a plain JVM.
 */
object AndroidKeyMap {
    private val MAP = mapOf(
        67 to "Backspace",   // KEYCODE_DEL
        112 to "Delete",     // KEYCODE_FORWARD_DEL
        66 to "Enter",       // KEYCODE_ENTER
        160 to "Enter",      // KEYCODE_NUMPAD_ENTER
        61 to "Tab",         // KEYCODE_TAB
        111 to "Escape",     // KEYCODE_ESCAPE
        62 to "Space",       // KEYCODE_SPACE
        21 to "ArrowLeft", 22 to "ArrowRight",
        19 to "ArrowUp", 20 to "ArrowDown",
        122 to "Home", 123 to "End",       // MOVE_HOME / MOVE_END
        92 to "PageUp", 93 to "PageDown",
        124 to "Insert",
        113 to "ControlLeft", 114 to "ControlRight",
        57 to "AltLeft", 58 to "AltRight",
        59 to "ShiftLeft", 60 to "ShiftRight",
        117 to "MetaLeft", 118 to "MetaRight",
        131 to "F1", 132 to "F2", 133 to "F3", 134 to "F4",
        135 to "F5", 136 to "F6", 137 to "F7", 138 to "F8",
        139 to "F9", 140 to "F10", 141 to "F11", 142 to "F12",
    )

    fun codeFor(keyCode: Int): String? = MAP[keyCode]

    /** Single letter/digit -> host code, for Ctrl/Alt/Win shortcuts. */
    fun shortcutCodeFor(text: String): String? {
        if (text.length != 1) return null
        val ch = text[0]
        return when {
            ch in 'a'..'z' -> "Key" + ch.uppercaseChar()
            ch in 'A'..'Z' -> "Key$ch"
            ch in '0'..'9' -> "Digit$ch"
            ch == ' ' -> "Space"
            else -> null
        }
    }
}
