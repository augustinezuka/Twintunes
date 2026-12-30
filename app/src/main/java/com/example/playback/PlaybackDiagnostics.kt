package com.example.playback

import android.content.Context
import android.media.AudioManager
import androidx.compose.runtime.Immutable
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Immutable
data class DiagnosticSnapshot(
    val controllerConnected: Boolean = false,
    val serviceCreated: Boolean = false,
    val playerStateLabel: String = "IDLE",
    val playWhenReady: Boolean = false,
    val isPlaying: Boolean = false,
    val mediaItemCount: Int = 0,
    val currentIndex: Int = -1,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val lastResolvedUri: String? = null,
    val lastServiceError: String? = null,
    val lastControllerError: String? = null,
    val directTonePlaying: Boolean = false,
    val musicVolume: Int = 0,
    val musicMaxVolume: Int = 0,
    val audioModeLabel: String = "UNKNOWN",
    val suppressionReason: String = "NONE",
    val registrySize: Int = 0,
    val logs: List<String> = emptyList(),
)

class PlaybackDiagnostics(private val context: Context) {

    private val _state = MutableStateFlow(DiagnosticSnapshot())
    val state: StateFlow<DiagnosticSnapshot> = _state.asStateFlow()

    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun refreshAudioEnvironment() {
        val am = context.getSystemService(AudioManager::class.java)
        val vol = am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        val maxVol = am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 0
        val modeLabel = when (am?.mode) {
            AudioManager.MODE_NORMAL -> "MODE_NORMAL"
            AudioManager.MODE_RINGTONE -> "MODE_RINGTONE"
            AudioManager.MODE_IN_CALL -> "MODE_IN_CALL"
            AudioManager.MODE_IN_COMMUNICATION -> "MODE_IN_COMMUNICATION"
            else -> "MODE_${am?.mode ?: -1}"
        }
        _state.update {
            it.copy(
                musicVolume = vol,
                musicMaxVolume = maxVol,
                audioModeLabel = modeLabel,
            )
        }
    }

    fun markServiceCreated(created: Boolean) {
        _state.update { it.copy(serviceCreated = created) }
        log("Service", if (created) "onCreate()" else "onDestroy()")
    }

    fun updateServiceResolvedUri(uri: String?) {
        _state.update { it.copy(lastResolvedUri = uri) }
    }

    fun updateServicePlayerState(
        playbackState: Int,
        playWhenReady: Boolean,
        isPlaying: Boolean,
        mediaItemCount: Int,
        currentIndex: Int,
        positionMs: Long,
        durationMs: Long,
        currentUri: String?,
        suppressionReason: Int = Player.PLAYBACK_SUPPRESSION_REASON_NONE,
        registrySize: Int = 0,
    ) {
        _state.update {
            it.copy(
                playerStateLabel = stateLabel(playbackState),
                playWhenReady = playWhenReady,
                isPlaying = isPlaying,
                mediaItemCount = mediaItemCount,
                currentIndex = currentIndex,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                lastResolvedUri = currentUri ?: it.lastResolvedUri,
                suppressionReason = suppressionLabel(suppressionReason),
                registrySize = registrySize,
            )
        }
    }

    fun recordServiceError(message: String) {
        _state.update { it.copy(lastServiceError = message) }
        log("Service ERROR", message)
    }

    fun updateControllerState(
        connected: Boolean,
        playbackState: Int? = null,
        playWhenReady: Boolean? = null,
        isPlaying: Boolean? = null,
        mediaItemCount: Int? = null,
        currentIndex: Int? = null,
        positionMs: Long? = null,
        durationMs: Long? = null,
    ) {
        _state.update { current ->
            current.copy(
                controllerConnected = connected,
                playerStateLabel = playbackState?.let(::stateLabel) ?: current.playerStateLabel,
                playWhenReady = playWhenReady ?: current.playWhenReady,
                isPlaying = isPlaying ?: current.isPlaying,
                mediaItemCount = mediaItemCount ?: current.mediaItemCount,
                currentIndex = currentIndex ?: current.currentIndex,
                positionMs = positionMs?.coerceAtLeast(0L) ?: current.positionMs,
                durationMs = durationMs?.coerceAtLeast(0L) ?: current.durationMs,
            )
        }
    }

    fun recordControllerError(message: String) {
        _state.update { it.copy(lastControllerError = message) }
        log("Controller ERROR", message)
    }

    fun clearErrors() {
        _state.update { it.copy(lastServiceError = null, lastControllerError = null) }
    }

    fun setDirectTonePlaying(playing: Boolean) {
        _state.update { it.copy(directTonePlaying = playing) }
    }

    fun log(source: String, message: String) {
        val stamp = synchronized(timeFormat) { timeFormat.format(Date()) }
        val entry = "$stamp [$source] $message"
        _state.update { current ->
            val updated = (current.logs + entry).takeLast(MAX_LOG_LINES)
            current.copy(logs = updated)
        }
    }

    fun clearLogs() {
        _state.update {
            it.copy(
                logs = emptyList(),
                lastServiceError = null,
                lastControllerError = null,
            )
        }
    }

    fun formatReport(outputSummary: String): String {
        refreshAudioEnvironment()
        val s = _state.value
        return buildString {
            appendLine("=== Resonance Playback Diagnostics ===")
            appendLine("Service created: ${s.serviceCreated}")
            appendLine("Controller connected: ${s.controllerConnected}")
            appendLine("Player state: ${s.playerStateLabel} (playWhenReady=${s.playWhenReady}, isPlaying=${s.isPlaying})")
            appendLine("Queue: count=${s.mediaItemCount}, index=${s.currentIndex}")
            appendLine("Position: ${s.positionMs}ms / ${s.durationMs}ms")
            appendLine("Media volume: ${s.musicVolume}/${s.musicMaxVolume} (${s.audioModeLabel})")
            appendLine("Suppression: ${s.suppressionReason} | Registry: ${s.registrySize}")
            appendLine("Output: $outputSummary")
            appendLine("Last resolved URI: ${s.lastResolvedUri ?: "NONE"}")
            appendLine("Service error: ${s.lastServiceError ?: "NONE"}")
            appendLine("Controller error: ${s.lastControllerError ?: "NONE"}")
            appendLine("--- Events (${s.logs.size}) ---")
            s.logs.forEach { appendLine(it) }
        }.trimEnd()
    }

    companion object {
        private const val MAX_LOG_LINES = 60

        fun stateLabel(state: Int): String = when (state) {
            Player.STATE_IDLE -> "IDLE"
            Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"
            Player.STATE_ENDED -> "ENDED"
            else -> "UNKNOWN($state)"
        }

        fun suppressionLabel(reason: Int): String = when (reason) {
            Player.PLAYBACK_SUPPRESSION_REASON_NONE -> "NONE"
            Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "AUDIO_FOCUS_LOSS"
            Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT -> "UNSUITABLE_OUTPUT"
            else -> "REASON($reason)"
        }
    }
}
