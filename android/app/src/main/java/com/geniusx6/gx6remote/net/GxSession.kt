// GX6 Remote — controller session protocol (Android)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
// Same wire protocol as gx6remote/client.py + controller/index.html:
// request_session -> waiting_approval -> session_established -> E2E
// messages (4-byte header len || JSON header || payload) inside AEAD.
package com.geniusx6.gx6remote.net

import android.util.Base64
import com.geniusx6.gx6remote.crypto.GxCrypto
import com.geniusx6.gx6remote.crypto.SessionCipher
import com.geniusx6.gx6remote.crypto.deriveSession
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class GxSession(
    private val relayUrl: String,
    private val deviceId: String,
    private val pairingCode: String,
    private val controllerId: String = "GX6 Android",
    private val listener: Listener,
) {
    interface Listener {
        fun onStatus(text: String)
        fun onConnected(sessionId: String, hostFingerprint: String)
        fun onFrame(jpeg: ByteArray, width: Int, height: Int, privacy: Boolean)
        fun onMessage(type: String, header: JSONObject)
        fun onClosed(reason: String)
    }

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "gx6-session").apply { isDaemon = true } }
    private val sender = Executors.newSingleThreadExecutor { r ->
        Thread(r, "gx6-sender").apply { isDaemon = true } }
    private var ws: WsClient? = null
    private var sendCipher: SessionCipher? = null
    private var recvCipher: SessionCipher? = null
    @Volatile var sessionId: String? = null; private set
    @Volatile private var running = false
    val bytesIn = AtomicLong(0); val bytesOut = AtomicLong(0)
    val framesIn = AtomicLong(0)
    @Volatile var lastFrameAt = 0L; private set
    private val rng = SecureRandom()

    fun start() {
        running = true
        io.execute {
            try { connectAndRun() }
            catch (e: Exception) {
                if (running) listener.onClosed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun connectAndRun() {
        val (priv, pub) = GxCrypto.generateKeypair()
        val base = relayUrl.trimEnd('/')
        val url = "$base/ws?role=controller&device=" +
            URLEncoder.encode(deviceId, "UTF-8")
        listener.onStatus("Connecting to relay…")
        val client = WsClient(url).also { ws = it }
        client.connect()
        client.sendText(JSONObject()
            .put("type", "request_session")
            .put("pairing_code", pairingCode)
            .put("controller_pubkey", Base64.encodeToString(pub, Base64.NO_WRAP))
            .put("controller_id", controllerId).toString())
        listener.onStatus("Pairing code sent — waiting for host…")
        while (true) {
            val (opcode, payload) = client.recv()
            if (opcode != 1) continue
            val msg = JSONObject(String(payload, Charsets.UTF_8))
            when (msg.optString("type")) {
                "waiting_approval" -> listener.onStatus(
                    "Waiting for the person at the PC to approve. " +
                    "Only approve if you started this session.")
                "session_established" -> {
                    val hostPub = Base64.decode(msg.getString("host_pubkey"), Base64.DEFAULT)
                    val shared = GxCrypto.x25519(priv, hostPub)
                    val (send, recv) = deriveSession(shared, hostPub, pub)
                    sendCipher = send; recvCipher = recv
                    sessionId = msg.getString("session_id")
                    listener.onConnected(sessionId!!, GxCrypto.fingerprint(hostPub))
                    sendMessage(JSONObject().put("type", "hello")
                        .put("controller_id", controllerId))
                    readLoop(client)
                    return
                }
                else -> throw IllegalStateException(
                    msg.optString("error", "relay said: $msg"))
            }
        }
    }

    private fun readLoop(client: WsClient) {
        val aad = sessionId!!.toByteArray()
        while (running) {
            val (opcode, payload) = client.recv()
            bytesIn.addAndGet(payload.size.toLong())
            if (opcode == 2) {
                val plain = recvCipher!!.open(payload, aad)
                val headLen = ((plain[0].toInt() and 0xff) shl 24) or
                    ((plain[1].toInt() and 0xff) shl 16) or
                    ((plain[2].toInt() and 0xff) shl 8) or (plain[3].toInt() and 0xff)
                val header = JSONObject(String(plain, 4, headLen, Charsets.UTF_8))
                val body = plain.copyOfRange(4 + headLen, plain.size)
                if (header.optString("type") == "frame") {
                    framesIn.incrementAndGet(); lastFrameAt = System.currentTimeMillis()
                    listener.onFrame(body, header.optInt("width"), header.optInt("height"),
                        header.optBoolean("privacy"))
                } else listener.onMessage(header.optString("type"), header)
            } else {
                val msg = JSONObject(String(payload, Charsets.UTF_8))
                if (msg.optString("type") == "session_closed") {
                    listener.onClosed(msg.optString("reason", "session closed")); return
                }
            }
        }
    }

    fun sendMessage(header: JSONObject, payload: ByteArray = ByteArray(0)) {
        val cipher = sendCipher ?: return
        val client = ws ?: return
        val sid = sessionId ?: return
        sender.execute {
            try {
                header.put("v", 1)
                val head = header.toString().toByteArray(Charsets.UTF_8)
                val plain = ByteArray(4 + head.size + payload.size)
                plain[0] = (head.size ushr 24).toByte(); plain[1] = (head.size ushr 16).toByte()
                plain[2] = (head.size ushr 8).toByte(); plain[3] = head.size.toByte()
                head.copyInto(plain, 4); payload.copyInto(plain, 4 + head.size)
                val blob = cipher.seal(plain, sid.toByteArray())
                bytesOut.addAndGet(blob.size.toLong())
                client.sendBinary(blob)
            } catch (e: Exception) { listener.onClosed(e.message ?: "send failed") }
        }
    }

    fun sendInput(event: JSONObject) =
        sendMessage(JSONObject().put("type", "input").put("event", event))
    fun sendText(text: String) =
        sendInput(JSONObject().put("kind", "text").put("text", text))
    fun sendClipboard(text: String) =
        sendMessage(JSONObject().put("type", "clipboard").put("text", text))
    fun setPrivacy(blank: Boolean) =
        sendMessage(JSONObject().put("type", "privacy").put("blank", blank))
    fun kill() = sendMessage(JSONObject().put("type", "kill"))

    /** Chunked, SHA-256-verified file send (256KB chunks, protocol.py parity). */
    fun sendFile(name: String, data: ByteArray, onProgress: (Int) -> Unit) {
        val transferId = ByteArray(8).also { rng.nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val sha = MessageDigest.getInstance("SHA-256").digest(data)
            .joinToString("") { "%02x".format(it) }
        val chunk = 256 * 1024
        val total = maxOf(1, (data.size + chunk - 1) / chunk)
        for (i in 0 until total) {
            val part = data.copyOfRange(i * chunk, minOf(data.size, (i + 1) * chunk))
            sendMessage(JSONObject().put("type", "file_chunk")
                .put("transfer_id", transferId).put("name", name)
                .put("index", i).put("total", total)
                .put("size", data.size).put("sha256", sha), part)
            onProgress((i + 1) * 100 / total)
        }
    }

    fun close() {
        running = false
        try { ws?.sendText(JSONObject().put("type", "session_close").toString()) }
        catch (_: Exception) {}
        ws?.close(); io.shutdownNow(); sender.shutdownNow()
    }
}
