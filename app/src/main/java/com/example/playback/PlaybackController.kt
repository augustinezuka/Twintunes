package com.example.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val isConnected: Boolean = false,
)

class PlaybackController(
    private val context: Context,
    private val prefs: PlaybackPrefs,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(
        PlaybackUiState(
            shuffleEnabled = prefs.shuffleEnabled,
            repeatMode = prefs.repeatMode,
        ),
    )
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: com.google.common.util.concurrent.ListenableFuture<MediaController>? = null
    private var progressJob: Job? = null

    private val trackById = java.util.concurrent.ConcurrentHashMap<String, AudioTrack>()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncFromController()
            if (isPlaying) startProgressTicker() else stopProgressTicker()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncFromController()
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            syncFromController()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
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
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { mc ->
                    controller = mc
                    mc.addListener(playerListener)
                    syncFromController()
                    if (mc.isPlaying) startProgressTicker()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
    }

    fun disconnect() {
        stopProgressTicker()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
    }

    fun indexKnownTracks(tracks: List<AudioTrack>) {
        tracks.forEach { trackById[it.id] = it }
    }

    fun playTracks(tracks: List<AudioTrack>, startIndex: Int = 0) {
        val mc = controller ?: return
        if (tracks.isEmpty()) return
        indexKnownTracks(tracks)
        val safeIndex = startIndex.coerceIn(tracks.indices)
        val mediaItems = tracks.map { it.toMediaItem() }
        mc.setMediaItems(mediaItems, safeIndex, 0L)
        mc.prepare()
        mc.play()
        syncFromController()
    }

    fun shuffleAndPlay(tracks: List<AudioTrack>) {
        val mc = controller ?: return
        if (tracks.isEmpty()) return
        indexKnownTracks(tracks)
        val shuffled = tracks.shuffled()
        mc.shuffleModeEnabled = true
        prefs.shuffleEnabled = true
        mc.setMediaItems(shuffled.map { it.toMediaItem() }, 0, 0L)
        mc.prepare()
        mc.play()
        syncFromController()
    }

    fun playQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index !in 0 until mc.mediaItemCount) return
        mc.seekTo(index, 0L)
        mc.play()
        syncFromController()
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
        val mc = controller ?: return
        indexKnownTracks(listOf(track))
        if (mc.mediaItemCount == 0) {
            playTracks(listOf(track), 0)
            return
        }
        mc.addMediaItem(track.toMediaItem())
        syncFromController()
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
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
        } else {
            if (mc.playbackState == Player.STATE_ENDED) {
                mc.seekTo(0L)
            }
            mc.play()
        }
        syncFromController()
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

        _state.value = PlaybackUiState(
            currentTrack = current,
            queue = queue,
            currentIndex = currentIdx,
            isPlaying = mc.isPlaying,
            positionMs = mc.currentPosition.coerceAtLeast(0L),
            durationMs = duration,
            shuffleEnabled = mc.shuffleModeEnabled,
            repeatMode = when (mc.repeatMode) {
                Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                else -> RepeatMode.OFF
            },
            isConnected = true,
        )
    }

    private fun AudioTrack.toMediaItem(): MediaItem {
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
            .setExtras(extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(Uri.parse(contentUri))
            .setMimeType(mimeType)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun MediaItem.toAudioTrack(): AudioTrack {
        trackById[mediaId]?.let { return it }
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
}
