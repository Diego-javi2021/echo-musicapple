package app.echomusic.tv.connect

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

class HttpReq(val method: String, val path: String, val body: String, val remoteIp: String)
class HttpRes(val code: Int, val body: String)

/**
 * Servidor HTTP/1.1 mínimo (sin dependencias) para la API JSON de Echo Connect.
 * Una petición por conexión (Connection: close), igual que lo que espera el Desktop.
 */
class MiniHttp(private val preferredPort: Int, private val handler: (HttpReq) -> HttpRes) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var running = false

    var port: Int = 0
        private set

    fun start(): Int {
        val ss = ServerSocket()
        ss.reuseAddress = true
        try {
            ss.bind(InetSocketAddress(preferredPort))
        } catch (e: Exception) {
            ss.bind(InetSocketAddress(0))
        }
        server = ss
        port = ss.localPort
        running = true
        Thread({
            while (running) {
                val s = try { ss.accept() } catch (e: Exception) { break }
                pool.execute { serve(s) }
            }
        }, "echo-connect-accept").apply { isDaemon = true }.start()
        return port
    }

    fun stop() {
        running = false
        try { server?.close() } catch (_: Exception) {}
        pool.shutdownNow()
    }

    private fun serve(s: Socket) {
        s.use { sock ->
            try {
                sock.soTimeout = 8000
                val input = BufferedInputStream(sock.getInputStream())
                val head = readHead(input) ?: return
                val lines = head.split("\r\n")
                val parts = lines[0].split(" ")
                if (parts.size < 2) return
                var len = 0
                for (l in lines.drop(1)) {
                    val i = l.indexOf(':')
                    if (i > 0 && l.substring(0, i).trim().equals("content-length", true)) len = l.substring(i + 1).trim().toIntOrNull() ?: 0
                }
                if (len > 4 * 1024 * 1024) { write(sock, HttpRes(413, "{}")); return }
                val body = ByteArray(len)
                var read = 0
                while (read < len) {
                    val n = input.read(body, read, len - read)
                    if (n < 0) break
                    read += n
                }
                val ip = (sock.remoteSocketAddress as? InetSocketAddress)?.address?.hostAddress ?: ""
                val res = try {
                    handler(HttpReq(parts[0].uppercase(), parts[1].substringBefore('?'), String(body, 0, read, Charsets.UTF_8), ip))
                } catch (e: Exception) {
                    HttpRes(500, "{\"error\":\"${e.message?.replace("\"", "'")}\"}")
                }
                write(sock, res)
            } catch (_: Exception) {
            }
        }
    }

    private fun readHead(input: BufferedInputStream): String? {
        val buf = ByteArrayOutputStream()
        var matched = 0
        val end = byteArrayOf(13, 10, 13, 10)
        while (buf.size() < 16 * 1024) {
            val b = input.read()
            if (b < 0) return null
            buf.write(b)
            matched = if (b.toByte() == end[matched]) matched + 1 else if (b.toByte() == end[0]) 1 else 0
            if (matched == 4) return buf.toString("UTF-8").dropLast(4)
        }
        return null
    }

    private fun write(sock: Socket, r: HttpRes) {
        val bytes = r.body.toByteArray(Charsets.UTF_8)
        val reason = when (r.code) { 200 -> "OK"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 405 -> "Method Not Allowed"; else -> "Error" }
        val head = "HTTP/1.1 ${r.code} $reason\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        sock.getOutputStream().apply {
            write(head.toByteArray(Charsets.US_ASCII))
            write(bytes)
            flush()
        }
    }
}
