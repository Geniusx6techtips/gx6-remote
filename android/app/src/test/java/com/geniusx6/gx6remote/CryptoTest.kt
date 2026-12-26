// GX6 Remote — crypto parity tests vs gx6remote/crypto.py vectors
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
package com.geniusx6.gx6remote

import com.geniusx6.gx6remote.crypto.GxCrypto
import com.geniusx6.gx6remote.crypto.deriveSession

fun hex(s: String): ByteArray = ByteArray(s.length / 2) {
    s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
fun check(name: String, cond: Boolean) {
    println((if (cond) "PASS " else "FAIL ") + name)
    if (!cond) kotlin.system.exitProcess(1)
}

fun main() {
    val priv = ByteArray(32) { it.toByte() }
    val priv2 = ByteArray(32) { (it + 32).toByte() }
    val pub = GxCrypto.x25519Public(priv)
    val pub2 = GxCrypto.x25519Public(priv2)
    check("x25519 public", pub.hex() ==
        "8f40c5adb68f25624ae5b214ea767a6ec94d829d3d7b5e1ad1ba6f3e2138285f")
    check("x25519 public 2", pub2.hex() ==
        "358072d6365880d1aeea329adf9121383851ed21a28e3b75e965d0d2cd166254")
    val shared = GxCrypto.x25519(priv, pub2)
    check("x25519 shared", shared.hex() ==
        "9663aa1da97e848a914a436d04163dfbb89178f107f1b5b77ed3854203382854")
    check("x25519 symmetric", GxCrypto.x25519(priv2, pub).contentEquals(shared))
    val (send, _) = deriveSession(shared, pub2, pub)
    val blob = send.seal("hello gx6".toByteArray(), "session-1".toByteArray())
    check("session seal parity with Python", blob.hex() ==
        "00000000000000002636f2ab6c420b7d95c1740699d85104a75bb76aea97d7b974")
    // Round-trip + replay + tamper
    val (s2, _) = deriveSession(shared, pub2, pub)
    val hostRecv = deriveSession(shared, pub2, pub).first
    val sealed = s2.seal("frame-data".toByteArray(), "sid".toByteArray())
    check("aead roundtrip", String(hostRecv.open(sealed, "sid".toByteArray())) == "frame-data")
    check("replay rejected", try {
        hostRecv.open(sealed, "sid".toByteArray()); false } catch (_: Exception) { true })
    val tampered = sealed.copyOf(); tampered[tampered.size - 1] =
        (tampered[tampered.size - 1].toInt() xor 1).toByte()
    val hostRecv2 = deriveSession(shared, pub2, pub).first
    check("tamper rejected", try {
        hostRecv2.open(tampered, "sid".toByteArray()); false } catch (_: Exception) { true })
    println("ALL CRYPTO TESTS PASS")
}
