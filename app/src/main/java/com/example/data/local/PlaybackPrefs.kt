package com.example.data.local

import android.content.Context
import com.example.data.model.RepeatMode
import com.example.data.model.SortOption

class PlaybackPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("resonance_prefs", Context.MODE_PRIVATE)

    var sortOption: SortOption
        get() = prefs.getString(KEY_SORT, SortOption.TITLE.name)
            ?.let { runCatching { SortOption.valueOf(it) }.getOrNull() }
            ?: SortOption.TITLE
        set(value) {
            prefs.edit().putString(KEY_SORT, value.name).apply()
        }

    var shuffleEnabled: Boolean
        get() = prefs.getBoolean(KEY_SHUFFLE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_SHUFFLE, value).apply()
        }

    var repeatMode: RepeatMode
        get() = prefs.getString(KEY_REPEAT, RepeatMode.OFF.name)
            ?.let { runCatching { RepeatMode.valueOf(it) }.getOrNull() }
            ?: RepeatMode.OFF
        set(value) {
            prefs.edit().putString(KEY_REPEAT, value.name).apply()
        }

    var lastTrackId: String?
        get() = prefs.getString(KEY_LAST_TRACK_ID, null)
        set(value) {
            prefs.edit().putString(KEY_LAST_TRACK_ID, value).apply()
        }

    var lastPositionMs: Long
        get() = prefs.getLong(KEY_LAST_POS_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_POS_MS, value.coerceAtLeast(0L)).apply()
        }

    companion object {
        private const val KEY_SORT = "sort_option"
        private const val KEY_SHUFFLE = "shuffle_enabled"
        private const val KEY_REPEAT = "repeat_mode"
        private const val KEY_LAST_TRACK_ID = "last_track_id"
        private const val KEY_LAST_POS_MS = "last_pos_ms"
    }
}
