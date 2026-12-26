// GX6 Remote — E2E crypto core (Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// X25519 (RFC 7748) + HKDF-SHA256 (RFC 5869) + ChaCha20-Poly1305
// (RFC 8439), byte-identical to gx6remote/crypto.py and the web
// controller. No third-party crypto.
package com.geniusx6.gx6remote.crypto

import java.math.BigInteger
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object GxCrypto {
    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val A24: BigInteger = BigInteger.valueOf(121665)
    private val rng = SecureRandom()

    // ------------------------------------------------------------ X25519
    private fun clamp(k: ByteArray): BigInteger {
        require(k.size == 32)
        val b = k.copyOf()
        b[0] = (b[0].toInt() and 248).toByte()
        b[31] = ((b[31].toInt() and 127) or 64).toByte()
        return leToBig(b)
    }

    private fun leToBig(b: ByteArray): BigInteger {
        val be = ByteArray(b.size + 1)
        for (i in b.indices) be[b.size - i] = b[i]
        return BigInteger(be)
    }

    private fun bigToLe(v: BigInteger, len: Int = 32): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(len)
        for (i in 0 until minOf(len, be.size)) out[i] = be[be.size - 1 - i]
        return out
    }

    fun x25519(privateKey: ByteArray, peerPublic: ByteArray): ByteArray {
        require(peerPublic.size == 32)
        val k = clamp(privateKey)
        val u = leToBig(peerPublic).and(BigInteger.ONE.shiftLeft(255).subtract(BigInteger.ONE))
        var x1 = u; var x2 = BigInteger.ONE; var z2 = BigInteger.ZERO
        var x3 = u; var z3 = BigInteger.ONE; var swap = 0
        for (t in 254 downTo 0) {
            val kt = if (k.testBit(t)) 1 else 0
            swap = swap xor kt
            if (swap == 1) { val tx = x2; x2 = x3; x3 = tx; val tz = z2; z2 = z3; z3 = tz }
            swap = kt
            val a = x2.add(z2).mod(P); val aa = a.multiply(a).mod(P)
            val b = x2.subtract(z2).mod(P); val bb = b.multiply(b).mod(P)
            val e = aa.subtract(bb).mod(P)
            val c = x3.add(z3).mod(P); val d = x3.subtract(z3).mod(P)
            val da = d.multiply(a).mod(P); val cb = c.multiply(b).mod(P)
            x3 = da.add(cb).let { it.multiply(it).mod(P) }
            z3 = x1.multiply(da.subtract(cb).let { it.multiply(it).mod(P) }).mod(P)
            x2 = aa.multiply(bb).mod(P)
            z2 = e.multiply(aa.add(A24.multiply(e).mod(P)).mod(P)).mod(P)
        }
        if (swap == 1) { val tx = x2; x2 = x3; x3 = tx; val tz = z2; z2 = z3; z3 = tz }
        val result = x2.multiply(z2.modPow(P.subtract(BigInteger.TWO), P)).mod(P)
        val out = bigToLe(result)
        require(out.any { it != 0.toByte() }) { "X25519 all-zero shared secret" }
        return out
    }

    fun x25519Public(privateKey: ByteArray): ByteArray =
        x25519(privateKey, ByteArray(32).also { it[0] = 9 })

    fun generateKeypair(): Pair<ByteArray, ByteArray> {
        val priv = ByteArray(32).also { rng.nextBytes(it) }
        return priv to x25519Public(priv)
    }

    fun fingerprint(publicKey: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(publicKey)
            .joinToString("") { "%02x".format(it) }.substring(0, 16)

    // -------------------------------------------------------------- HKDF
    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    fun hkdf(ikm: ByteArray, salt: ByteArray?, info: ByteArray, length: Int): ByteArray {
        val prk = hmac(salt ?: ByteArray(32), ikm)
        var okm = ByteArray(0); var t = ByteArray(0); var counter = 1
        while (okm.size < length) {
            t = hmac(prk, t + info + byteArrayOf(counter.toByte()))
            okm += t; counter++
        }
        return okm.copyOf(length)
    }

    // ---------------------------------------------------------- ChaCha20
    private fun rotl(v: Int, n: Int) = (v shl n) or (v ushr (32 - n))
    private fun quarter(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
        x[a] += x[b]; x[d] = rotl(x[d] xor x[a], 16)
        x[c] += x[d]; x[b] = rotl(x[b] xor x[c], 12)
        x[a] += x[b]; x[d] = rotl(x[d] xor x[a], 8)
        x[c] += x[d]; x[b] = rotl(x[b] xor x[c], 7)
    }
    private fun leInt(b: ByteArray, off: Int): Int =
        (b[off].toInt() and 0xff) or ((b[off + 1].toInt() and 0xff) shl 8) or
        ((b[off + 2].toInt() and 0xff) shl 16) or ((b[off + 3].toInt() and 0xff) shl 24)

    fun chachaBlock(key: ByteArray, counter: Int, nonce: ByteArray): ByteArray {
        val consts = "expand 32-byte k".toByteArray(Charsets.US_ASCII)
        val state = IntArray(16)
        for (i in 0 until 4) state[i] = leInt(consts, i * 4)
        for (i in 0 until 8) state[4 + i] = leInt(key, i * 4)
        state[12] = counter
        for (i in 0 until 3) state[13 + i] = leInt(nonce, i * 4)
        val x = state.copyOf()
        repeat(10) {
            quarter(x, 0, 4, 8, 12); quarter(x, 1, 5, 9, 13)
            quarter(x, 2, 6, 10, 14); quarter(x, 3, 7, 11, 15)
            quarter(x, 0, 5, 10, 15); quarter(x, 1, 6, 11, 12)
            quarter(x, 2, 7, 8, 13); quarter(x, 3, 4, 9, 14)
        }
        val out = ByteArray(64)
        for (i in 0 until 16) {
            val v = x[i] + state[i]
            out[i * 4] = v.toByte(); out[i * 4 + 1] = (v ushr 8).toByte()
            out[i * 4 + 2] = (v ushr 16).toByte(); out[i * 4 + 3] = (v ushr 24).toByte()
        }
        return out
    }

    fun chachaXor(key: ByteArray, counter: Int, nonce: ByteArray, data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        var off = 0; var ctr = counter
        while (off < data.size) {
            val block = chachaBlock(key, ctr++, nonce)
            val n = minOf(64, data.size - off)
            for (i in 0 until n) out[off + i] = (data[off + i].toInt() xor block[i].toInt()).toByte()
            off += n
        }
        return out
    }

    // ---------------------------------------------------------- Poly1305
    fun poly1305(msg: ByteArray, key: ByteArray): ByteArray {
        val r = leToBig(key.copyOfRange(0, 16))
            .and(BigInteger("0ffffffc0ffffffc0ffffffc0fffffff", 16))
        val s = leToBig(key.copyOfRange(16, 32))
        val p = BigInteger.ONE.shiftLeft(130).subtract(BigInteger.valueOf(5))
        var acc = BigInteger.ZERO
        var i = 0
        while (i < msg.size) {
            val n = minOf(16, msg.size - i)
            val chunk = msg.copyOfRange(i, i + n)
            val num = leToBig(chunk).add(BigInteger.ONE.shiftLeft(8 * n))
            acc = acc.add(num).multiply(r).mod(p)
            i += n
        }
        val tag = acc.add(s).and(BigInteger.ONE.shiftLeft(128).subtract(BigInteger.ONE))
        return bigToLe(tag, 16)
    }

    // -------------------------------------------------------------- AEAD
    private fun pad16(d: ByteArray) = ByteArray((16 - d.size % 16) % 16)
    private fun le64(v: Long) = ByteArray(8) { (v ushr (8 * it)).toByte() }

    fun aeadEncrypt(key: ByteArray, nonce: ByteArray, plaintext: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        val polyKey = chachaBlock(key, 0, nonce).copyOf(32)
        val ct = chachaXor(key, 1, nonce, plaintext)
        val macData = aad + pad16(aad) + ct + pad16(ct) + le64(aad.size.toLong()) + le64(ct.size.toLong())
        return ct + poly1305(macData, polyKey)
    }

    fun aeadDecrypt(key: ByteArray, nonce: ByteArray, ctAndTag: ByteArray, aad: ByteArray = ByteArray(0)): ByteArray {
        require(ctAndTag.size >= 16) { "ciphertext too short" }
        val ct = ctAndTag.copyOf(ctAndTag.size - 16)
        val tag = ctAndTag.copyOfRange(ctAndTag.size - 16, ctAndTag.size)
        val polyKey = chachaBlock(key, 0, nonce).copyOf(32)
        val macData = aad + pad16(aad) + ct + pad16(ct) + le64(aad.size.toLong()) + le64(ct.size.toLong())
        val expected = poly1305(macData, polyKey)
        require(MessageDigest.isEqual(expected, tag)) { "AEAD authentication failed" }
        return chachaXor(key, 1, nonce, ct)
    }
}

/** One direction of an E2E session; counter-prefixed, replay-proof. */
class SessionCipher(private val key: ByteArray, private val prefix: ByteArray) {
    private var sendCounter = 0L
    private var recvLast = -1L
    @Synchronized fun seal(plaintext: ByteArray, aad: ByteArray): ByteArray {
        val counter = sendCounter++
        val nonce = prefix + be64(counter)
        return be64(counter) + GxCrypto.aeadEncrypt(key, nonce, plaintext, aad)
    }
    @Synchronized fun open(blob: ByteArray, aad: ByteArray): ByteArray {
        require(blob.size >= 24) { "sealed message too short" }
        val counter = be64Read(blob)
        require(counter > recvLast) { "replayed/out-of-order counter $counter" }
        val nonce = prefix + blob.copyOf(8)
        val pt = GxCrypto.aeadDecrypt(key, nonce, blob.copyOfRange(8, blob.size), aad)
        recvLast = counter
        return pt
    }
    private fun be64(v: Long) = ByteArray(8) { (v ushr (8 * (7 - it))).toByte() }
    private fun be64Read(b: ByteArray): Long {
        var v = 0L; for (i in 0 until 8) v = (v shl 8) or (b[i].toLong() and 0xff); return v
    }
}

fun deriveSession(shared: ByteArray, hostPub: ByteArray, controllerPub: ByteArray):
        Pair<SessionCipher, SessionCipher> {
    val salt = MessageDigest.getInstance("SHA-256")
        .digest("GX6-Remote-v1".toByteArray() + hostPub + controllerPub)
    val okm = GxCrypto.hkdf(shared, salt, "gx6-remote-v1 session keys".toByteArray(), 72)
    val c2h = SessionCipher(okm.copyOfRange(0, 32), okm.copyOfRange(32, 36))
    val h2c = SessionCipher(okm.copyOfRange(36, 68), okm.copyOfRange(68, 72))
    return c2h to h2c // controller role: (send, recv)
}
