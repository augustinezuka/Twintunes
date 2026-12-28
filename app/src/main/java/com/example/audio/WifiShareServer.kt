package com.example.audio

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

@Immutable
data class SharedTrackSnapshot(
    val trackId: String,
    val contentUri: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val positionMs: Long,
    val isPlaying: Boolean,
    val mimeType: String,
    val capturedAtMs: Long = System.currentTimeMillis(),
)

@Immutable
data class WifiShareState(
    val isRunning: Boolean = false,
    val shareUrl: String? = null,
    val listenerCount: Int = 0,
    val error: Boolean = false,
)

class WifiShareServer(private val context: Context) {

    private val _state = MutableStateFlow(WifiShareState())
    val state: StateFlow<WifiShareState> = _state.asStateFlow()

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var sessionToken: String = ""

    @Volatile
    private var currentSnapshot: SharedTrackSnapshot? = null

    @Volatile
    private var running = false

    private val activeListeners = ConcurrentHashMap<String, Long>()
    private val activeConnections = AtomicInteger(0)
    private val executor = Executors.newCachedThreadPool()

    fun updateTrackSnapshot(snapshot: SharedTrackSnapshot?) {
        currentSnapshot = snapshot
        pruneListeners()
    }

    fun start(localIp: String): Boolean {
        if (running) {
            val port = serverSocket?.localPort ?: return false
            val url = "http://$localIp:$port/?t=$sessionToken"
            _state.update { it.copy(isRunning = true, shareUrl = url, error = false) }
            return true
        }

        return try {
            val socket = runCatching {
                ServerSocket(PREFERRED_PORT, 8, InetAddress.getByName("0.0.0.0"))
            }.getOrElse {
                ServerSocket(0, 8, InetAddress.getByName("0.0.0.0"))
            }
            sessionToken = generateToken()
            serverSocket = socket
            running = true
            activeListeners.clear()

            val url = "http://$localIp:${socket.localPort}/?t=$sessionToken"
            _state.value = WifiShareState(
                isRunning = true,
                shareUrl = url,
                listenerCount = 0,
                error = false,
            )

            executor.execute { acceptLoop(socket) }
            true
        } catch (_: Exception) {
            running = false
            _state.value = WifiShareState(isRunning = false, shareUrl = null, error = true)
            false
        }
    }

    fun stop() {
        running = false
        activeListeners.clear()
        val socket = serverSocket
        serverSocket = null
        runCatching { socket?.close() }
        _state.value = WifiShareState(isRunning = false, shareUrl = null, listenerCount = 0, error = false)
    }

    private fun acceptLoop(socket: ServerSocket) {
        while (running && !socket.isClosed) {
            try {
                val client = socket.accept()
                if (activeConnections.get() >= MAX_CONCURRENT_CONNECTIONS) {
                    runCatching { client.close() }
                    continue
                }
                activeConnections.incrementAndGet()
                executor.execute {
                    try {
                        client.soTimeout = SOCKET_TIMEOUT_MS
                        handleClient(client)
                    } catch (_: Exception) {
                        // Ignore client disconnects
                    } finally {
                        activeConnections.decrementAndGet()
                        runCatching { client.close() }
                    }
                }
            } catch (_: SocketException) {
                break
            } catch (_: Exception) {
                if (!running) break
            }
        }
    }

    private fun handleClient(client: Socket) {
        val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
        val requestLine = reader.readLine() ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0]
        val fullPath = parts[1]

        val headers = mutableMapOf<String, String>()
        var line = reader.readLine()
        while (!line.isNullOrEmpty()) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }
            line = reader.readLine()
        }

        val out = BufferedOutputStream(client.getOutputStream())
        if (method != "GET" && method != "HEAD") {
            sendSimpleResponse(out, "405 Method Not Allowed", "text/plain", "Method not allowed".toByteArray())
            return
        }

        val pathOnly = fullPath.substringBefore('?')
        val query = parseQuery(fullPath.substringAfter('?', ""))
        val providedToken = query["t"]

        if (providedToken != sessionToken) {
            sendSimpleResponse(out, "403 Forbidden", "text/plain", "Invalid session token".toByteArray())
            return
        }

        when (pathOnly) {
            "/", "/index.html" -> {
                val htmlBytes = buildPlayerHtml(sessionToken).toByteArray(Charsets.UTF_8)
                sendSimpleResponse(out, "200 OK", "text/html; charset=utf-8", htmlBytes, headOnly = method == "HEAD")
            }

            "/api/state" -> {
                val clientId = query["cid"]?.takeIf { it.length in 4..48 }
                if (clientId != null) {
                    activeListeners[clientId] = System.currentTimeMillis()
                    pruneListeners()
                }
                val jsonBytes = buildStateJson().toByteArray(Charsets.UTF_8)
                sendSimpleResponse(
                    out,
                    "200 OK",
                    "application/json; charset=utf-8",
                    jsonBytes,
                    extraHeaders = listOf("Cache-Control: no-store"),
                    headOnly = method == "HEAD",
                )
            }

            "/api/audio" -> {
                val requestedTrackId = query["trackId"]
                val snapshot = currentSnapshot
                if (snapshot == null || (requestedTrackId != null && requestedTrackId != snapshot.trackId)) {
                    sendSimpleResponse(out, "404 Not Found", "text/plain", "No matching track".toByteArray())
                    return
                }
                streamAudioTrack(out, snapshot, headers["range"], headOnly = method == "HEAD")
            }

            else -> {
                sendSimpleResponse(out, "404 Not Found", "text/plain", "Not found".toByteArray())
            }
        }
    }

    private fun streamAudioTrack(
        out: BufferedOutputStream,
        snapshot: SharedTrackSnapshot,
        rangeHeader: String?,
        headOnly: Boolean,
    ) {
        val uri = Uri.parse(snapshot.contentUri)
        val afd = runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r") }.getOrNull()
        val totalLength = afd?.length ?: -1L
        val mime = snapshot.mimeType.ifBlank { "audio/mpeg" }

        if (afd == null) {
            sendSimpleResponse(out, "404 Not Found", "text/plain", "Audio unavailable".toByteArray())
            return
        }

        afd.use { descriptor ->
            val rawStart: Long
            val rawEnd: Long
            val isPartial: Boolean

            if (totalLength > 0L && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
                val startStr = spec.substringBefore('-')
                val endStr = spec.substringAfter('-', "")
                rawStart = startStr.toLongOrNull()?.coerceIn(0L, totalLength - 1L) ?: 0L
                rawEnd = endStr.toLongOrNull()?.coerceIn(rawStart, totalLength - 1L) ?: (totalLength - 1L)
                isPartial = true
            } else {
                rawStart = 0L
                rawEnd = if (totalLength > 0L) totalLength - 1L else -1L
                isPartial = false
            }

            val headerBuilder = StringBuilder()
            if (isPartial && totalLength > 0L) {
                headerBuilder.append("HTTP/1.1 206 Partial Content\r\n")
                headerBuilder.append("Content-Range: bytes $rawStart-$rawEnd/$totalLength\r\n")
                headerBuilder.append("Content-Length: ${rawEnd - rawStart + 1L}\r\n")
            } else {
                headerBuilder.append("HTTP/1.1 200 OK\r\n")
                if (totalLength > 0L) {
                    headerBuilder.append("Content-Length: $totalLength\r\n")
                }
            }
            headerBuilder.append("Content-Type: $mime\r\n")
            headerBuilder.append("Accept-Ranges: bytes\r\n")
            headerBuilder.append("Cache-Control: no-store\r\n")
            headerBuilder.append("Connection: close\r\n\r\n")
            out.write(headerBuilder.toString().toByteArray(Charsets.US_ASCII))
            out.flush()

            if (headOnly) return

            BufferedInputStream(descriptor.createInputStream()).use { input ->
                var toSkip = rawStart
                while (toSkip > 0L) {
                    val skipped = input.skip(toSkip)
                    if (skipped <= 0L) {
                        val b = input.read()
                        if (b == -1) break
                        toSkip -= 1L
                    } else {
                        toSkip -= skipped
                    }
                }

                val buffer = ByteArray(16 * 1024)
                var remaining = if (totalLength > 0L) rawEnd - rawStart + 1L else Long.MAX_VALUE
                while (remaining > 0L && running) {
                    val readLimit = minOf(buffer.size.toLong(), remaining).toInt()
                    val count = input.read(buffer, 0, readLimit)
                    if (count <= 0) break
                    out.write(buffer, 0, count)
                    if (totalLength > 0L) remaining -= count
                }
                out.flush()
            }
        }
    }

    private fun buildStateJson(): String {
        val snap = currentSnapshot
        val now = System.currentTimeMillis()
        val obj = JSONObject()
        if (snap == null) {
            obj.put("hasTrack", false)
            obj.put("isPlaying", false)
            obj.put("serverTimeMs", now)
        } else {
            val projectedPos = if (snap.isPlaying) {
                (snap.positionMs + (now - snap.capturedAtMs).coerceAtLeast(0L))
                    .coerceIn(0L, snap.durationMs.coerceAtLeast(1L))
            } else {
                snap.positionMs
            }
            obj.put("hasTrack", true)
            obj.put("trackId", snap.trackId)
            obj.put("title", snap.title)
            obj.put("artist", snap.artist)
            obj.put("durationMs", snap.durationMs)
            obj.put("positionMs", projectedPos)
            obj.put("isPlaying", snap.isPlaying)
            obj.put("serverTimeMs", now)
        }
        return obj.toString()
    }

    private fun pruneListeners() {
        val cutoff = System.currentTimeMillis() - LISTENER_STALE_MS
        activeListeners.entries.removeIf { it.value < cutoff }
        val count = activeListeners.size
        _state.update { if (it.listenerCount != count) it.copy(listenerCount = count) else it }
    }

    private fun sendSimpleResponse(
        out: BufferedOutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: List<String> = emptyList(),
        headOnly: Boolean = false,
    ) {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 $status\r\n")
        sb.append("Content-Type: $contentType\r\n")
        sb.append("Content-Length: ${body.size}\r\n")
        for (h in extraHeaders) sb.append("$h\r\n")
        sb.append("Connection: close\r\n\r\n")
        out.write(sb.toString().toByteArray(Charsets.US_ASCII))
        if (!headOnly) out.write(body)
        out.flush()
    }

    private fun parseQuery(queryString: String): Map<String, String> {
        if (queryString.isBlank()) return emptyMap()
        val result = mutableMapOf<String, String>()
        for (pair in queryString.split('&')) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val key = runCatching { URLDecoder.decode(pair.substring(0, eq), "UTF-8") }.getOrNull() ?: continue
                val value = runCatching { URLDecoder.decode(pair.substring(eq + 1), "UTF-8") }.getOrNull() ?: ""
                result[key] = value
            }
        }
        return result
    }

    private fun generateToken(): String {
        val bytes = ByteArray(6)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun buildPlayerHtml(token: String): String {
        return """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>Resonance — Live Listening</title>
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  background: radial-gradient(circle at top, #271b05 0%, #0b0d10 55%);
                  color: #f1f5f9;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  padding: 24px;
                }
                .card {
                  width: 100%;
                  max-width: 400px;
                  background: #13171c;
                  border: 1px solid #27303c;
                  border-radius: 28px;
                  padding: 32px 24px;
                  text-align: center;
                  box-shadow: 0 24px 64px rgba(0,0,0,0.45);
                }
                .badge {
                  display: inline-block;
                  font-size: 11px;
                  letter-spacing: 0.12em;
                  text-transform: uppercase;
                  color: #fde68a;
                  background: #3e2904;
                  border-radius: 999px;
                  padding: 6px 12px;
                  margin-bottom: 24px;
                }
                h1 {
                  margin: 0 0 8px;
                  font-size: 24px;
                  line-height: 1.25;
                }
                p.artist {
                  margin: 0 0 28px;
                  font-size: 15px;
                  color: #94a3b8;
                }
                .bar {
                  width: 100%;
                  height: 6px;
                  border-radius: 999px;
                  background: #232a34;
                  overflow: hidden;
                  margin-bottom: 10px;
                }
                .fill {
                  height: 100%;
                  width: 0%;
                  background: #f59e0b;
                  transition: width 0.35s linear;
                }
                .times {
                  display: flex;
                  justify-content: space-between;
                  font-size: 12px;
                  color: #94a3b8;
                  font-variant-numeric: tabular-nums;
                  margin-bottom: 28px;
                }
                button {
                  width: 100%;
                  border: none;
                  border-radius: 16px;
                  padding: 16px 20px;
                  font-size: 16px;
                  font-weight: 600;
                  cursor: pointer;
                  background: #f59e0b;
                  color: #1d1200;
                }
                .status {
                  margin-top: 16px;
                  font-size: 13px;
                  color: #94a3b8;
                }
              </style>
            </head>
            <body>
              <div class="card">
                <div class="badge">Resonance Live</div>
                <h1 id="title">Connecting...</h1>
                <p class="artist" id="artist">Waiting for playback</p>
                <div class="bar"><div class="fill" id="fill"></div></div>
                <div class="times"><span id="cur">0:00</span><span id="dur">0:00</span></div>
                <button id="btn">Tap to Listen in Sync</button>
                <div class="status" id="status">Tap once to unlock audio on your device</div>
                <audio id="audio" preload="auto"></audio>
              </div>
              <script>
                const token = "$token";
                const cid = "c" + Math.random().toString(36).slice(2, 12);
                const audio = document.getElementById("audio");
                const titleEl = document.getElementById("title");
                const artistEl = document.getElementById("artist");
                const fillEl = document.getElementById("fill");
                const curEl = document.getElementById("cur");
                const durEl = document.getElementById("dur");
                const btn = document.getElementById("btn");
                const statusEl = document.getElementById("status");
                let unlocked = false;
                let currentTrackId = null;

                function fmt(ms) {
                  const s = Math.max(0, Math.floor(ms / 1000));
                  const m = Math.floor(s / 60);
                  const r = s % 60;
                  return m + ":" + (r < 10 ? "0" : "") + r;
                }

                btn.addEventListener("click", async () => {
                  unlocked = true;
                  btn.textContent = "Synced";
                  statusEl.textContent = "Listening live";
                  try { await audio.play(); } catch (_) {}
                  poll();
                });

                async function poll() {
                  try {
                    const res = await fetch("/api/state?t=" + encodeURIComponent(token) + "&cid=" + encodeURIComponent(cid), { cache: "no-store" });
                    if (!res.ok) return;
                    const data = await res.json();
                    if (!data.hasTrack) {
                      titleEl.textContent = "Nothing playing";
                      artistEl.textContent = "Start a song on the host phone";
                      if (!audio.paused) audio.pause();
                      return;
                    }
                    titleEl.textContent = data.title || "Untitled";
                    artistEl.textContent = data.artist || "";
                    durEl.textContent = fmt(data.durationMs || 0);
                    curEl.textContent = fmt(data.positionMs || 0);
                    const pct = data.durationMs > 0 ? Math.min(100, (data.positionMs / data.durationMs) * 100) : 0;
                    fillEl.style.width = pct.toFixed(1) + "%";

                    if (currentTrackId !== data.trackId) {
                      currentTrackId = data.trackId;
                      audio.src = "/api/audio?t=" + encodeURIComponent(token) + "&trackId=" + encodeURIComponent(data.trackId);
                      audio.load();
                    }

                    if (unlocked) {
                      const targetSec = (data.positionMs || 0) / 1000;
                      if (data.isPlaying) {
                        if (Math.abs((audio.currentTime || 0) - targetSec) > 0.75) {
                          try { audio.currentTime = targetSec; } catch (_) {}
                        }
                        if (audio.paused) {
                          try { await audio.play(); } catch (_) {}
                        }
                        statusEl.textContent = "Playing in sync";
                      } else {
                        if (!audio.paused) audio.pause();
                        statusEl.textContent = "Paused by host";
                      }
                    }
                  } catch (_) {
                    statusEl.textContent = "Reconnecting...";
                  }
                }

                poll();
                setInterval(poll, 1400);
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    companion object {
        private const val PREFERRED_PORT = 8765
        private const val MAX_CONCURRENT_CONNECTIONS = 4
        private const val SOCKET_TIMEOUT_MS = 15_000
        private const val LISTENER_STALE_MS = 5_000L
    }
}
