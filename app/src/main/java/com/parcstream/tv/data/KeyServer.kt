package com.parcstream.tv.data

import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URLDecoder
import kotlin.concurrent.thread

/**
 * A tiny web page served on the home network while the API keys page is open, so keys can be
 * pasted from a phone instead of typed with the TV remote. The address carries a random
 * token, and the server stops as soon as the page closes.
 */
class KeyServer(private val onKeys: (omdb: String?, tmdb: String?, mdblist: String?) -> Unit) {
    private var server: ServerSocket? = null
    private val token = (1..6).map { "abcdefghjkmnpqrstuvwxyz23456789".random() }.joinToString("")

    /** The address to open on the phone, or null when there is no local network. */
    var url: String? = null
        private set

    fun start() {
        if (server != null) return
        val socket = (8765..8775).firstNotNullOfOrNull { port -> runCatching { ServerSocket(port) }.getOrNull() } ?: return
        server = socket
        val ip = localAddress() ?: run { stop(); return }
        url = "http://$ip:${socket.localPort}/$token"
        thread(isDaemon = true, name = "key-server") {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                runCatching { client.soTimeout = 5000; handle(client) }
                runCatching { client.close() }
            }
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        url = null
    }

    private fun handle(client: java.net.Socket) {
        val input = client.getInputStream().bufferedReader()
        val request = input.readLine() ?: return
        var length = 0
        while (true) {
            val line = input.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("content-length:", ignoreCase = true)) length = line.substringAfter(':').trim().toIntOrNull() ?: 0
        }
        val parts = request.split(' ')
        val path = parts.getOrNull(1).orEmpty()
        val out = client.getOutputStream()
        if (path != "/$token") { respond(out, 404, "Not found"); return }
        if (parts[0] == "POST") {
            val body = CharArray(length.coerceIn(0, 4096)).also { input.read(it) }.concatToString()
            val fields = body.split('&').mapNotNull { pair ->
                val (k, v) = pair.split('=', limit = 2).let { it[0] to it.getOrElse(1) { "" } }
                k to URLDecoder.decode(v, "UTF-8").trim()
            }.toMap()
            onKeys(fields["omdb"]?.ifEmpty { null }, fields["tmdb"]?.ifEmpty { null }, fields["mdb"]?.ifEmpty { null })
            respond(out, 200, page("Saved. You can look at your TV now: it checks the keys and shows the result."))
        } else respond(out, 200, page(null))
    }

    private fun respond(out: java.io.OutputStream, code: Int, body: String) {
        val bytes = body.toByteArray()
        out.write("HTTP/1.1 $code OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun page(message: String?) = """<!doctype html><html><head><meta name=viewport content="width=device-width,initial-scale=1">
<title>Parc Stream keys</title><style>body{font-family:system-ui;background:#0f0f11;color:#fff;max-width:480px;margin:24px auto;padding:0 16px}
input{width:100%;box-sizing:border-box;padding:14px;margin:6px 0 18px;border-radius:10px;border:1px solid #444;background:#1b1b1f;color:#fff;font-size:16px}
button{width:100%;padding:14px;border:0;border-radius:10px;background:#f5b640;color:#0f0f11;font-size:17px;font-weight:700}small{color:#a6a6ae}</style></head><body>
<h2>Parc Stream keys</h2>${if (message != null) "<p>$message</p>" else ""}
<form method=post><label>OMDb key (Rotten Tomatoes scores)</label><input name=omdb autocomplete=off autocapitalize=off>
<label>TMDB key (In cinemas)</label><input name=tmdb autocomplete=off autocapitalize=off>
<label>MDBList key (lists, Letterboxd)</label><input name=mdb autocomplete=off autocapitalize=off>
<button>Send to TV</button><p><small>Leave a box empty to keep what is already on the TV.</small></p></form></body></html>"""

    private fun localAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .firstOrNull { it is java.net.Inet4Address && it.isSiteLocalAddress && !it.isLoopbackAddress }?.hostAddress
    }.getOrNull()
}
