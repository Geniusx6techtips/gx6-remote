// GX6 Remote — minimal RFC 6455 WebSocket client (ws + wss)
// Copyright (c) 2026 GeniusX6 (Adhip Pandey) — MIT licence
package com.geniusx6.gx6remote.net

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.SecureRandom
import java.util.Base64
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class WsClient(private val url: String) {
    private lateinit var socket: Socket
    private lateinit var input: DataInputStream
    private lateinit var output: OutputStream
    private val rng = SecureRandom()
    private val sendLock = Any()
    @Volatile var closed = false; private set

    fun connect(timeoutMs: Int = 15000) {
        val uri = URI(url)
        val secure = uri.scheme == "wss" || uri.scheme == "https"
        val port = if (uri.port > 0) uri.port else if (secure) 443 else 80
        val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") +
            (uri.rawQuery?.let { "?$it" } ?: "")
        socket = if (secure) {
            // wss:// via Cloudflare Tunnel / Caddy / VPS: SNI + hostname
            // verification are required or the tunnel serves the wrong cert.
            ((SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket() as SSLSocket).apply {
                    sslParameters = sslParameters.apply {
                        serverNames = listOf(SNIHostName(uri.host))
                        endpointIdentificationAlgorithm = "HTTPS"
                    }
                    connect(InetSocketAddress(uri.host, port), timeoutMs)
                    soTimeout = timeoutMs
                    startHandshake()
                }
        } else Socket().apply {
            connect(InetSocketAddress(uri.host, port), timeoutMs); soTimeout = timeoutMs
        }
        socket.tcpNoDelay = true
        input = DataInputStream(BufferedInputStream(socket.getInputStream(), 65536))
        output = socket.getOutputStream()
        val key = Base64.getEncoder().encodeToString(ByteArray(16).also { rng.nextBytes(it) })
        val hostHeader = if (port == 80 || port == 443) uri.host else "${uri.host}:$port"
        val req = "GET $path HTTP/1.1\r\nHost: $hostHeader\r\n" +
            "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
            "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n\r\n"
        output.write(req.toByteArray(Charsets.US_ASCII)); output.flush()
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val b = input.read(); check(b >= 0) { "relay closed during handshake" }
            head.append(b.toChar()); check(head.length < 16384) { "handshake too large" }
        }
        check(head.contains("101")) { "relay refused WebSocket: ${head.lineSequence().firstOrNull()}" }
        socket.soTimeout = 0
    }

    fun sendText(text: String) = sendFrame(0x1, text.toByteArray(Charsets.UTF_8))
    fun sendBinary(data: ByteArray) = sendFrame(0x2, data)

    private fun sendFrame(opcode: Int, payload: ByteArray) {
        synchronized(sendLock) {
            check(!closed) { "socket closed" }
            val mask = ByteArray(4).also { rng.nextBytes(it) }
            val head = ByteArrayOutputStream()
            head.write(0x80 or opcode)
            when {
                payload.size < 126 -> head.write(0x80 or payload.size)
                payload.size < 65536 -> { head.write(0x80 or 126)
                    head.write(payload.size ushr 8); head.write(payload.size) }
                else -> { head.write(0x80 or 127)
                    for (i in 7 downTo 0) head.write((payload.size.toLong() ushr (8 * i)).toInt()) }
            }
            head.write(mask)
            val masked = ByteArray(payload.size) {
                (payload[it].toInt() xor mask[it % 4].toInt()).toByte() }
            output.write(head.toByteArray()); output.write(masked); output.flush()
        }
    }

    /** Returns (opcode, payload); opcode 1 text, 2 binary. Handles ping/close/fragmentation. */
    fun recv(): Pair<Int, ByteArray> {
        var fragOpcode = -1
        val frag = ByteArrayOutputStream()
        while (true) {
            val b0 = input.readUnsignedByte()
            val b1 = input.readUnsignedByte()
            val fin = b0 and 0x80 != 0
            val opcode = b0 and 0x0f
            val masked = b1 and 0x80 != 0
            var len = (b1 and 0x7f).toLong()
            if (len == 126L) len = input.readUnsignedShort().toLong()
            else if (len == 127L) len = input.readLong()
            check(len in 0..64_000_000) { "frame too large" }
            val mask = if (masked) ByteArray(4).also { input.readFully(it) } else null
            val payload = ByteArray(len.toInt()).also { input.readFully(it) }
            if (mask != null) for (i in payload.indices)
                payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
            when (opcode) {
                0x9 -> sendFrame(0xA, payload) // ping -> pong
                0x8 -> { closed = true; throw IllegalStateException("relay closed connection") }
                0x0 -> { frag.write(payload); if (fin) return fragOpcode to frag.toByteArray() }
                else -> if (fin) return opcode to payload
                        else { fragOpcode = opcode; frag.write(payload) }
            }
        }
    }

    fun close() {
        closed = true
        try { sendFrame(0x8, ByteArray(0)) } catch (_: Exception) {}
        try { socket.close() } catch (_: Exception) {}
    }
}
