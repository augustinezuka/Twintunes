package com.example.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.example.data.local.PlaybackPrefs
import com.example.data.model.AudioTrack
import com.example.data.model.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class PlaybackUiState(
    val currentTrack: AudioTrack? = null,
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playWhenReady: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepRemainingMs: Long? = null,
    val sleepAtEndOfTrack: Boolean = false,
    val isConnected: Boolean = false,
)

class PlaybackController(
    private val context: Context,
    private val prefs: PlaybackPrefs,
    private val scope: CoroutineScope,
    private val diagnostics: PlaybackDiagnostics,
    private val trackRegistry: java.util.concurrent.ConcurrentHashMap<String, AudioTrack>,
) {
    private val _state = MutableStateFlow(
        PlaybackUiState(
            shuffleEnabled = prefs.shuffleEnabled,
            repeatMode = prefs.repeatMode,
        ),
    )
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    private var controller: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var progressJob: Job? = null
    private var sleepJob: Job? = null
    private var sleepAtEndOfTrack: Boolean = false
    private var sleepRemainingMs: Long? = null
    private var pendingAction: ((MediaController) -> Unit)? = null

    private val _sleepFinished = MutableSharedFlow<Unit>(extraBufferCapacity = 2)
    val sleepFinished: SharedFlow<Unit> = _sleepFinished.asSharedFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromController()
            if (isPlaying) startProgressTicker() else stopProgressTicker()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (sleepAtEndOfTrack && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                sleepAtEndOfTrack = false
                controller?.pause()
                _sleepFinished.tryEmit(Unit)
            }
            syncFromController()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            syncFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (sleepAtEndOfTrack && playbackState == Player.STATE_ENDED) {
                sleepAtEndOfTrack = false
                _sleepFinished.tryEmit(Unit)
            }
            syncFromController()
        }

        override fun onPlaybackParametersChanged(playbackParameters: androidx.media3.common.PlaybackParameters) {
            _state.update { it.copy(playbackSpeed = playbackParameters.speed) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val cause = error.cause?.let { " | ${it.javaClass.simpleName}: ${it.message}" }.orEmpty()
            Log.e(TAG, "Playback error (${error.errorCodeName}): ${error.message}$cause", error)
            val detail = "${error.errorCodeName}: ${error.message}$cause"
            diagnostics.recordControllerError(detail)
            _errors.tryEmit(error.errorCodeName.ifBlank { error.localizedMessage.orEmpty() })
            syncFromController()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            prefs.shuffleEnabled = shuffleModeEnabled
            _state.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            val mapped = when (repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            }
            prefs.repeatMode = mapped
            _state.update { it.copy(repeatMode = mapped) }
        }
    }

    fun connect() {
        if (controller != null || controllerFuture != null) return
        diagnostics.log("Controller", "connect() starting")
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { mc ->
                        controller = mc
                        mc.addListener(playerListener)
                        diagnostics.log("Controller", "connected (items=${mc.mediaItemCount})")
                        val action = pendingAction
                        pendingAction = null
                        if (action != null) {
                            diagnostics.log("Controller", "running queued action")
                            action(mc)
                        }
                        syncFromController()
                        if (mc.isPlaying) startProgressTicker()
                    }
                    .onFailure { throwable ->
                        Log.e(TAG, "Failed to connect MediaController", throwable)
                        controllerFuture = null
                        pendingAction = null
                        diagnostics.updateControllerState(connected = false)
                        diagnostics.recordControllerError("connect failed: ${throwable.javaClass.simpleName}: ${throwable.message}")
                        _errors.tryEmit(throwable.localizedMessage.orEmpty())
                    }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    private fun withController(action: (MediaController) -> Unit) {
        val mc = controller
        if (mc != null && mc.isConnected) {
            action(mc)
        } else {
            if (mc != null) {
                diagnostics.log("Controller", "existing controller disconnected, reconnecting")
                mc.removeListener(playerListener)
                controllerFuture?.let { MediaController.releaseFuture(it) }
                controller = null
                controllerFuture = null
            }
            pendingAction = action
            connect()
        }
    }

    fun disconnect() {
        stopProgressTicker()
        cancelSleepTimer(notify = false)
        pendingAction = null
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
    }

    fun indexKnownTracks(tracks: List<AudioTrack>) {
        tracks.forEach { trackRegistry[it.id] = it }
    }

    fun playTracks(tracks: List<AudioTrack>, startIndex: Int = 0) {
        if (tracks.isEmpty()) return
        indexKnownTracks(tracks)
        val safeIndex = startIndex.coerceIn(tracks.indices)
        val target = tracks[safeIndex]
        diagnostics.clearErrors()
        diagnostics.log("Controller", "playTracks[${safeIndex}/${tracks.size}]: ${target.id} (${target.contentUri})")
        val mediaItems = tracks.map { it.toMediaItem() }
        withController { mc ->
            val canSet = mc.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)
            val canPrepare = mc.isCommandAvailable(Player.COMMAND_PREPARE)
            val canPlay = mc.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)
            mc.setMediaItems(mediaItems, safeIndex, 0L)
            mc.prepare()
            mc.play()
            diagnostics.log(
                "Controller",
                "dispatched play: canSet=$canSet canPrep=$canPrepare canPlay=$canPlay itemsNow=${mc.mediaItemCount} reg=${trackRegistry.size}",
            )
            syncFromController()
        }
    }

    fun stopPlayback() {
        val mc = controller ?: return
        diagnostics.log("Controller", "stop()")
        mc.stop()
        mc.seekTo(0L)
        syncFromController()
    }

    fun shuffleAndPlay(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        indexKnownTracks(tracks)
        val shuffled = tracks.shuffled()
        val mediaItems = shuffled.map { it.toMediaItem() }
        withController { mc ->
            mc.shuffleModeEnabled = true
            prefs.shuffleEnabled = true
            mc.setMediaItems(mediaItems, 0, 0L)
            mc.prepare()
            mc.play()
            syncFromController()
        }
    }

    fun playQueueIndex(index: Int) {
        withController { mc ->
            if (index !in 0 until mc.mediaItemCount) return@withController
            mc.seekTo(index, 0L)
            if (mc.playbackState == Player.STATE_IDLE) {
                mc.prepare()
            }
            mc.play()
            syncFromController()
        }
    }

    fun playNext(track: AudioTrack) {
        val mc = controller ?: return
        indexKnownTracks(listOf(track))
        if (mc.mediaItemCount == 0) {
            playTracks(listOf(track), 0)
            return
        }
        val insertIndex = (mc.currentMediaItemIndex + 1).coerceAtMost(mc.mediaItemCount)
        mc.addMediaItem(insertIndex, track.toMediaItem())
        syncFromController()
    }

    fun addToQueue(track: AudioTrack) {
        addTracksToQueue(listOf(track))
    }

    fun addTracksToQueue(tracks: List<AudioTrack>) {
        if (tracks.isEmpty()) return
        indexKnownTracks(tracks)
        withController { mc ->
            if (mc.mediaItemCount == 0) {
                mc.setMediaItems(tracks.map { it.toMediaItem() }, 0, 0L)
                mc.prepare()
                mc.play()
            } else {
                mc.addMediaItems(tracks.map { it.toMediaItem() })
            }
            syncFromController()
        }
    }

    fun removeTrackIdsFromQueue(ids: Set<String>) {
        val mc = controller ?: return
        if (ids.isEmpty()) return
        for (i in mc.mediaItemCount - 1 downTo 0) {
            if (mc.getMediaItemAt(i).mediaId in ids) {
                mc.removeMediaItem(i)
            }
        }
        ids.forEach { trackRegistry.remove(it) }
        syncFromController()
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 2.5f)
        withController { mc ->
            mc.setPlaybackSpeed(clamped)
            _state.update { it.copy(playbackSpeed = clamped) }
        }
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepJob?.cancel()
        sleepJob = null
        sleepAtEndOfTrack = false
        if (minutes == null || minutes <= 0) {
            sleepRemainingMs = null
            _state.update { it.copy(sleepRemainingMs = null, sleepAtEndOfTrack = false) }
            return
        }
        sleepRemainingMs = minutes * 60_000L
        _state.update { it.copy(sleepRemainingMs = sleepRemainingMs, sleepAtEndOfTrack = false) }
        sleepJob = scope.launch {
            while (isActive) {
                val rem = sleepRemainingMs ?: break
                if (rem <= 1_000L) {
                    val mc = controller
                    if (mc != null && mc.isPlaying) {
                        val originalVol = mc.volume
                        for (step in 4 downTo 1) {
                            mc.volume = (originalVol * (step / 5f)).coerceIn(0f, 1f)
                            delay(250L)
                        }
                        mc.pause()
                        mc.volume = originalVol
                    }
                    sleepRemainingMs = null
                    _state.update { it.copy(sleepRemainingMs = null, sleepAtEndOfTrack = false) }
                    _sleepFinished.tryEmit(Unit)
                    break
                }
                delay(1_000L)
                sleepRemainingMs = (rem - 1_000L).coerceAtLeast(0L)
                _state.update { it.copy(sleepRemainingMs = sleepRemainingMs) }
            }
        }
    }

    fun setSleepAtEndOfTrack(enabled: Boolean) {
        sleepJob?.cancel()
        sleepJob = null
        sleepRemainingMs = null
        sleepAtEndOfTrack = enabled
        _state.update { it.copy(sleepRemainingMs = null, sleepAtEndOfTrack = enabled) }
    }

    fun cancelSleepTimer(notify: Boolean = false) {
        sleepJob?.cancel()
        sleepJob = null
        sleepRemainingMs = null
        sleepAtEndOfTrack = false
        _state.update { it.copy(sleepRemainingMs = null, sleepAtEndOfTrack = false) }
        if (notify) _sleepFinished.tryEmit(Unit)
    }

    fun removeFromQueue(index: Int) {
        val mc = controller ?: return
        if (index !in 0 until mc.mediaItemCount) return
        mc.removeMediaItem(index)
        syncFromController()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val mc = controller ?: return
        if (fromIndex !in 0 until mc.mediaItemCount || toIndex !in 0 until mc.mediaItemCount) return
        if (fromIndex == toIndex) return
        mc.moveMediaItem(fromIndex, toIndex)
        syncFromController()
    }

    fun clearUpcoming() {
        val mc = controller ?: return
        val currentIdx = mc.currentMediaItemIndex
        if (currentIdx < 0 || currentIdx >= mc.mediaItemCount - 1) return
        mc.removeMediaItems(currentIdx + 1, mc.mediaItemCount)
        syncFromController()
    }

    fun togglePlayPause() {
        withController { mc ->
            if (mc.isPlaying) {
                mc.pause()
            } else {
                if (mc.playbackState == Player.STATE_IDLE) {
                    mc.prepare()
                } else if (mc.playbackState == Player.STATE_ENDED) {
                    mc.seekTo(0L)
                }
                mc.play()
            }
            syncFromController()
        }
    }

    fun skipNext() {
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) {
            mc.seekToNextMediaItem()
        } else if (mc.mediaItemCount > 0) {
            mc.seekTo(0, 0L)
        }
        syncFromController()
    }

    fun skipPrevious() {
        val mc = controller ?: return
        if (mc.currentPosition > 3_500L) {
            mc.seekTo(0L)
        } else if (mc.hasPreviousMediaItem()) {
            mc.seekToPreviousMediaItem()
        } else {
            mc.seekTo(0L)
        }
        syncFromController()
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        mc.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        val next = !mc.shuffleModeEnabled
        mc.shuffleModeEnabled = next
        prefs.shuffleEnabled = next
        _state.update { it.copy(shuffleEnabled = next) }
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        val next = when (_state.value.repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        mc.repeatMode = when (next) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
        prefs.repeatMode = next
        _state.update { it.copy(repeatMode = next) }
    }

    fun setPreferredOutputDevice(deviceId: Int?) {
        val mc = controller ?: return
        val args = Bundle().apply {
            putInt(
                PlaybackService.EXTRA_DEVICE_ID,
                deviceId ?: PlaybackService.DEVICE_ID_DEFAULT,
            )
        }
        mc.sendCustomCommand(
            SessionCommand(PlaybackService.ACTION_SET_PREFERRED_DEVICE, Bundle.EMPTY),
            args,
        )
    }

    private fun startProgressTicker() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null && mc.isPlaying) {
                    val dur = mc.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update {
                        it.copy(
                            positionMs = mc.currentPosition.coerceAtLeast(0L),
                            durationMs = dur,
                        )
                    }
                }
                delay(400L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun syncFromController() {
        val mc = controller ?: return
        val count = mc.mediaItemCount
        val queue = buildList(count) {
            for (i in 0 until count) {
                val item = mc.getMediaItemAt(i)
                add(item.toAudioTrack())
            }
        }
        val currentIdx = mc.currentMediaItemIndex.takeIf { it in queue.indices } ?: -1
        val current = queue.getOrNull(currentIdx)
        val duration = mc.duration.takeIf { it > 0L } ?: current?.durationMs ?: 0L

        val isBuffering = mc.playbackState == Player.STATE_BUFFERING && mc.playWhenReady
        _state.value = PlaybackUiState(
            currentTrack = current,
            queue = queue,
            currentIndex = currentIdx,
            isPlaying = mc.isPlaying,
            isBuffering = isBuffering,
            playWhenReady = mc.playWhenReady,
            positionMs = mc.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            shuffleEnabled = mc.shuffleModeEnabled,
            repeatMode = when (mc.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            },
            playbackSpeed = mc.playbackParameters.speed,
            sleepRemainingMs = sleepRemainingMs,
            sleepAtEndOfTrack = sleepAtEndOfTrack,
            isConnected = true,
        )
        diagnostics.updateControllerState(
            connected = true,
            playbackState = mc.playbackState,
            playWhenReady = mc.playWhenReady,
            isPlaying = mc.isPlaying,
            mediaItemCount = count,
            currentIndex = currentIdx,
            positionMs = mc.currentPosition,
            durationMs = duration,
        )
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
        val uri = Uri.parse(contentUri)
        val extras = Bundle().apply {
            putString(PlaybackService.EXTRA_CONTENT_URI, contentUri)
            putString(PlaybackService.EXTRA_MIME_TYPE, mimeType)
            putString(PlaybackService.EXTRA_ALBUM_ART_URI, albumArtUri)
            putLong(PlaybackService.EXTRA_DURATION_MS, durationMs)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setArtworkUri(albumArtUri?.let(Uri::parse))
            .setDurationMs(durationMs.takeIf { it > 0L })
            .setExtras(extras)
            .build()
        val requestMetadata = MediaItem.RequestMetadata.Builder()
            .setMediaUri(uri)
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(uri)
            .setRequestMetadata(requestMetadata)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun MediaItem.toAudioTrack(): AudioTrack {
        trackRegistry[mediaId]?.let { return it }
        val extras = mediaMetadata.extras
        return AudioTrack(
            id = mediaId,
            contentUri = extras?.getString(PlaybackService.EXTRA_CONTENT_URI)
                ?: localConfiguration?.uri?.toString()
                .orEmpty(),
            title = mediaMetadata.title?.toString().orEmpty().ifBlank { "Untitled" },
            artist = mediaMetadata.artist?.toString().orEmpty(),
            album = mediaMetadata.albumTitle?.toString().orEmpty(),
            durationMs = extras?.getLong(PlaybackService.EXTRA_DURATION_MS) ?: 0L,
            albumArtUri = extras?.getString(PlaybackService.EXTRA_ALBUM_ART_URI)
                ?: mediaMetadata.artworkUri?.toString(),
            dateAddedSec = 0L,
            mimeType = extras?.getString(PlaybackService.EXTRA_MIME_TYPE)
                ?: localConfiguration?.mimeType
                ?: "audio/mpeg",
        )
    }

    companion object {
        private const val TAG = "PlaybackController"
    }
}
