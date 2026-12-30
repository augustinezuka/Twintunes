package com.example.data.repository

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.example.R
import com.example.data.local.ImportedTrackEntity
import com.example.data.model.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MediaStoreRepository(private val context: Context) {

    suspend fun loadDeviceTracks(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }

        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.VOLUME_NAME,
            )
        } else {
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.MIME_TYPE,
            )
        }

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"
        val albumArtBaseUri = Uri.parse("content://media/external/audio/albumart")
        val unknownArtist = context.getString(R.string.unknown_artist)
        val unknownAlbum = context.getString(R.string.unknown_album)

        val tracks = mutableListOf<AudioTrack>()
        runCatching {
            resolver.query(collection, projection, selection, null, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val volumeCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.VOLUME_NAME)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    val mediaId = cursor.getLong(idCol)
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    if (durationMs < 1000L) continue

                    val volumeUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && volumeCol >= 0) {
                        val volumeName = cursor.getString(volumeCol)
                        when {
                            volumeName.isNullOrBlank() ||
                                volumeName == MediaStore.VOLUME_EXTERNAL_PRIMARY ->
                                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                            else -> MediaStore.Audio.Media.getContentUri(volumeName)
                        }
                    } else {
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    }
                    val contentUri = ContentUris.withAppendedId(volumeUri, mediaId)
                    val albumId = cursor.getLong(albumIdCol)
                    val rawTitle = cursor.getString(titleCol).orEmpty().trim()
                    val rawArtist = cursor.getString(artistCol).orEmpty().trim()
                    val rawAlbum = cursor.getString(albumCol).orEmpty().trim()
                    val mimeType = cursor.getString(mimeCol).orEmpty().ifBlank { "audio/mpeg" }

                    tracks += AudioTrack(
                        id = "ms:$mediaId",
                        contentUri = contentUri.toString(),
                        title = rawTitle.ifBlank { "Track $mediaId" },
                        artist = if (rawArtist.isBlank() || rawArtist == "<unknown>") unknownArtist else rawArtist,
                        album = if (rawAlbum.isBlank() || rawAlbum == "<unknown>") unknownAlbum else rawAlbum,
                        durationMs = durationMs,
                        albumArtUri = if (albumId > 0L) {
                            ContentUris.withAppendedId(albumArtBaseUri, albumId).toString()
                        } else {
                            null
                        },
                        dateAddedSec = cursor.getLong(dateAddedCol),
                        mimeType = mimeType,
                        isImported = false,
                    )
                }
            }
        }
        tracks
    }

    suspend fun queryFileSizeBytes(uri: Uri): Long? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (col >= 0 && !cursor.isNull(col)) cursor.getLong(col).takeIf { it > 0L } else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    suspend fun deleteLegacyDeviceTracks(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        for (uri in uris) {
            val count = runCatching { context.contentResolver.delete(uri, null, null) }.getOrDefault(0)
            if (count > 0) deleted += count
        }
        deleted
    }

    fun releaseSafReadPermission(uriString: String) {
        runCatching {
            context.contentResolver.releasePersistableUriPermission(
                Uri.parse(uriString),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
    }

    suspend fun extractImportedTrack(uri: Uri): ImportedTrackEntity? = withContext(Dispatchers.IO) {
        runCatching {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
            }

            val displayName = queryDisplayName(uri)
            val fallbackTitle = displayName
                ?.substringBeforeLast('.')
                ?.ifBlank { displayName }
                ?: "Audio file"
            val mimeType = context.contentResolver.getType(uri) ?: "audio/mpeg"
            val unknownArtist = context.getString(R.string.unknown_artist)
            val unknownAlbum = context.getString(R.string.unknown_album)

            var title = fallbackTitle
            var artist = unknownArtist
            var album = unknownAlbum
            var durationMs = 0L

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { title = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { artist = it }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { album = it }
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()
                    ?.coerceAtLeast(0L)
                    ?: 0L
            } catch (_: Exception) {
                // Keep fallback metadata when container lacks tags
            } finally {
                runCatching { retriever.release() }
            }

            val uriString = uri.toString()
            ImportedTrackEntity(
                id = "saf:${uriString.hashCode().toUInt()}",
                contentUri = uriString,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                mimeType = mimeType,
                dateAddedSec = System.currentTimeMillis() / 1000L,
            )
        }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (col >= 0) cursor.getString(col) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }
}
