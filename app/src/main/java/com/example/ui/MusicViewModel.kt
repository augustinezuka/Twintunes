package com.example.ui

import android.app.Application
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ResonanceApp
import com.example.audio.AudioOutputState
import com.example.audio.SharedTrackSnapshot
import com.example.audio.TestAudioGenerator
import com.example.audio.WifiShareState
import com.example.data.model.AudioTrack
import com.example.data.model.LibraryFilter
import com.example.data.model.LibraryTab
import com.example.data.model.PlaylistSummary
import com.example.data.model.PlaylistWithTracks
import com.example.data.model.SortOption
import com.example.data.model.TrackFileDetails
import com.example.playback.DiagnosticSnapshot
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
data class PendingDeleteIntent(
    val pendingIntent: PendingIntent,
    val deviceTracks: List<AudioTrack>,
    val importedTracks: List<AudioTrack>,
)

@Immutable
data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.LIBRARY,
    val hasAudioPermission: Boolean = false,
    val isScanning: Boolean = false,
    val allTracks: List<AudioTrack> = emptyList(),
    val filteredTracks: List<AudioTrack> = emptyList(),
    val favoriteTracks: List<AudioTrack> = emptyList(),
    val favoriteTrackIds: Set<String> = emptySet(),
    val hasImportedTracks: Boolean = false,
    val recentlyPlayedTracks: List<AudioTrack> = emptyList(),
    val searchQuery: String = "",
    val sortOption: SortOption = SortOption.TITLE,
    val libraryFilter: LibraryFilter = LibraryFilter.ALL,
    val playlists: List<PlaylistSummary> = emptyList(),
    val selectedPlaylist: PlaylistWithTracks? = null,
    val showRecentlyPlayed: Boolean = false,
    val showFavorites: Boolean = false,
    val showNowPlaying: Boolean = false,
    val showOutputSheet: Boolean = false,
    val tracksForPlaylistPicker: List<AudioTrack> = emptyList(),
    val showCreatePlaylistDialog: Boolean = false,
    val playlistToRename: PlaylistSummary? = null,
    val playlistToDelete: PlaylistSummary? = null,
    val showAddSongsToPlaylist: Boolean = false,
    val pendingSaveQueueAsPlaylist: Boolean = false,
    val selectionMode: Boolean = false,
    val selectedTrackIds: Set<String> = emptySet(),
    val tracksToDelete: List<AudioTrack> = emptyList(),
    val trackDetails: TrackFileDetails? = null,
)

class MusicViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as ResonanceApp).container
    private val mediaStoreRepo = container.mediaStoreRepository
    private val musicRepo = container.musicRepository
    private val prefs = container.prefs
    val audioOutputManager = container.audioOutputManager
    private val wifiShareServer = container.wifiShareServer
    private val diagnostics = container.diagnostics

    private val playbackController = PlaybackController(
        context = application,
        prefs = prefs,
        scope = viewModelScope,
        diagnostics = diagnostics,
        trackRegistry = container.playbackTrackRegistry,
    )

    val playbackState: StateFlow<PlaybackUiState> = playbackController.state
    val outputState: StateFlow<AudioOutputState> = audioOutputManager.state
    val wifiShareState: StateFlow<WifiShareState> = wifiShareServer.state
    val diagnosticsState: StateFlow<DiagnosticSnapshot> = diagnostics.state

    private val _showDevOptions = MutableStateFlow(false)
    val showDevOptions: StateFlow<Boolean> = _showDevOptions

    private val _pendingDeleteIntent = MutableStateFlow<PendingDeleteIntent?>(null)
    val pendingDeleteIntent: StateFlow<PendingDeleteIntent?> = _pendingDeleteIntent

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 6)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val _deviceTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _selectedTab = MutableStateFlow(LibraryTab.LIBRARY)
    private val _hasAudioPermission = MutableStateFlow(false)
    private val _isScanning = MutableStateFlow(false)
    private val _searchQuery = MutableStateFlow("")
    private val _sortOption = MutableStateFlow(prefs.sortOption)
    private val _libraryFilter = MutableStateFlow(LibraryFilter.ALL)

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    private val _showRecentlyPlayed = MutableStateFlow(false)
    private val _showFavorites = MutableStateFlow(false)
    private val _showNowPlaying = MutableStateFlow(false)
    private val _showOutputSheet = MutableStateFlow(false)
    private val _tracksForPlaylistPicker = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _showCreatePlaylistDialog = MutableStateFlow(false)
    private val _playlistToRename = MutableStateFlow<PlaylistSummary?>(null)
    private val _playlistToDelete = MutableStateFlow<PlaylistSummary?>(null)
    private val _showAddSongsToPlaylist = MutableStateFlow(false)
    private val _pendingSaveQueueAsPlaylist = MutableStateFlow(false)

    private val _selectionMode = MutableStateFlow(false)
    private val _selectedTrackIds = MutableStateFlow<Set<String>>(emptySet())
    private val _tracksToDelete = MutableStateFlow<List<AudioTrack>>(emptyList())
    private val _trackDetails = MutableStateFlow<TrackFileDetails?>(null)

    private data class NavState(
        val selectedTab: LibraryTab,
        val hasAudioPermission: Boolean,
        val isScanning: Boolean,
        val searchQuery: String,
        val sortOption: SortOption,
        val libraryFilter: LibraryFilter,
    )

    private data class ModalState(
        val selectedPlaylistId: Long?,
        val showRecentlyPlayed: Boolean,
        val showFavorites: Boolean,
        val showNowPlaying: Boolean,
        val showOutputSheet: Boolean,
        val tracksForPlaylistPicker: List<AudioTrack>,
        val showCreatePlaylistDialog: Boolean,
        val playlistToRename: PlaylistSummary?,
        val playlistToDelete: PlaylistSummary?,
        val showAddSongsToPlaylist: Boolean,
        val pendingSaveQueueAsPlaylist: Boolean,
        val selectionMode: Boolean,
        val selectedTrackIds: Set<String>,
        val tracksToDelete: List<AudioTrack>,
        val trackDetails: TrackFileDetails?,
    )

    private val navFlow = combine(
        combine(_selectedTab, _hasAudioPermission, _isScanning) { t, p, s -> Triple(t, p, s) },
        combine(_searchQuery, _sortOption, _libraryFilter) { q, so, f -> Triple(q, so, f) },
    ) { left, right ->
        NavState(left.first, left.second, left.third, right.first, right.second, right.third)
    }

    private val modalPartA = combine(
        combine(_selectedPlaylistId, _showRecentlyPlayed, _showFavorites, _showNowPlaying, _showOutputSheet) { a, b, c, d, e ->
            listOf(a, b, c, d, e)
        },
        combine(_tracksForPlaylistPicker, _showCreatePlaylistDialog, _playlistToRename, _playlistToDelete, _showAddSongsToPlaylist) { a, b, c, d, e ->
            listOf(a, b, c, d, e)
        },
    ) { x, y -> x to y }

    private val modalPartB = combine(
        _pendingSaveQueueAsPlaylist,
        _selectionMode,
        _selectedTrackIds,
        _tracksToDelete,
        _trackDetails,
    ) { saveQ, selMode, selIds, toDel, info ->
        listOf(saveQ, selMode, selIds, toDel, info)
    }

    private val modalFlow = combine(modalPartA, modalPartB) { (a, b), c ->
        @Suppress("UNCHECKED_CAST")
        ModalState(
            selectedPlaylistId = a[0] as Long?,
            showRecentlyPlayed = a[1] as Boolean,
            showFavorites = a[2] as Boolean,
            showNowPlaying = a[3] as Boolean,
            showOutputSheet = a[4] as Boolean,
            tracksForPlaylistPicker = b[0] as List<AudioTrack>,
            showCreatePlaylistDialog = b[1] as Boolean,
            playlistToRename = b[2] as PlaylistSummary?,
            playlistToDelete = b[3] as PlaylistSummary?,
            showAddSongsToPlaylist = b[4] as Boolean,
            pendingSaveQueueAsPlaylist = c[0] as Boolean,
            selectionMode = c[1] as Boolean,
            selectedTrackIds = c[2] as Set<String>,
            tracksToDelete = c[3] as List<AudioTrack>,
            trackDetails = c[4] as TrackFileDetails?,
        )
    }

    private val allTracksFlow = combine(_deviceTracks, musicRepo.importedTracks) { device, imported ->
        val seen = HashSet<String>(device.size + imported.size)
        buildList {
            for (t in device) if (seen.add(t.id)) add(t)
            for (t in imported) if (seen.add(t.id)) add(t)
        }
    }

    private val repoFlow = combine(
        allTracksFlow,
        musicRepo.playlists,
        musicRepo.playlistTrackRefs,
        musicRepo.recentTrackIds,
        musicRepo.favoriteTrackIds,
    ) { all, playlists, refs, recent, favs ->
        RepoBundle(all, playlists, refs, recent, favs)
    }

    private data class RepoBundle(
        val allTracks: List<AudioTrack>,
        val playlists: List<com.example.data.local.PlaylistEntity>,
        val refs: List<com.example.data.local.PlaylistTrackEntity>,
        val recentIds: List<String>,
        val favoriteIds: List<String>,
    )

    val uiState: StateFlow<LibraryUiState> = combine(repoFlow, navFlow, modalFlow) { repo, nav, modal ->
        playbackController.indexKnownTracks(repo.allTracks)
        val byId = repo.allTracks.associateBy { it.id }
        val favSet = repo.favoriteIds.toSet()
        val hasImported = repo.allTracks.any { it.isImported }

        val effectiveFilter = if (nav.libraryFilter == LibraryFilter.IMPORTED && !hasImported) {
            LibraryFilter.ALL
        } else {
            nav.libraryFilter
        }

        val sortedAll = sortTracks(repo.allTracks, nav.sortOption)
        val byFilter = when (effectiveFilter) {
            LibraryFilter.ALL -> sortedAll
            LibraryFilter.FAVORITES -> sortedAll.filter { it.id in favSet }
            LibraryFilter.IMPORTED -> sortedAll.filter { it.isImported }
        }

        val query = nav.searchQuery.trim()
        val filtered = if (query.isEmpty()) {
            byFilter
        } else {
            byFilter.filter { track ->
                track.title.contains(query, ignoreCase = true) ||
                    track.artist.contains(query, ignoreCase = true) ||
                    track.album.contains(query, ignoreCase = true)
            }
        }

        val refsByPlaylist = repo.refs.groupBy { it.playlistId }
        val summaries = repo.playlists.map { entity ->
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
            repo.playlists.firstOrNull { it.id == id }?.let { entity ->
                PlaylistWithTracks(
                    id = entity.id,
                    name = entity.name,
                    tracks = refsByPlaylist[entity.id].orEmpty().mapNotNull { byId[it.trackId] },
                )
            }
        }

        val validSelection = modal.selectedTrackIds.intersect(byId.keys)

        LibraryUiState(
            selectedTab = nav.selectedTab,
            hasAudioPermission = nav.hasAudioPermission,
            isScanning = nav.isScanning,
            allTracks = sortedAll,
            filteredTracks = filtered,
            favoriteTracks = repo.favoriteIds.mapNotNull { byId[it] },
            favoriteTrackIds = favSet,
            hasImportedTracks = hasImported,
            recentlyPlayedTracks = repo.recentIds.mapNotNull { byId[it] },
            searchQuery = nav.searchQuery,
            sortOption = nav.sortOption,
            libraryFilter = effectiveFilter,
            playlists = summaries,
            selectedPlaylist = selectedPlaylist,
            showRecentlyPlayed = modal.showRecentlyPlayed,
            showFavorites = modal.showFavorites,
            showNowPlaying = modal.showNowPlaying,
            showOutputSheet = modal.showOutputSheet,
            tracksForPlaylistPicker = modal.tracksForPlaylistPicker,
            showCreatePlaylistDialog = modal.showCreatePlaylistDialog,
            playlistToRename = modal.playlistToRename,
            playlistToDelete = modal.playlistToDelete,
            showAddSongsToPlaylist = modal.showAddSongsToPlaylist,
            pendingSaveQueueAsPlaylist = modal.pendingSaveQueueAsPlaylist,
            selectionMode = modal.selectionMode,
            selectedTrackIds = validSelection,
            tracksToDelete = modal.tracksToDelete,
            trackDetails = modal.trackDetails,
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
        viewModelScope.launch {
            playbackController.sleepFinished.collect {
                _messages.tryEmit(getApplication<Application>().getString(R.string.sleep_timer_done))
            }
        }
    }

    override fun onCleared() {
        TestAudioGenerator.stopDirectTone()
        playbackController.disconnect()
        super.onCleared()
    }

    // Secret developer diagnostics
    fun openDevOptions() {
        diagnostics.refreshAudioEnvironment()
        _showDevOptions.value = true
    }

    fun closeDevOptions() {
        _showDevOptions.value = false
    }

    fun refreshDevDiagnostics() {
        audioOutputManager.refreshState()
        diagnostics.refreshAudioEnvironment()
    }

    fun playDevTestAudio() {
        val app = getApplication<Application>()
        diagnostics.refreshAudioEnvironment()
        diagnostics.clearErrors()
        viewModelScope.launch {
            runCatching { TestAudioGenerator.buildTestTrack(app) }
                .onSuccess { testTrack ->
                    diagnostics.log("Dev", "Generated test WAV: ${testTrack.contentUri}")
                    playbackController.playTracks(listOf(testTrack), 0)
                }
                .onFailure { err ->
                    diagnostics.recordControllerError("test WAV failed: ${err.javaClass.simpleName}: ${err.message}")
                }
        }
    }

    fun toggleDevDirectTone() {
        if (diagnosticsState.value.directTonePlaying) {
            TestAudioGenerator.stopDirectTone()
            return
        }
        diagnostics.refreshAudioEnvironment()
        diagnostics.log("Dev", "Starting direct AudioTrack tone (bypassing Media3)")
        TestAudioGenerator.startDirectTone(
            onStateChange = { playing -> diagnostics.setDirectTonePlaying(playing) },
            onLog = { msg -> diagnostics.log("AudioTrack", msg) },
        )
    }

    fun stopDevPlayer() {
        TestAudioGenerator.stopDirectTone()
        playbackController.stopPlayback()
    }

    fun clearDevLogs() = diagnostics.clearLogs()

    fun copyDevReport() {
        val app = getApplication<Application>()
        val report = diagnostics.formatReport(
            outputSummary = outputState.value.activeSummaryLabel.ifBlank {
                app.getString(R.string.output_system_default)
            },
        )
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("Resonance Diagnostics", report))
        _messages.tryEmit(app.getString(R.string.dev_report_copied))
    }

    // Permissions & library scanning
    fun onPermissionStatusChanged(hasAudioPermission: Boolean) {
        val changed = _hasAudioPermission.value != hasAudioPermission
        _hasAudioPermission.value = hasAudioPermission
        audioOutputManager.refreshState()
        if (hasAudioPermission && (changed || _deviceTracks.value.isEmpty())) {
            scanDeviceLibrary()
        }
    }

    fun onBluetoothPermissionChanged() = audioOutputManager.refreshState()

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
        if (tab != LibraryTab.LIBRARY && _selectionMode.value) {
            clearSelection()
        }
        _selectedTab.value = tab
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortOption(option: SortOption) {
        _sortOption.value = option
        prefs.sortOption = option
    }

    fun setLibraryFilter(filter: LibraryFilter) {
        _libraryFilter.value = filter
    }

    // Multi-select
    fun startSelection(initialTrackId: String? = null) {
        _selectionMode.value = true
        _selectedTrackIds.value = if (initialTrackId != null) setOf(initialTrackId) else emptySet()
    }

    fun toggleTrackSelection(trackId: String) {
        _selectedTrackIds.update { current ->
            if (trackId in current) current - trackId else current + trackId
        }
    }

    fun selectAllVisibleTracks() {
        val visibleIds = uiState.value.filteredTracks.map { it.id }.toSet()
        _selectedTrackIds.value = visibleIds
    }

    fun clearSelection() {
        _selectionMode.value = false
        _selectedTrackIds.value = emptySet()
    }

    private fun selectedTracks(): List<AudioTrack> {
        val ids = _selectedTrackIds.value
        return uiState.value.allTracks.filter { it.id in ids }
    }

    fun playSelectedTracks() {
        val list = selectedTracks()
        if (list.isEmpty()) return
        clearSelection()
        playbackController.playTracks(list, 0)
    }

    fun shuffleSelectedTracks() {
        val list = selectedTracks()
        if (list.isEmpty()) return
        clearSelection()
        playbackController.shuffleAndPlay(list)
    }

    fun queueSelectedTracks() {
        val list = selectedTracks()
        if (list.isEmpty()) return
        playbackController.addTracksToQueue(list)
        clearSelection()
        _messages.tryEmit(getApplication<Application>().getString(R.string.added_multiple_to_queue, list.size))
    }

    fun openPlaylistPickerForSelected() {
        val list = selectedTracks()
        if (list.isEmpty()) return
        _tracksForPlaylistPicker.value = list
    }

    fun requestDeleteSelected() {
        val list = selectedTracks()
        if (list.isEmpty()) return
        _tracksToDelete.value = list
    }

    // Real single & multi track deletion
    fun requestDeleteTrack(track: AudioTrack) {
        _tracksToDelete.value = listOf(track)
    }

    fun dismissDeleteTracks() {
        _tracksToDelete.value = emptyList()
    }

    fun confirmDeleteTracks() {
        val targets = _tracksToDelete.value
        _tracksToDelete.value = emptyList()
        if (targets.isEmpty()) return

        val app = getApplication<Application>()
        val imported = targets.filter { it.isImported }
        val device = targets.filterNot { it.isImported }

        viewModelScope.launch {
            if (device.isEmpty()) {
                purgeImported(imported)
                clearSelection()
                _messages.tryEmit(app.getString(R.string.removed_imported_count, imported.size))
                return@launch
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val uris = device.map { Uri.parse(it.contentUri) }
                runCatching {
                    MediaStore.createDeleteRequest(app.contentResolver, uris)
                }.onSuccess { pendingIntent ->
                    _pendingDeleteIntent.value = PendingDeleteIntent(pendingIntent, device, imported)
                }.onFailure {
                    _messages.tryEmit(app.getString(R.string.delete_failed))
                }
            } else {
                val uris = device.map { Uri.parse(it.contentUri) }
                val deletedCount = mediaStoreRepo.deleteLegacyDeviceTracks(uris)
                if (imported.isNotEmpty()) purgeImported(imported)
                if (deletedCount > 0) {
                    val deviceIds = device.map { it.id }
                    musicRepo.purgeDeletedTracks(deviceIds, emptyList())
                    playbackController.removeTrackIdsFromQueue(deviceIds.toSet())
                    _deviceTracks.update { list -> list.filterNot { it.id in deviceIds.toSet() } }
                }
                clearSelection()
                val total = deletedCount + imported.size
                if (total > 0) {
                    _messages.tryEmit(app.getString(R.string.deleted_tracks_count, total))
                    scanDeviceLibrary()
                } else {
                    _messages.tryEmit(app.getString(R.string.delete_failed))
                }
            }
        }
    }

    fun onPendingDeleteResult(confirmed: Boolean) {
        val request = _pendingDeleteIntent.value ?: return
        _pendingDeleteIntent.value = null
        val app = getApplication<Application>()
        viewModelScope.launch {
            if (!confirmed) {
                _messages.tryEmit(app.getString(R.string.delete_cancelled))
                return@launch
            }
            if (request.importedTracks.isNotEmpty()) {
                purgeImported(request.importedTracks)
            }
            val deviceIds = request.deviceTracks.map { it.id }
            musicRepo.purgeDeletedTracks(deviceIds, emptyList())
            playbackController.removeTrackIdsFromQueue(deviceIds.toSet())
            _deviceTracks.update { list -> list.filterNot { it.id in deviceIds.toSet() } }
            clearSelection()
            val total = request.deviceTracks.size + request.importedTracks.size
            _messages.tryEmit(app.getString(R.string.deleted_tracks_count, total))
            scanDeviceLibrary()
        }
    }

    private suspend fun purgeImported(imported: List<AudioTrack>) {
        if (imported.isEmpty()) return
        val ids = imported.map { it.id }
        imported.forEach { mediaStoreRepo.releaseSafReadPermission(it.contentUri) }
        musicRepo.purgeDeletedTracks(ids, ids)
        playbackController.removeTrackIdsFromQueue(ids.toSet())
    }

    // Favorites
    fun toggleFavorite(track: AudioTrack) {
        val currentlyFav = track.id in uiState.value.favoriteTrackIds
        viewModelScope.launch {
            musicRepo.toggleFavorite(track.id, currentlyFav)
            _messages.tryEmit(
                getApplication<Application>().getString(
                    if (currentlyFav) R.string.removed_from_favorites else R.string.added_to_favorites,
                ),
            )
        }
    }

    // Track info & sharing
    fun showTrackDetails(track: AudioTrack) {
        viewModelScope.launch {
            val size = mediaStoreRepo.queryFileSizeBytes(Uri.parse(track.contentUri))
            _trackDetails.value = TrackFileDetails(track = track, fileSizeBytes = size)
        }
    }

    fun dismissTrackDetails() {
        _trackDetails.value = null
    }

    fun shareAudioTrack(track: AudioTrack) {
        val app = getApplication<Application>()
        val uri = Uri.parse(track.contentUri)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = track.mimeType.ifBlank { "audio/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, track.title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, app.getString(R.string.action_share_audio)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(chooser) }
    }

    // Sleep timer & speed
    fun setSleepTimerMinutes(minutes: Int?) {
        playbackController.setSleepTimerMinutes(minutes)
        val app = getApplication<Application>()
        _messages.tryEmit(
            if (minutes == null) app.getString(R.string.sleep_timer_cancelled)
            else app.getString(R.string.sleep_timer_set, minutes),
        )
    }

    fun setSleepAtEndOfTrack() {
        playbackController.setSleepAtEndOfTrack(true)
        _messages.tryEmit(getApplication<Application>().getString(R.string.sleep_timer_set_track))
    }

    fun setPlaybackSpeed(speed: Float) = playbackController.setPlaybackSpeed(speed)

    // Playback actions
    fun openNowPlaying() {
        if (playbackState.value.currentTrack != null) _showNowPlaying.value = true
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

    fun playFromList(tracks: List<AudioTrack>, startIndex: Int) = playbackController.playTracks(tracks, startIndex)
    fun shuffleAndPlay(tracks: List<AudioTrack>) = playbackController.shuffleAndPlay(tracks)
    fun playQueueIndex(index: Int) = playbackController.playQueueIndex(index)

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

    // Output routing & Wi-Fi sharing
    fun selectOutputDevice(deviceId: Int?) {
        audioOutputManager.markSelectedDevice(deviceId)
        playbackController.setPreferredOutputDevice(deviceId)
    }

    fun openSystemOutputSwitcher() {
        if (!audioOutputManager.openSystemOutputSwitcher() && !audioOutputManager.openBluetoothSettings()) {
            _messages.tryEmit(getApplication<Application>().getString(R.string.output_no_settings_available))
        }
    }

    fun openAudioSharingSettings() {
        if (!audioOutputManager.openAudioSharingSettings()) {
            _messages.tryEmit(getApplication<Application>().getString(R.string.output_no_settings_available))
        }
    }

    fun openBluetoothSettings() {
        if (!audioOutputManager.openBluetoothSettings()) {
            _messages.tryEmit(getApplication<Application>().getString(R.string.output_no_settings_available))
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
                    albumArtUri = it.albumArtUri,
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
        _showFavorites.value = false
        _selectedPlaylistId.value = playlistId
    }

    fun openRecentlyPlayed() {
        _selectedPlaylistId.value = null
        _showFavorites.value = false
        _showRecentlyPlayed.value = true
    }

    fun openFavorites() {
        _selectedPlaylistId.value = null
        _showRecentlyPlayed.value = false
        _showFavorites.value = true
    }

    fun closePlaylistDetail() {
        _selectedPlaylistId.value = null
        _showRecentlyPlayed.value = false
        _showFavorites.value = false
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
        val pickerTracks = _tracksForPlaylistPicker.value
        dismissCreatePlaylistDialog()
        viewModelScope.launch {
            val newId = musicRepo.createPlaylist(trimmed)
            val app = getApplication<Application>()
            if (fromQueue) {
                musicRepo.addTracksToPlaylist(newId, playbackState.value.queue.map { it.id })
                _messages.tryEmit(app.getString(R.string.added_to_playlist, trimmed))
            } else if (pickerTracks.isNotEmpty()) {
                musicRepo.addTracksToPlaylist(newId, pickerTracks.map { it.id })
                _tracksForPlaylistPicker.value = emptyList()
                clearSelection()
                _messages.tryEmit(
                    if (pickerTracks.size == 1) app.getString(R.string.added_to_playlist, trimmed)
                    else app.getString(R.string.added_multiple_to_playlist, pickerTracks.size, trimmed),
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
        if (_selectedPlaylistId.value == playlistId) _selectedPlaylistId.value = null
        viewModelScope.launch { musicRepo.deletePlaylist(playlistId) }
    }

    fun openPlaylistPickerForTrack(track: AudioTrack) {
        _tracksForPlaylistPicker.value = listOf(track)
    }

    fun dismissPlaylistPicker() {
        _tracksForPlaylistPicker.value = emptyList()
    }

    fun addTracksToPlaylist(playlist: PlaylistSummary, tracks: List<AudioTrack>) {
        _tracksForPlaylistPicker.value = emptyList()
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            musicRepo.addTracksToPlaylist(playlist.id, tracks.map { it.id })
            clearSelection()
            val app = getApplication<Application>()
            _messages.tryEmit(
                if (tracks.size == 1) app.getString(R.string.added_to_playlist, playlist.name)
                else app.getString(R.string.added_multiple_to_playlist, tracks.size, playlist.name),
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
        viewModelScope.launch { musicRepo.addTracksToPlaylist(playlistId, trackIds) }
    }

    fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        viewModelScope.launch { musicRepo.removeTrackFromPlaylist(playlistId, trackId) }
    }

    private fun sortTracks(tracks: List<AudioTrack>, sortOption: SortOption): List<AudioTrack> {
        return when (sortOption) {
            SortOption.TITLE -> tracks.sortedBy { it.title.lowercase() }
            SortOption.ARTIST -> tracks.sortedWith(
                compareBy({ it.artist.lowercase() }, { it.album.lowercase() }, { it.title.lowercase() }),
            )
            SortOption.ALBUM -> tracks.sortedWith(
                compareBy({ it.album.lowercase() }, { it.artist.lowercase() }, { it.title.lowercase() }),
            )
            SortOption.RECENT -> tracks.sortedByDescending { it.dateAddedSec }
            SortOption.DURATION -> tracks.sortedByDescending { it.durationMs }
        }
    }
}
