package com.deskhub.app.camera

import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight authenticated LAN MJPEG HTTP server for ultra-smooth 15–20 FPS local Wi-Fi viewing.
 * Requires the exact per-session secret token `?t=<token>` shared only via the owner's private Firestore doc.
 */
class LocalLanMjpegServer {
    private val running = AtomicBoolean(false)
    private val activeClients = AtomicInteger(0)
    private val frameLock = Object()
    private val frameSeq = AtomicLong(0L)

    @Volatile
    private var latestJpeg: ByteArray? = null

    private var serverSocket: ServerSocket? = null
    private val clientPool = Executors.newCachedThreadPool()
    private var acceptThread: Thread? = null

    val token: String = UUID.randomUUID().toString().replace("-", "").take(24)

    val hasActiveClients: Boolean
        get() = activeClients.get() > 0

    @Volatile
    var streamUrl: String = ""
        private set

    fun start(): String {
        if (running.getAndSet(true)) return streamUrl
        return runCatching {
            val socket = ServerSocket(0)
            serverSocket = socket
            val port = socket.localPort
            val ip = findPrivateLanIpv4()
            streamUrl = if (ip != null) "http://$ip:$port/stream?t=$token" else ""

            acceptThread = Thread({
                while (running.get() && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        clientPool.execute { handleClient(client) }
                    } catch (_: Throwable) {
                        if (!running.get()) break
                    }
                }
            }, "DeskHubCam-LanMjpeg").apply {
                isDaemon = true
                start()
            }
            streamUrl
        }.getOrElse {
            running.set(false)
            streamUrl = ""
            ""
        }
    }

    fun refreshLanUrl(): String {
        val port = serverSocket?.localPort ?: return ""
        val ip = findPrivateLanIpv4()
        val next = if (ip != null && running.get()) "http://$ip:$port/stream?t=$token" else ""
        streamUrl = next
        return next
    }

    fun publishFrame(jpegBytes: ByteArray) {
        synchronized(frameLock) {
            latestJpeg = jpegBytes
            frameSeq.incrementAndGet()
            frameLock.notifyAll()
        }
    }

    fun stop() {
        running.set(false)
        streamUrl = ""
        synchronized(frameLock) {
            frameLock.notifyAll()
        }
        runCatching { serverSocket?.close() }
        serverSocket = null
        clientPool.shutdownNow()
    }

    private fun handleClient(socket: Socket) {
        activeClients.incrementAndGet()
        try {
            socket.soTimeout = 10_000
            socket.tcpNoDelay = true
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine().orEmpty()
            // Drain remaining request headers
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }

            val path = requestLine.split(' ').getOrNull(1).orEmpty()
            val validPath = path == "/stream?t=$token"

            val out = BufferedOutputStream(socket.getOutputStream())
            if (!validPath) {
                out.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 9\r\nConnection: close\r\n\r\nForbidden".toByteArray())
                out.flush()
                return
            }

            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                append("Pragma: no-cache\r\n")
                append("Connection: close\r\n")
                append("Content-Type: multipart/x-mixed-replace; boundary=frame\r\n\r\n")
            }
            out.write(header.toByteArray())
            out.flush()

            var lastSentSeq = -1L
            while (running.get() && !socket.isClosed) {
                val frame: ByteArray?
                val seq: Long
                synchronized(frameLock) {
                    if (frameSeq.get() == lastSentSeq && running.get()) {
                        frameLock.wait(1500L)
                    }
                    seq = frameSeq.get()
                    frame = if (seq != lastSentSeq) latestJpeg else null
                }
                if (frame != null && frame.isNotEmpty()) {
                    lastSentSeq = seq
                    val partHeader = "--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\n\r\n"
                    out.write(partHeader.toByteArray())
                    out.write(frame)
                    out.write("\r\n".toByteArray())
                    out.flush()
                }
            }
        } catch (_: Throwable) {
            // Client disconnected
        } finally {
            activeClients.decrementAndGet()
            runCatching { socket.close() }
        }
    }

    companion object {
        /**
         * Returns the device's RFC-1918 private LAN IPv4 address (192.168.x.x / 10.x.x.x / 172.16-31.x.x),
         * prioritizing wlan/wifi interfaces over cellular interfaces.
         */
        fun findPrivateLanIpv4(): String? {
            return runCatching {
                val candidates = mutableListOf<Pair<Int, String>>()
                val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
                while (ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val name = iface.name.orEmpty().lowercase()
                    val priority = when {
                        name.startsWith("wlan") || name.startsWith("ap") -> 0
                        name.startsWith("eth") -> 1
                        name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("tun") -> 10
                        else -> 5
                    }
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress && isRfc1918Private(addr.hostAddress.orEmpty())) {
                            candidates.add(priority to addr.hostAddress!!)
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second
            }.getOrNull()
        }

        internal fun isRfc1918Private(ip: String): Boolean {
            val parts = ip.split('.').mapNotNull { it.toIntOrNull() }
            if (parts.size != 4) return false
            val (a, b) = parts[0] to parts[1]
            return a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
        }
    }
}
