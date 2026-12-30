package com.example

import android.app.Application
import com.example.audio.AudioOutputManager
import com.example.audio.WifiShareServer
import com.example.data.local.AppDatabase
import com.example.data.local.PlaybackPrefs
import com.example.data.model.AudioTrack
import com.example.data.repository.MediaStoreRepository
import com.example.data.repository.MusicRepository
import com.example.playback.PlaybackDiagnostics
import java.util.concurrent.ConcurrentHashMap

class AppContainer(app: Application) {
    val database: AppDatabase = AppDatabase.getInstance(app)
    val prefs: PlaybackPrefs = PlaybackPrefs(app)
    val mediaStoreRepository: MediaStoreRepository = MediaStoreRepository(app)
    val musicRepository: MusicRepository = MusicRepository(database.musicDao())
    val audioOutputManager: AudioOutputManager = AudioOutputManager(app)
    val wifiShareServer: WifiShareServer = WifiShareServer(app)
    val diagnostics: PlaybackDiagnostics = PlaybackDiagnostics(app)
    val playbackTrackRegistry: ConcurrentHashMap<String, AudioTrack> = ConcurrentHashMap()
}

class ResonanceApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
