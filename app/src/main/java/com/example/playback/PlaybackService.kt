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
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            pushShareSnapshot()
            persistCurrentState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            pushShareSnapshot()
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(TAG, "ExoPlayer error (${error.errorCodeName}): ${error.message}", error)
            pushShareSnapshot()
        }
    }

    override fun onCreate() {
        super.onCreate()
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
                val base = super.onConnect(session, controller)
                val sessionCommands = base.availableSessionCommands
                    .buildUpon()
                    .add(SessionCommand(ACTION_SET_PREFERRED_DEVICE, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(base.availablePlayerCommands)
                    .build()
            }

            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
            ): ListenableFuture<MutableList<MediaItem>> {
                val isOwnApp = controller.uid == Process.myUid()
                val resolved = mediaItems.map { item ->
                    if (item.localConfiguration?.uri != null || !isOwnApp) {
                        item
                    } else {
                        val uri = item.requestMetadata.mediaUri
                            ?: item.mediaMetadata.extras?.getString(EXTRA_CONTENT_URI)?.let(Uri::parse)
                        if (uri != null &&
                            (uri.scheme == ContentResolver.SCHEME_CONTENT ||
                                uri.scheme == ContentResolver.SCHEME_FILE)
                        ) {
                            item.buildUpon()
                                .setUri(uri)
                                .build()
                        } else {
                            Log.w(TAG, "Unable to resolve playable URI for mediaId=${item.mediaId}")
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
