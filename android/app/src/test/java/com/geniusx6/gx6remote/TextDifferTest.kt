// GX6 Remote — live native-keyboard differ tests (plain JVM, no Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Run: kotlinc TextDiffer.kt TextDifferTest.kt -include-runtime -d /tmp/t.jar && java -jar /tmp/t.jar
package com.geniusx6.gx6remote

import com.geniusx6.gx6remote.input.AndroidKeyMap
import com.geniusx6.gx6remote.input.LiveTextDiffer
import com.geniusx6.gx6remote.input.TextOp

private var passed = 0
private fun check(name: String, actual: Any?, expected: Any?) {
    check(actual == expected) { "FAIL: $name\n  actual=$actual\n  expect=$expected" }
    passed++; println("ok - $name")
}

fun main() {
    // v1.4 exact typing: composing is buffered, never mirrored, so an
    // autocorrect replacement can never fire backspaces at the PC.
    val d = LiveTextDiffer()
    check("composing h buffered", d.onComposingText("h"), emptyList<TextOp>())
    check("composing he buffered", d.onComposingText("he"), emptyList<TextOp>())
    check("composing hel buffered", d.onComposingText("hel"), emptyList<TextOp>())
    check("commit exact once", d.onCommitText("hel"),
        listOf(TextOp.Insert("hel")))
    check("composing cleared", d.composing, "")
    // Per-keystroke commit (visible-password IME): live + exact.
    check("commit P", d.onCommitText("P"), listOf(TextOp.Insert("P")))
    check("commit @", d.onCommitText("@"), listOf(TextOp.Insert("@")))
    check("commit 5", d.onCommitText("5"), listOf(TextOp.Insert("5")))

    // Swipe/autocorrect: only final word sent, zero backspaces.
    val s = LiveTextDiffer()
    s.onComposingText("helo")
    check("swipe final only", s.onCommitText("hello"),
        listOf(TextOp.Insert("hello")))

    // Backspace: eats buffered composing silently, then the PC.
    val b = LiveTextDiffer()
    b.onComposingText("abc")
    check("backspace composing silent", b.onDeleteSurrounding(1, 0),
        emptyList<TextOp>())
    check("composing after bs", b.composing, "ab")
    check("backspace past composing", b.onDeleteSurrounding(5, 0),
        listOf(TextOp.Backspace(3)))
    check("backspace on PC", b.onDeleteSurrounding(1, 0),
        listOf(TextOp.Backspace(1)))
    check("forward delete", b.onDeleteSurrounding(0, 2),
        listOf(TextOp.DeleteForward(2)))

    // Commit with no composing: paste / emoji / punctuation.
    val c = LiveTextDiffer()
    check("paste", c.onCommitText("hello world"),
        listOf(TextOp.Insert("hello world")))
    check("emoji one insert", c.onCommitText("😀"),
        listOf(TextOp.Insert("😀")))
    check("enter is key op", c.onCommitText("\n"),
        listOf(TextOp.Key("Enter")))
    check("tab is key op", c.onCommitText("a\tb"),
        listOf(TextOp.Insert("a"), TextOp.Key("Tab"), TextOp.Insert("b")))
    check("empty commit", c.onCommitText(""), emptyList<TextOp>())

    // Emoji in buffer trimmed without splitting surrogate pair.
    val e = LiveTextDiffer()
    e.onComposingText("a😀")
    check("emoji buffer trim silent", e.onDeleteSurrounding(2, 0),
        emptyList<TextOp>())
    check("emoji buffer left", e.composing, "a")

    // Finish composing sends buffered text exactly once.
    val f = LiveTextDiffer()
    f.onComposingText("word")
    check("finish composing sends once", f.onFinishComposing(),
        listOf(TextOp.Insert("word")))
    check("finish again empty", f.onFinishComposing(), emptyList<TextOp>())

    // Key mapping (Android KeyEvent constants).
    check("KEYCODE_DEL", AndroidKeyMap.codeFor(67), "Backspace")
    check("KEYCODE_ENTER", AndroidKeyMap.codeFor(66), "Enter")
    check("KEYCODE_ESCAPE", AndroidKeyMap.codeFor(111), "Escape")
    check("KEYCODE_DPAD_LEFT", AndroidKeyMap.codeFor(21), "ArrowLeft")
    check("unknown key", AndroidKeyMap.codeFor(9999), null)
    check("ctrl+c code", AndroidKeyMap.shortcutCodeFor("c"), "KeyC")
    check("ctrl+1 code", AndroidKeyMap.shortcutCodeFor("1"), "Digit1")
    check("shortcut rejects word", AndroidKeyMap.shortcutCodeFor("copy"), null)

    println("TextDifferTest: $passed passed")
}
