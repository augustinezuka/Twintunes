package com.example.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ResonanceApp
import com.example.audio.AudioOutputState
import com.example.audio.SharedTrackSnapshot
import com.example.audio.WifiShareState
import com.example.data.model.AudioTrack
import com.example.data.model.LibraryTab
import com.example.data.model.PlaylistSummary
import com.example.data.model.PlaylistWithTracks
import com.example.data.model.SortOption
import com.example.playback.PlaybackController
import com.example.playback.PlaybackUiState
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.LIBRARY,
    val hasAudioPermission: Boolean = false,
    val isScanning: Boolean = false,
    val allTracks: List<AudioTrack> = emptyList(),
    val filteredTracks: List<AudioTrack> = emptyList(),
    val recentlyPlayedTracks: List<AudioTrack> = emptyList(),
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.TITLE,
    val playlists: List<PlaylistSummary> = emptyList(),
    val selectedPlaylist: PlaylistWithTracks? = null,
    val showRecentlyPlayed: Boolean = false,
    val showNowPlaying: Boolean = false,
    val showOutputSheet: Boolean = false,
    val trackForPlaylistPicker: AudioTrack? = null,
    val showCreatePlaylistDialog: Boolean = false,
    val playlistToRename: PlaylistSummary? = null,
    val playlistToDelete: PlaylistSummary? = null,
    val showAddSongsToPlaylist: Boolean = false,
    val pendingSaveQueueAsPlaylist: Boolean = false,
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as ResonanceApp).container
    private val mediaStoreRepo = container.mediaStoreRepository
    private val musicRepo = container.musicRepository
    private val prefs = container.prefs
    val audioOutputManager = container.audioOutputManager
    private val wifiShareServer = container.wifiShareServer

    private val playbackController = PlaybackController(
        context = application,
        prefs = prefs,
        scope = viewModelScope,
    )

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val outputState: StateFlow<AudioOutputState> = audioOutputManager.state
    val wifiShareState: StateFlow<WifiShareState> = wifiShareServer.state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _deviceTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _selectedTab = MutableStateFlow(LibraryTab.LIBRARY)
    private val _hasAudioPermission = MutableStateFlow(false)
    private val _isScanning = MutableStateFlow(false)
    private val _searchQuery = MutableStateFlow("")
    private val _sortOption = MutableStateFlow(prefs.sortOption)
    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    private val _showRecentlyPlayed = MutableStateFlow(false)
    private val _showNowPlaying = MutableStateFlow(false)
    private val _showOutputSheet = MutableStateFlow(false)
    private val _trackForPlaylistPicker = MutableStateFlow<AudioTrack?>(null)
    private val _showCreatePlaylistDialog = MutableStateFlow(false)
    private val _playlistToRename = MutableStateFlow<PlaylistSummary?>(null)
    private val _playlistToDelete = MutableStateFlow<PlaylistSummary?>(null)
    private val _showAddSongsToPlaylist = MutableStateFlow(false)
    private val _pendingSaveQueueAsPlaylist = MutableStateFlow(false)

    private data class NavigationFlags(
        val selectedTab: LibraryTab,
        val hasAudioPermission: Boolean,
        val isScanning: Boolean,
        val searchQuery: String,
        val sortOption: SortOption,
    )

    private data class ModalFlags(
        val selectedPlaylistId: Long?,
        val showRecentlyPlayed: Boolean,
        val showNowPlaying: Boolean,
        val showOutputSheet: Boolean,
        val trackForPlaylistPicker: AudioTrack?,
        val showCreatePlaylistDialog: Boolean,
        val playlistToRename: PlaylistSummary?,
        val playlistToDelete: PlaylistSummary?,
        val showAddSongsToPlaylist: Boolean,
        val pendingSaveQueueAsPlaylist: Boolean,
    )

    private val navFlagsFlow = combine(
        _selectedTab,
        _hasAudioPermission,
        _isScanning,
        _searchQuery,
        _sortOption,
    ) { tab, perm, scan, query, sort ->
        NavigationFlags(tab, perm, scan, query, sort)
    }

    private val modalFlagsFlow = combine(
        combine(
            _selectedPlaylistId,
            _showRecentlyPlayed,
            _showNowPlaying,
            _showOutputSheet,
            _trackForPlaylistPicker,
        ) { pId, recent, nowPlaying, output, picker ->
            listOf(pId, recent, nowPlaying, output, picker)
        },
        combine(
            _showCreatePlaylistDialog,
            _playlistToRename,
            _playlistToDelete,
            _showAddSongsToPlaylist,
            _pendingSaveQueueAsPlaylist,
        ) { create, rename, delete, addSongs, saveQueue ->
            listOf(create, rename, delete, addSongs, saveQueue)
        },
    ) { left, right ->
        ModalFlags(
            selectedPlaylistId = left[0] as Long?,
            showRecentlyPlayed = left[1] as Boolean,
            showNowPlaying = left[2] as Boolean,
            showOutputSheet = left[3] as Boolean,
            trackForPlaylistPicker = left[4] as AudioTrack?,
            showCreatePlaylistDialog = right[0] as Boolean,
            playlistToRename = right[1] as PlaylistSummary?,
            playlistToDelete = right[2] as PlaylistSummary?,
            showAddSongsToPlaylist = right[3] as Boolean,
            pendingSaveQueueAsPlaylist = right[4] as Boolean,
        )
    }

    private val allTracksFlow = combine(_deviceTracks, musicRepo.importedTracks) { device, imported ->
        val seen = HashSet<String>(device.size + imported.size)
        buildList {
            for (t in device) if (seen.add(t.id)) add(t)
            for (t in imported) if (seen.add(t.id)) add(t)
        }
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        allTracksFlow,
        musicRepo.playlists,
        musicRepo.playlistTrackRefs,
        musicRepo.recentTrackIds,
        combine(navFlagsFlow, modalFlagsFlow) { nav, modal -> nav to modal },
    ) { allTracks, playlistEntities, trackRefs, recentIds, (nav, modal) ->
        playbackController.indexKnownTracks(allTracks)
        val byId = allTracks.associateBy { it.id }

        val sortedTracks = sortTracks(allTracks, nav.sortOption)
        val query = nav.searchQuery.trim()
        val filtered = if (query.isEmpty()) {
            sortedTracks
        } else {
            sortedTracks.filter { track ->
                track.title.contains(query, ignoreCase = true) ||
                    track.artist.contains(query, ignoreCase = true) ||
                    track.album.contains(query, ignoreCase = true)
            }
        }

        val refsByPlaylist = trackRefs.groupBy { it.playlistId }
        val summaries = playlistEntities.map { entity ->
            val tracks = refsByPlaylist[entity.id].orEmpty().mapNotNull { byId[it.trackId] }
            PlaylistSummary(
                id = entity.id,
                name = entity.name,
                trackCount = tracks.size,
                coverArtUri = tracks.firstOrNull { it.albumArtUri != null }?.albumArtUri,
                createdAtMs = entity.createdAtMs,
            )
        }

        val selectedPlaylist = modal.selectedPlaylistId?.let { id ->
            playlistEntities.firstOrNull { it.id == id }?.let { entity ->
                PlaylistWithTracks(
                    id = entity.id,
                    name = entity.name,
                    tracks = refsByPlaylist[entity.id].orEmpty().mapNotNull { byId[it.trackId] },
                )
            }
        }

        val recentlyPlayed = recentIds.mapNotNull { byId[it] }

        LibraryUiState(
            selectedTab = nav.selectedTab,
            hasAudioPermission = nav.hasAudioPermission,
            isScanning = nav.isScanning,
            allTracks = sortedTracks,
            filteredTracks = filtered,
            recentlyPlayedTracks = recentlyPlayed,
            searchQuery = nav.searchQuery,
            sortOption = nav.sortOption,
            playlists = summaries,
            selectedPlaylist = selectedPlaylist,
            showRecentlyPlayed = modal.showRecentlyPlayed,
            showNowPlaying = modal.showNowPlaying,
            showOutputSheet = modal.showOutputSheet,
            trackForPlaylistPicker = modal.trackForPlaylistPicker,
            showCreatePlaylistDialog = modal.showCreatePlaylistDialog,
            playlistToRename = modal.playlistToRename,
            playlistToDelete = modal.playlistToDelete,
            showAddSongsToPlaylist = modal.showAddSongsToPlaylist,
            pendingSaveQueueAsPlaylist = modal.pendingSaveQueueAsPlaylist,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(),
    )

    init {
        audioOutputManager.startMonitoring()
        playbackController.connect()
        viewModelScope.launch {
            playbackController.errors.collect { detail ->
                val app = getApplication<Application>()
                val reason = detail.ifBlank { app.getString(R.string.playback_error_unknown) }
                _messages.tryEmit(app.getString(R.string.playback_error_generic, reason))
            }
        }
    }

    override fun onCleared() {
        playbackController.disconnect()
        super.onCleared()
    }

    fun onPermissionStatusChanged(hasAudioPermission: Boolean) {
        val changed = _hasAudioPermission.value != hasAudioPermission
        _hasAudioPermission.value = hasAudioPermission
        audioOutputManager.refreshState()
        if (hasAudioPermission && (changed || _deviceTracks.value.isEmpty())) {
            scanDeviceLibrary()
        }
    }

    fun onBluetoothPermissionChanged() {
        audioOutputManager.refreshState()
    }

    fun scanDeviceLibrary() {
        if (!_hasAudioPermission.value) return
        viewModelScope.launch {
            _isScanning.value = true
            try {
                _deviceTracks.value = mediaStoreRepo.loadDeviceTracks()
            } finally {
                _isScanning.value = false
            }
        }
    }

    fun importAudioFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val entities = uris.mapNotNull { mediaStoreRepo.extractImportedTrack(it) }
            if (entities.isNotEmpty()) {
                musicRepo.saveImportedTracks(entities)
                _messages.tryEmit(
                    getApplication<Application>().getString(R.string.imported_tracks_count, entities.size),
                )
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        _selectedTab.value = tab
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOption(option: SortOption) {
        _sortOption.value = option
        prefs.sortOption = option
    }

    fun openNowPlaying() {
        if (playbackState.value.currentTrack != null) {
            _showNowPlaying.value = true
        }
    }

    fun closeNowPlaying() {
        _showNowPlaying.value = false
    }

    fun openOutputSheet() {
        audioOutputManager.refreshState()
        _showOutputSheet.value = true
    }

    fun closeOutputSheet() {
        _showOutputSheet.value = false
    }

    // Playback actions
    fun playFromList(tracks: List<AudioTrack>, startIndex: Int) {
        playbackController.playTracks(tracks, startIndex)
    }

    fun shuffleAndPlay(tracks: List<AudioTrack>) {
        playbackController.shuffleAndPlay(tracks)
    }

    fun playQueueIndex(index: Int) {
        playbackController.playQueueIndex(index)
    }

    fun playNext(track: AudioTrack) {
        playbackController.playNext(track)
        _messages.tryEmit(getApplication<Application>().getString(R.string.playing_next))
    }

    fun addToQueue(track: AudioTrack) {
        playbackController.addToQueue(track)
        _messages.tryEmit(getApplication<Application>().getString(R.string.added_to_queue))
    }

    fun removeFromQueue(index: Int) = playbackController.removeFromQueue(index)
    fun moveQueueItem(from: Int, to: Int) = playbackController.moveQueueItem(from, to)
    fun clearUpcoming() = playbackController.clearUpcoming()
    fun togglePlayPause() = playbackController.togglePlayPause()
    fun skipNext() = playbackController.skipNext()
    fun skipPrevious() = playbackController.skipPrevious()
    fun seekTo(positionMs: Long) = playbackController.seekTo(positionMs)
    fun toggleShuffle() = playbackController.toggleShuffle()
    fun cycleRepeatMode() = playbackController.cycleRepeatMode()

    // Output routing & real sharing actions
    fun selectOutputDevice(deviceId: Int?) {
        audioOutputManager.markSelectedDevice(deviceId)
        playbackController.setPreferredOutputDevice(deviceId)
    }

    fun openSystemOutputSwitcher() {
        val opened = audioOutputManager.openSystemOutputSwitcher()
        if (!opened) {
            val fellBack = audioOutputManager.openBluetoothSettings()
            if (!fellBack) {
                _messages.tryEmit(
                    getApplication<Application>().getString(R.string.output_no_settings_available),
                )
            }
        }
    }

    fun openAudioSharingSettings() {
        if (!audioOutputManager.openAudioSharingSettings()) {
            _messages.tryEmit(
                getApplication<Application>().getString(R.string.output_no_settings_available),
            )
        }
    }

    fun openBluetoothSettings() {
        if (!audioOutputManager.openBluetoothSettings()) {
            _messages.tryEmit(
                getApplication<Application>().getString(R.string.output_no_settings_available),
            )
        }
    }

    fun toggleWifiSharing(enabled: Boolean) {
        if (!enabled) {
            wifiShareServer.stop()
            return
        }
        val ip = audioOutputManager.state.value.localWifiIpAddress
        if (ip == null) {
            _messages.tryEmit(getApplication<Application>().getString(R.string.output_wifi_share_error))
            return
        }
        val pState = playbackState.value
        val track = pState.currentTrack
        wifiShareServer.updateTrackSnapshot(
            track?.let {
                SharedTrackSnapshot(
                    trackId = it.id,
                    contentUri = it.contentUri,
                    title = it.title,
                    artist = it.artist,
                    durationMs = pState.durationMs.takeIf { d -> d > 0L } ?: it.durationMs,
                    positionMs = pState.positionMs,
                    isPlaying = pState.isPlaying,
                    mimeType = it.mimeType,
                )
            },
        )
        if (!wifiShareServer.start(ip)) {
            _messages.tryEmit(getApplication<Application>().getString(R.string.output_wifi_share_error))
        }
    }

    fun copyShareUrl() {
        val url = wifiShareState.value.shareUrl ?: return
        val app = getApplication<Application>()
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("Resonance link", url))
        _messages.tryEmit(app.getString(R.string.output_link_copied))
    }

    fun shareWifiUrl() {
        val url = wifiShareState.value.shareUrl ?: return
        val app = getApplication<Application>()
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, app.getString(R.string.action_share_link)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(chooser) }
    }

    // Playlist actions
    fun openPlaylist(playlistId: Long) {
        _showRecentlyPlayed.value = false
        _selectedPlaylistId.value = playlistId
    }

    fun openRecentlyPlayed() {
        _selectedPlaylistId.value = null
        _showRecentlyPlayed.value = true
    }

    fun closePlaylistDetail() {
        _selectedPlaylistId.value = null
        _showRecentlyPlayed.value = false
    }

    fun openCreatePlaylistDialog(fromQueue: Boolean = false) {
        _pendingSaveQueueAsPlaylist.value = fromQueue
        _showCreatePlaylistDialog.value = true
    }

    fun dismissCreatePlaylistDialog() {
        _showCreatePlaylistDialog.value = false
        _pendingSaveQueueAsPlaylist.value = false
    }

    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val fromQueue = _pendingSaveQueueAsPlaylist.value
        val trackForPicker = _trackForPlaylistPicker.value
        dismissCreatePlaylistDialog()
        viewModelScope.launch {
            val newId = musicRepo.createPlaylist(trimmed)
            if (fromQueue) {
                val ids = playbackState.value.queue.map { it.id }
                musicRepo.addTracksToPlaylist(newId, ids)
                _messages.tryEmit(
                    getApplication<Application>().getString(R.string.added_to_playlist, trimmed),
                )
            } else if (trackForPicker != null) {
                musicRepo.addTrackToPlaylist(newId, trackForPicker.id)
                _trackForPlaylistPicker.value = null
                _messages.tryEmit(
                    getApplication<Application>().getString(R.string.added_to_playlist, trimmed),
                )
            }
        }
    }

    fun requestRenamePlaylist(summary: PlaylistSummary) {
        _playlistToRename.value = summary
    }

    fun dismissRenamePlaylist() {
        _playlistToRename.value = null
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        _playlistToRename.value = null
        viewModelScope.launch { musicRepo.renamePlaylist(playlistId, newName) }
    }

    fun requestDeletePlaylist(summary: PlaylistSummary) {
        _playlistToDelete.value = summary
    }

    fun dismissDeletePlaylist() {
        _playlistToDelete.value = null
    }

    fun confirmDeletePlaylist(playlistId: Long) {
        _playlistToDelete.value = null
        if (_selectedPlaylistId.value == playlistId) {
            _selectedPlaylistId.value = null
        }
        viewModelScope.launch { musicRepo.deletePlaylist(playlistId) }
    }

    fun openPlaylistPickerForTrack(track: AudioTrack) {
        _trackForPlaylistPicker.value = track
    }

    fun dismissPlaylistPicker() {
        _trackForPlaylistPicker.value = null
    }

    fun addTrackToPlaylist(playlist: PlaylistSummary, track: AudioTrack) {
        _trackForPlaylistPicker.value = null
        viewModelScope.launch {
            musicRepo.addTrackToPlaylist(playlist.id, track.id)
            _messages.tryEmit(
                getApplication<Application>().getString(R.string.added_to_playlist, playlist.name),
            )
        }
    }

    fun openAddSongsToPlaylist() {
        _showAddSongsToPlaylist.value = true
    }

    fun dismissAddSongsToPlaylist() {
        _showAddSongsToPlaylist.value = false
    }

    fun addSongsToCurrentPlaylist(trackIds: List<String>) {
        val playlistId = _selectedPlaylistId.value ?: return
        _showAddSongsToPlaylist.value = false
        viewModelScope.launch {
            musicRepo.addTracksToPlaylist(playlistId, trackIds)
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch {
            musicRepo.removeTrackFromPlaylist(playlistId, trackId)
        }
    }

    private fun sortTracks(tracks: List<AudioTrack>, sortOption: SortOption): List<AudioTrack> {
        return when (sortOption) {
            SortOption.TITLE -> tracks.sortedBy { it.title.lowercase() }
            SortOption.ARTIST -> tracks.sortedWith(
                compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }),
            )
            SortOption.RECENT -> tracks.sortedByDescending { it.dateAddedSec }
            SortOption.DURATION -> tracks.sortedByDescending { it.durationMs }
        }
    }
}
