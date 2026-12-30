package com.example.data.repository

import com.example.data.local.ImportedTrackEntity
import com.example.data.local.MusicDao
import com.example.data.local.PlayHistoryEntity
import com.example.data.local.PlaylistEntity
import com.example.data.local.PlaylistTrackEntity
import com.example.data.model.AudioTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MusicRepository(private val dao: MusicDao) {

    val playlists: Flow<List<PlaylistEntity>> = dao.observePlaylists()

    val playlistTrackRefs: Flow<List<PlaylistTrackEntity>> = dao.observeAllPlaylistTracks()

    val importedTracks: Flow<List<AudioTrack>> = dao.observeImportedTracks().map { list ->
        list.map { entity ->
            AudioTrack(
                id = entity.id,
                contentUri = entity.contentUri,
                title = entity.title,
                artist = entity.artist,
                album = entity.album,
                durationMs = entity.durationMs,
                albumArtUri = null,
                dateAddedSec = entity.dateAddedSec,
                mimeType = entity.mimeType,
                isImported = true,
            )
        }
    }

    val recentTrackIds: Flow<List<String>> = dao.observePlayHistory().map { list ->
        list.map { it.trackId }
    }

    val favoriteTrackIds: Flow<List<String>> = dao.observeFavoriteTrackIds()

    suspend fun createPlaylist(name: String): Long {
        val clean = name.trim()
        require(clean.isNotEmpty())
        return dao.insertPlaylist(PlaylistEntity(name = clean))
    }

    suspend fun renamePlaylist(playlistId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) {
            dao.renamePlaylist(playlistId, clean)
        }
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, trackId: String) {
        val nextPos = dao.nextPlaylistPosition(playlistId)
        dao.insertPlaylistTrack(
            PlaylistTrackEntity(
                playlistId = playlistId,
                trackId = trackId,
                position = nextPos,
            ),
        )
    }

    suspend fun addTracksToPlaylist(playlistId: Long, trackIds: List<String>) {
        var pos = dao.nextPlaylistPosition(playlistId)
        for (trackId in trackIds) {
            dao.insertPlaylistTrack(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    trackId = trackId,
                    position = pos++,
                ),
            )
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, trackId: String) {
        dao.removePlaylistTrack(playlistId, trackId)
    }

    suspend fun saveImportedTracks(entities: List<ImportedTrackEntity>) {
        if (entities.isNotEmpty()) {
            dao.insertImportedTracks(entities)
        }
    }

    suspend fun removeImportedTrack(trackId: String) {
        dao.deleteImportedTrack(trackId)
    }

    suspend fun purgeDeletedTracks(trackIds: List<String>, importedIds: List<String>) {
        if (importedIds.isNotEmpty()) {
            dao.deleteImportedTracks(importedIds)
        }
        if (trackIds.isNotEmpty()) {
            dao.deletePlaylistRefsForTracks(trackIds)
            dao.deleteHistoryForTracks(trackIds)
            dao.deleteFavoritesForTracks(trackIds)
        }
    }

    suspend fun toggleFavorite(trackId: String, currentlyFavorite: Boolean) {
        if (currentlyFavorite) {
            dao.removeFavorite(trackId)
        } else {
            dao.addFavorite(com.example.data.local.FavoriteTrackEntity(trackId = trackId))
        }
    }

    suspend fun recordPlay(trackId: String) {
        dao.recordPlay(PlayHistoryEntity(trackId = trackId, playedAtMs = System.currentTimeMillis()))
    }
}
