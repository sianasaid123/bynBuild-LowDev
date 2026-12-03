package com.netshare.netshare

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.concurrent.Executors

class ProxyServer(private val port: Int) {
    private var server: ServerSocket? = null
    private val pool = Executors.newCachedThreadPool()
    @Volatile private var running = false

    fun start() {
        val s = ServerSocket()
        s.reuseAddress = true
        s.bind(InetSocketAddress(port))
        server = s
        running = true
        Thread {
            while (running) {
                try {
                    val c = s.accept()
                    pool.execute { handle(c) }
                } catch (e: Exception) {
                    if (!running) break
                    try { Thread.sleep(100) } catch (_: InterruptedException) {}
                }
            }
        }.start()
    }

    fun stop() {
        running = false
        try { server?.close() } catch (_: IOException) {}
        pool.shutdownNow()
    }

    private fun handle(client: Socket) {
        var remote: Socket? = null
        Hub.active.incrementAndGet()
        try {
            val addr = client.inetAddress
            if (!(addr.isSiteLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress)) return
            client.soTimeout = 30000
            client.tcpNoDelay = true
            val cin = BufferedInputStream(client.getInputStream())
            val cout = client.getOutputStream()
            val head = readHead(cin) ?: return
            val lines = head.split("\r\n")
            val parts = lines[0].split(" ")
            if (parts.size < 3) return
            val method = parts[0]
            val target = parts[1]
            val version = parts[2]
            if (method.equals("CONNECT", ignoreCase = true)) {
                val idx = target.lastIndexOf(':')
                val host = if (idx > 0) target.substring(0, idx).trim('[', ']') else target
                val p = if (idx > 0) (target.substring(idx + 1).toIntOrNull() ?: 443) else 443
                remote = open(host, p)
                cout.write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                cout.flush()
            } else if (target.startsWith("http://", ignoreCase = true)) {
                val u = URL(target)
                val r = open(u.host, if (u.port == -1) 80 else u.port)
                remote = r
                val path = if (u.file.isNullOrEmpty()) "/" else u.file
                val sb = StringBuilder("$method $path $version\r\n")
                for (i in 1 until lines.size) {
                    val l = lines[i]
                    if (l.isEmpty()) continue
                    val low = l.lowercase()
                    if (low.startsWith("proxy-connection:") || low.startsWith("connection:") ||
                        low.startsWith("proxy-authorization:")) continue
                    sb.append(l).append("\r\n")
                }
                sb.append("Connection: close\r\n\r\n")
                r.getOutputStream().write(sb.toString().toByteArray(Charsets.ISO_8859_1))
            } else {
                val body = "NetShare proxy is running"
                cout.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: " +
                    body.length + "\r\nConnection: close\r\n\r\n" + body).toByteArray())
                cout.flush()
                return
            }
            val rem = remote ?: return
            client.soTimeout = 300000
            rem.soTimeout = 300000
            pipe(client, cin, rem)
        } catch (e: Exception) {
            try {
                client.getOutputStream().write("HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\n\r\n".toByteArray())
            } catch (_: Exception) {}
        } finally {
            try { remote?.close() } catch (_: Exception) {}
            try { client.close() } catch (_: Exception) {}
            Hub.active.decrementAndGet()
        }
    }

    private fun open(host: String, port: Int): Socket {
        val s = Socket()
        s.connect(InetSocketAddress(host, port), 15000)
        s.tcpNoDelay = true
        return s
    }

    private fun readHead(i: InputStream): String? {
        val out = ByteArrayOutputStream()
        var last = 0
        while (out.size() < 16384) {
            val b = i.read()
            if (b < 0) return null
            out.write(b)
            last = (last shl 8) or b
            if (last == 0x0D0A0D0A) return String(out.toByteArray(), Charsets.ISO_8859_1)
        }
        return null
    }

    private fun pipe(client: Socket, cin: InputStream, remote: Socket) {
        val up = Thread {
            copy(cin, remote.getOutputStream())
            try { remote.shutdownOutput() } catch (_: Exception) {}
        }
        up.start()
        copy(remote.getInputStream(), client.getOutputStream())
        try { client.shutdownOutput() } catch (_: Exception) {}
    }

    private fun copy(i: InputStream, o: OutputStream) {
        val buf = ByteArray(16384)
        try {
            while (true) {
                val n = i.read(buf)
                if (n < 0) break
                o.write(buf, 0, n)
                o.flush()
                Hub.bytes.addAndGet(n.toLong())
            }
        } catch (_: IOException) {}
    }
}
