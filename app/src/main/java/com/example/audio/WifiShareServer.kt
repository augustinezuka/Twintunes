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
data class PartyListener(
    val id: String,
    val name: String,
    val delayOffsetMs: Int,
    val lastSeenMs: Long,
)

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
    val albumArtUri: String? = null,
    val capturedAtMs: Long = System.currentTimeMillis(),
)

@Immutable
data class WifiShareState(
    val isRunning: Boolean = false,
    val shareUrl: String? = null,
    val listenerCount: Int = 0,
    val listeners: List<PartyListener> = emptyList(),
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

    private val activeListeners = ConcurrentHashMap<String, PartyListener>()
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
                ServerSocket(PREFERRED_PORT, 16, InetAddress.getByName("0.0.0.0"))
            }.getOrElse {
                ServerSocket(0, 16, InetAddress.getByName("0.0.0.0"))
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
                listeners = emptyList(),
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
        _state.value = WifiShareState(
            isRunning = false,
            shareUrl = null,
            listenerCount = 0,
            listeners = emptyList(),
            error = false,
        )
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
                    val existing = activeListeners[clientId]
                    val rawName = query["name"]?.trim()?.take(28)
                    val safeName = rawName?.takeIf { it.isNotEmpty() }
                        ?: existing?.name
                        ?: "Speaker ${activeListeners.size + 1}"
                    val delayMs = query["delay"]?.toIntOrNull()?.coerceIn(-300, 300)
                        ?: existing?.delayOffsetMs
                        ?: 0
                    activeListeners[clientId] = PartyListener(
                        id = clientId,
                        name = sanitizeLabel(safeName),
                        delayOffsetMs = delayMs,
                        lastSeenMs = System.currentTimeMillis(),
                    )
                    pruneListeners()
                }
                val jsonBytes = buildStateJson(query["t0"]).toByteArray(Charsets.UTF_8)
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

            "/api/art" -> {
                val snapshot = currentSnapshot
                val artUriStr = snapshot?.albumArtUri
                if (artUriStr.isNullOrBlank()) {
                    sendSimpleResponse(out, "404 Not Found", "text/plain", "No artwork".toByteArray())
                    return
                }
                streamArtwork(out, artUriStr, headOnly = method == "HEAD")
            }

            else -> {
                sendSimpleResponse(out, "404 Not Found", "text/plain", "Not found".toByteArray())
            }
        }
    }

    private fun streamArtwork(
        out: BufferedOutputStream,
        artUriStr: String,
        headOnly: Boolean,
    ) {
        val uri = Uri.parse(artUriStr)
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            sendSimpleResponse(out, "404 Not Found", "text/plain", "Artwork unavailable".toByteArray())
            return
        }
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "image/jpeg"
        sendSimpleResponse(
            out = out,
            status = "200 OK",
            contentType = mime,
            body = bytes,
            extraHeaders = listOf("Cache-Control: max-age=60"),
            headOnly = headOnly,
        )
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

    private fun buildStateJson(t0Echo: String?): String {
        val snap = currentSnapshot
        val now = System.currentTimeMillis()
        val obj = JSONObject()
        obj.put("serverTimeMs", now)
        obj.put("listenerCount", activeListeners.size)
        t0Echo?.toLongOrNull()?.let { obj.put("t0", it) }

        if (snap == null) {
            obj.put("hasTrack", false)
            obj.put("isPlaying", false)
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
            obj.put("hasArt", !snap.albumArtUri.isNullOrBlank())
        }
        return obj.toString()
    }

    private fun pruneListeners() {
        val cutoff = System.currentTimeMillis() - LISTENER_STALE_MS
        activeListeners.entries.removeIf { it.value.lastSeenMs < cutoff }
        val sorted = activeListeners.values.sortedBy { it.name.lowercase() }
        _state.update {
            if (it.listenerCount != sorted.size || it.listeners != sorted) {
                it.copy(listenerCount = sorted.size, listeners = sorted)
            } else {
                it
            }
        }
    }

    private fun sanitizeLabel(raw: String): String {
        return raw.replace(Regex("[\\r\\n<>]"), "").trim().ifEmpty { "Speaker" }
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
              <title>Resonance — Party Sync</title>
              <style>
                * { box-sizing: border-box; }
                body {
                  margin: 0;
                  min-height: 100vh;
                  display: flex;
                  align-items: center;
                  justify-content: center;
                  background:
                    radial-gradient(circle at 25% 15%, rgba(45, 212, 191, 0.22), transparent 45%),
                    radial-gradient(circle at 80% 85%, rgba(96, 165, 250, 0.18), transparent 45%),
                    #090E17;
                  color: #F0F6FC;
                  font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
                  padding: 20px;
                }
                .card {
                  width: 100%;
                  max-width: 400px;
                  background: rgba(16, 23, 37, 0.92);
                  border: 1px solid rgba(45, 212, 191, 0.22);
                  border-radius: 28px;
                  padding: 24px;
                  text-align: center;
                  box-shadow: 0 28px 68px rgba(0, 0, 0, 0.52);
                  backdrop-filter: blur(18px);
                }
                .top {
                  display: flex;
                  justify-content: space-between;
                  align-items: center;
                  margin-bottom: 18px;
                }
                .badge {
                  display: inline-flex;
                  align-items: center;
                  gap: 6px;
                  font-size: 11px;
                  font-weight: 600;
                  letter-spacing: 0.08em;
                  text-transform: uppercase;
                  color: #A7F3EB;
                  background: rgba(45, 212, 191, 0.14);
                  border-radius: 999px;
                  padding: 6px 12px;
                }
                .dot {
                  width: 7px;
                  height: 7px;
                  border-radius: 50%;
                  background: #2DD4BF;
                  animation: pulse 1.3s ease-in-out infinite;
                }
                @keyframes pulse { 0%, 100% { opacity: 0.45; } 50% { opacity: 1; } }
                .count {
                  font-size: 12px;
                  color: #93A4BC;
                }
                .artWrap {
                  width: 196px;
                  height: 196px;
                  margin: 0 auto 18px;
                  border-radius: 22px;
                  overflow: hidden;
                  background: #151E30;
                  box-shadow: 0 18px 36px rgba(0, 0, 0, 0.45);
                  display: none;
                }
                .artWrap img { width: 100%; height: 100%; object-fit: cover; display: block; }
                h1 {
                  margin: 0 0 6px;
                  font-size: 22px;
                  line-height: 1.25;
                }
                p.artist {
                  margin: 0 0 20px;
                  font-size: 14px;
                  color: #93A4BC;
                }
                .bar {
                  width: 100%;
                  height: 5px;
                  border-radius: 999px;
                  background: #23304A;
                  overflow: hidden;
                  margin-bottom: 8px;
                }
                .fill {
                  height: 100%;
                  width: 0%;
                  background: linear-gradient(90deg, #2DD4BF, #60A5FA);
                  transition: width 0.3s linear;
                }
                .times {
                  display: flex;
                  justify-content: space-between;
                  font-size: 11px;
                  color: #93A4BC;
                  font-variant-numeric: tabular-nums;
                  margin-bottom: 20px;
                }
                button {
                  width: 100%;
                  border: none;
                  border-radius: 16px;
                  padding: 15px 18px;
                  font-size: 15px;
                  font-weight: 700;
                  cursor: pointer;
                  background: #2DD4BF;
                  color: #022622;
                }
                .panel {
                  margin-top: 18px;
                  padding: 14px;
                  border-radius: 16px;
                  background: #151E30;
                  text-align: left;
                }
                .fieldLabel {
                  display: flex;
                  justify-content: space-between;
                  font-size: 11px;
                  color: #93A4BC;
                  margin-bottom: 6px;
                  text-transform: uppercase;
                  letter-spacing: 0.06em;
                }
                input[type="text"] {
                  width: 100%;
                  background: #090E17;
                  color: #F0F6FC;
                  border: 1px solid #23304A;
                  border-radius: 10px;
                  padding: 9px 11px;
                  font-size: 14px;
                  margin-bottom: 12px;
                }
                input[type="range"] {
                  width: 100%;
                  accent-color: #2DD4BF;
                }
                .status {
                  margin-top: 14px;
                  font-size: 12px;
                  color: #93A4BC;
                }
              </style>
            </head>
            <body>
              <div class="card">
                <div class="top">
                  <div class="badge"><span class="dot"></span> Party Sync</div>
                  <div class="count" id="count">1 speaker</div>
                </div>
                <div class="artWrap" id="artWrap"><img id="art" alt="Album cover" /></div>
                <h1 id="title">Connecting…</h1>
                <p class="artist" id="artist">Waiting for host playback</p>
                <div class="bar"><div class="fill" id="fill"></div></div>
                <div class="times"><span id="cur">0:00</span><span id="dur">0:00</span></div>
                <button id="btn">Tap to Sync This Speaker</button>

                <div class="panel">
                  <div class="fieldLabel"><span>Speaker name</span></div>
                  <input id="nameInput" type="text" maxlength="28" placeholder="e.g. Patio Speaker 2" />
                  <div class="fieldLabel">
                    <span>Delay calibration</span>
                    <span id="delayVal">0 ms</span>
                  </div>
                  <input id="delaySlider" type="range" min="-300" max="300" step="10" value="0" />
                </div>

                <div class="status" id="status">Pair this phone to a Bluetooth speaker, then tap above</div>
                <audio id="audio" preload="auto"></audio>
              </div>
              <script>
                const token = "$token";
                const savedId = localStorage.getItem("res_cid");
                const cid = savedId || ("s" + Math.random().toString(36).slice(2, 11));
                localStorage.setItem("res_cid", cid);

                const audio = document.getElementById("audio");
                const titleEl = document.getElementById("title");
                const artistEl = document.getElementById("artist");
                const fillEl = document.getElementById("fill");
                const curEl = document.getElementById("cur");
                const durEl = document.getElementById("dur");
                const countEl = document.getElementById("count");
                const artWrap = document.getElementById("artWrap");
                const artImg = document.getElementById("art");
                const btn = document.getElementById("btn");
                const statusEl = document.getElementById("status");
                const nameInput = document.getElementById("nameInput");
                const delaySlider = document.getElementById("delaySlider");
                const delayVal = document.getElementById("delayVal");

                nameInput.value = localStorage.getItem("res_name") || "Speaker";
                delaySlider.value = localStorage.getItem("res_delay") || "0";
                delayVal.textContent = delaySlider.value + " ms";

                nameInput.addEventListener("input", () => localStorage.setItem("res_name", nameInput.value));
                delaySlider.addEventListener("input", () => {
                  const v = Number(delaySlider.value) || 0;
                  delayVal.textContent = (v > 0 ? "+" : "") + v + " ms";
                  localStorage.setItem("res_delay", String(v));
                });

                let unlocked = false;
                let currentTrackId = null;
                let currentArtTrackId = null;
                let clockOffsetMs = 0;

                function fmt(ms) {
                  const s = Math.max(0, Math.floor(ms / 1000));
                  const m = Math.floor(s / 60);
                  const r = s % 60;
                  return m + ":" + (r < 10 ? "0" : "") + r;
                }

                btn.addEventListener("click", async () => {
                  unlocked = true;
                  btn.textContent = "Listening in Sync";
                  statusEl.textContent = "Synced to host clock";
                  try { await audio.play(); } catch (_) {}
                  poll();
                });

                async function poll() {
                  try {
                    const t0 = Date.now();
                    const nm = encodeURIComponent((nameInput.value || "Speaker").trim());
                    const dl = encodeURIComponent(delaySlider.value || "0");
                    const res = await fetch(
                      "/api/state?t=" + encodeURIComponent(token) +
                      "&cid=" + encodeURIComponent(cid) +
                      "&name=" + nm +
                      "&delay=" + dl +
                      "&t0=" + t0,
                      { cache: "no-store" }
                    );
                    if (!res.ok) return;
                    const data = await res.json();
                    const t1 = Date.now();
                    const rtt = Math.max(0, t1 - t0);
                    if (typeof data.serverTimeMs === "number") {
                      const est = data.serverTimeMs + rtt / 2 - t1;
                      clockOffsetMs = clockOffsetMs === 0 ? est : (clockOffsetMs * 0.7 + est * 0.3);
                    }
                    const n = data.listenerCount || 1;
                    countEl.textContent = n + (n === 1 ? " speaker" : " speakers");

                    if (!data.hasTrack) {
                      titleEl.textContent = "Nothing playing";
                      artistEl.textContent = "Start a song on the host phone";
                      artWrap.style.display = "none";
                      if (!audio.paused) audio.pause();
                      return;
                    }

                    titleEl.textContent = data.title || "Untitled";
                    artistEl.textContent = data.artist || "";
                    if (data.hasArt && currentArtTrackId !== data.trackId) {
                      currentArtTrackId = data.trackId;
                      artImg.src = "/api/art?t=" + encodeURIComponent(token) + "&trackId=" + encodeURIComponent(data.trackId);
                      artWrap.style.display = "block";
                    } else if (!data.hasArt) {
                      artWrap.style.display = "none";
                    }

                    const offsetMs = Number(delaySlider.value) || 0;
                    const hostNow = Date.now() + clockOffsetMs;
                    const elapsedSinceServer = Math.max(0, hostNow - (data.serverTimeMs || hostNow));
                    const targetMs = data.isPlaying
                      ? Math.max(0, (data.positionMs || 0) + elapsedSinceServer + offsetMs)
                      : Math.max(0, data.positionMs || 0);

                    durEl.textContent = fmt(data.durationMs || 0);
                    curEl.textContent = fmt(targetMs);
                    const pct = data.durationMs > 0 ? Math.min(100, (targetMs / data.durationMs) * 100) : 0;
                    fillEl.style.width = pct.toFixed(1) + "%";

                    if (currentTrackId !== data.trackId) {
                      currentTrackId = data.trackId;
                      audio.src = "/api/audio?t=" + encodeURIComponent(token) + "&trackId=" + encodeURIComponent(data.trackId);
                      audio.load();
                    }

                    if (unlocked) {
                      const targetSec = targetMs / 1000;
                      if (data.isPlaying) {
                        const drift = (audio.currentTime || 0) - targetSec;
                        if (Math.abs(drift) > 0.28) {
                          try { audio.currentTime = targetSec; } catch (_) {}
                          audio.playbackRate = 1.0;
                        } else if (Math.abs(drift) > 0.06) {
                          audio.playbackRate = drift > 0 ? 0.96 : 1.04;
                        } else {
                          audio.playbackRate = 1.0;
                        }
                        if (audio.paused) {
                          try { await audio.play(); } catch (_) {}
                        }
                        statusEl.textContent = "In sync (drift " + Math.round(drift * 1000) + " ms · RTT " + rtt + " ms)";
                      } else {
                        if (!audio.paused) audio.pause();
                        audio.playbackRate = 1.0;
                        statusEl.textContent = "Paused by host";
                      }
                    }
                  } catch (_) {
                    statusEl.textContent = "Reconnecting…";
                  }
                }

                poll();
                setInterval(poll, 550);
              </script>
            </body>
            </html>
        """.trimIndent()
    }

    companion object {
        private const val PREFERRED_PORT = 8765
        private const val MAX_CONCURRENT_CONNECTIONS = 16
        private const val SOCKET_TIMEOUT_MS = 15_000
        private const val LISTENER_STALE_MS = 5_000L
    }
}
