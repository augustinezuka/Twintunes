package com.example.data.model

import androidx.compose.runtime.Immutable

@Immutable
data class AudioTrack(
    val id: String,
    val contentUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val albumArtUri: String?,
    val dateAddedSec: Long,
    val mimeType: String,
    val isImported: Boolean = false,
)

@Immutable
data class PlaylistSummary(
    val id: Long,
    val name: String,
    val trackCount: Int,
    val coverArtUri: String?,
    val createdAtMs: Long,
)

@Immutable
data class PlaylistWithTracks(
    val id: Long,
    val name: String,
    val tracks: List<AudioTrack>,
)

enum class SortOption {
    TITLE,
    ARTIST,
    ALBUM,
    RECENT,
    DURATION,
}

enum class LibraryFilter {
    ALL,
    FAVORITES,
    IMPORTED,
}

@Immutable
data class TrackFileDetails(
    val track: AudioTrack,
    val fileSizeBytes: Long?,
)

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
}

enum class LibraryTab {
    LIBRARY,
    PLAYLISTS,
    QUEUE,
}

fun formatDuration(durationMs: Long): String {
    val safeMs = durationMs.coerceAtLeast(0L)
    val totalSeconds = safeMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
