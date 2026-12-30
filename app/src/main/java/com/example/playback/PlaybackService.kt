package com.example.playback

import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.ResonanceApp
import com.example.audio.SharedTrackSnapshot
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val appContainer
        get() = (application as ResonanceApp).container

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            pushShareSnapshot()
            persistCurrentState()
            val actualUri = mediaItem?.localConfiguration?.uri?.toString()
            appContainer.diagnostics.log(
                "Service",
                "transition id=${mediaItem?.mediaId ?: "null"} uri=${actualUri ?: "MISSING"}",
            )
            updateDiagnosticsPlayerState()
            val trackId = mediaItem?.mediaId
            if (!trackId.isNullOrBlank()) {
                serviceScope.launch(Dispatchers.IO) {
                    appContainer.musicRepository.recordPlay(trackId)
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            pushShareSnapshot()
            persistCurrentState()
            appContainer.diagnostics.log("Service", "isPlaying=$isPlaying")
            updateDiagnosticsPlayerState()
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            pushShareSnapshot()
            persistCurrentState()
            updateDiagnosticsPlayerState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            pushShareSnapshot()
            appContainer.diagnostics.log(
                "Service",
                "state=${PlaybackDiagnostics.stateLabel(playbackState)} pwr=${player?.playWhenReady}",
            )
            updateDiagnosticsPlayerState()
        }

        override fun onPlayerError(error: PlaybackException) {
            val cause = error.cause?.let { " | cause=${it.javaClass.simpleName}: ${it.message}" }.orEmpty()
            val detail = "${error.errorCodeName}: ${error.message}$cause"
            Log.e(TAG, "ExoPlayer error $detail", error)
            appContainer.diagnostics.recordServiceError(detail)
            updateDiagnosticsPlayerState()
            pushShareSnapshot()
        }
    }

    override fun onCreate() {
        super.onCreate()
        appContainer.diagnostics.markServiceCreated(true)
        val notificationProvider = DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(R.drawable.ic_notification_music)
        }
        setMediaNotificationProvider(notificationProvider)
        appContainer.audioOutputManager.startMonitoring()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
            .apply {
                addListener(playerListener)
                shuffleModeEnabled = appContainer.prefs.shuffleEnabled
                repeatMode = when (appContainer.prefs.repeatMode) {
                    com.example.data.model.RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                    com.example.data.model.RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                    com.example.data.model.RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                }
            }

        player = exoPlayer

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val isOwnApp = controller.uid == Process.myUid() || controller.packageName == packageName
                val builder = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                val result = if (isOwnApp) {
                    val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                        .buildUpon()
                        .add(SessionCommand(ACTION_SET_PREFERRED_DEVICE, Bundle.EMPTY))
                        .build()
                    builder
                        .setAvailableSessionCommands(sessionCommands)
                        .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                        .build()
                } else {
                    builder.build()
                }
                val canSetItems = result.availablePlayerCommands.contains(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                val canPlay = result.availablePlayerCommands.contains(Player.COMMAND_PLAY_PAUSE)
                appContainer.diagnostics.log(
                    "Service",
                    "onConnect pkg=${controller.packageName} ownApp=$isOwnApp trusted=${controller.isTrusted} canSetItems=$canSetItems canPlay=$canPlay",
                )
                return result
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
            ): ListenableFuture<MutableList<MediaItem>> {
                val isOwnApp = controller.uid == Process.myUid() || controller.packageName == packageName
                appContainer.diagnostics.log(
                    "Service",
                    "onAddMediaItems count=${mediaItems.size} ownApp=$isOwnApp reg=${appContainer.playbackTrackRegistry.size}",
                )
                val resolved = mediaItems.map { item ->
                    val existing = item.localConfiguration?.uri
                    if (existing != null) {
                        appContainer.diagnostics.updateServiceResolvedUri(existing.toString())
                        item
                    } else {
                        val registryTrack = appContainer.playbackTrackRegistry[item.mediaId]
                        val uri = registryTrack?.contentUri?.let(Uri::parse)
                            ?: if (isOwnApp) {
                                item.requestMetadata.mediaUri
                                    ?: item.mediaMetadata.extras?.getString(EXTRA_CONTENT_URI)?.let(Uri::parse)
                            } else {
                                null
                            }
                        if (uri != null &&
                            (uri.scheme == ContentResolver.SCHEME_CONTENT ||
                                uri.scheme == ContentResolver.SCHEME_FILE)
                        ) {
                            appContainer.diagnostics.updateServiceResolvedUri(uri.toString())
                            val source = if (registryTrack != null) "registry" else "ipc"
                            appContainer.diagnostics.log("Service", "resolved($source) ${item.mediaId} -> $uri")
                            item.buildUpon()
                                .setUri(uri)
                                .build()
                        } else {
                            val msg = "No playable URI for mediaId=${item.mediaId} (ownApp=$isOwnApp)"
                            Log.w(TAG, msg)
                            appContainer.diagnostics.recordServiceError(msg)
                            item
                        }
                    }
                }.toMutableList()
                return Futures.immediateFuture(resolved)
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_SET_PREFERRED_DEVICE) {
                    val isOwnApp = controller.uid == Process.myUid() || controller.packageName == packageName
                    if (!isOwnApp) {
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_PERMISSION_DENIED))
                    }
                    val deviceId = args.getInt(EXTRA_DEVICE_ID, DEVICE_ID_DEFAULT)
                    val targetDevice = if (deviceId == DEVICE_ID_DEFAULT) {
                        null
                    } else {
                        appContainer.audioOutputManager.resolveAudioDeviceInfo(deviceId)
                    }
                    player?.setPreferredAudioDevice(targetDevice)
                    appContainer.audioOutputManager.markSelectedDevice(targetDevice?.id)
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(callback)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val currentPlayer = player
        if (currentPlayer == null || !currentPlayer.playWhenReady || currentPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        persistCurrentState()
        appContainer.diagnostics.markServiceCreated(false)
        appContainer.wifiShareServer.stop()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        player = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun updateDiagnosticsPlayerState() {
        val p = player ?: return
        appContainer.diagnostics.updateServicePlayerState(
            playbackState = p.playbackState,
            playWhenReady = p.playWhenReady,
            isPlaying = p.isPlaying,
            mediaItemCount = p.mediaItemCount,
            currentIndex = p.currentMediaItemIndex,
            positionMs = p.currentPosition,
            durationMs = p.duration,
            currentUri = p.currentMediaItem?.localConfiguration?.uri?.toString(),
            suppressionReason = p.playbackSuppressionReason,
            registrySize = appContainer.playbackTrackRegistry.size,
        )
    }

    private fun pushShareSnapshot() {
        val p = player ?: return
        val item = p.currentMediaItem
        if (item == null) {
            appContainer.wifiShareServer.updateTrackSnapshot(null)
            return
        }
        val uriStr = item.localConfiguration?.uri?.toString()
            ?: item.mediaMetadata.extras?.getString(EXTRA_CONTENT_URI)
            ?: return
        val mime = item.localConfiguration?.mimeType
            ?: item.mediaMetadata.extras?.getString(EXTRA_MIME_TYPE)
            ?: "audio/mpeg"
        val duration = p.duration.takeIf { it > 0L }
            ?: item.mediaMetadata.durationMs
            ?: 0L

        val artUri = item.mediaMetadata.extras?.getString(EXTRA_ALBUM_ART_URI)
            ?: item.mediaMetadata.artworkUri?.toString()
        appContainer.wifiShareServer.updateTrackSnapshot(
            SharedTrackSnapshot(
                trackId = item.mediaId,
                contentUri = uriStr,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                durationMs = duration,
                positionMs = p.currentPosition.coerceAtLeast(0L),
                isPlaying = p.isPlaying,
                mimeType = mime,
                albumArtUri = artUri,
            ),
        )
    }

    private fun persistCurrentState() {
        val p = player ?: return
        val trackId = p.currentMediaItem?.mediaId
        if (!trackId.isNullOrBlank()) {
            appContainer.prefs.lastTrackId = trackId
            appContainer.prefs.lastPositionMs = p.currentPosition.coerceAtLeast(0L)
        }
    }

    companion object {
        private const val TAG = "PlaybackService"
        const val ACTION_SET_PREFERRED_DEVICE = "com.example.playback.SET_PREFERRED_DEVICE"
        const val EXTRA_DEVICE_ID = "device_id"
        const val DEVICE_ID_DEFAULT = -1
        const val EXTRA_CONTENT_URI = "content_uri"
        const val EXTRA_MIME_TYPE = "mime_type"
        const val EXTRA_ALBUM_ART_URI = "album_art_uri"
        const val EXTRA_DURATION_MS = "duration_ms"
    }
}
