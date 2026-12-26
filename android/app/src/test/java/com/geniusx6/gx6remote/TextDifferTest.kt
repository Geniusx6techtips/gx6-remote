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
    // Tap typing: composing grows letter by letter, sent live.
    val d = LiveTextDiffer()
    check("type h", d.onComposingText("h"), listOf(TextOp.Insert("h")))
    check("type he", d.onComposingText("he"), listOf(TextOp.Insert("e")))
    check("type hel", d.onComposingText("hel"), listOf(TextOp.Insert("l")))
    // Autocorrect/commit replaces the word + trailing space.
    check("commit hello ", d.onCommitText("hello "),
        listOf(TextOp.Insert("lo ")))
    check("composing cleared", d.composing, "")

    // Swipe typing: composing preview replaced by final word.
    val s = LiveTextDiffer()
    s.onComposingText("helo")
    // diff("helo","hello"): prefix "hel" + suffix "o", insert missing "l"
    check("swipe fix", s.onCommitText("hello"),
        listOf(TextOp.Insert("l")))

    // Backspace: eats composing first, then the PC.
    val b = LiveTextDiffer()
    b.onComposingText("abc")
    check("backspace composing", b.onDeleteSurrounding(1, 0),
        listOf(TextOp.Backspace(1)))
    check("composing after bs", b.composing, "ab")
    check("backspace past composing", b.onDeleteSurrounding(5, 0),
        listOf(TextOp.Backspace(2), TextOp.Backspace(3)))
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

    // Emoji backspace = one PC press, not two surrogate halves.
    val e = LiveTextDiffer()
    e.onComposingText("a😀")
    check("emoji backspace one press", e.onDeleteSurrounding(2, 0),
        listOf(TextOp.Backspace(1)))

    // Finish composing sends nothing (already mirrored live).
    val f = LiveTextDiffer()
    f.onComposingText("word")
    check("finish composing", f.onFinishComposing(), emptyList<TextOp>())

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
