package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.model.AccentColor
import com.example.data.model.EqualizerPreset
import com.example.data.model.ExpandedPlayerSkin
import com.example.data.model.MiniPlayerBgMode
import com.example.data.model.RepeatMode
import com.example.data.model.ReverbPreset
import com.example.data.model.SortOrder
import com.example.data.model.ThemeMode
import com.example.data.model.VisualizerMode
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "temp_settings")

class SettingsDataStore(private val context: Context) {

    companion object {
        private const val PREFS_CACHE_NAME = "app_theme_cache"
        private const val KEY_CACHED_THEME_MODE = "cached_theme_mode"
        private const val KEY_CACHED_ACCENT_COLOR = "cached_accent_color"
        private const val KEY_CACHED_CUSTOM_ALL_TRACKS_ORDER = "cached_custom_all_tracks_order"
        private const val KEY_CACHED_QUEUE_TRACK_IDS = "cached_queue_track_ids"
        private const val KEY_CACHED_LAST_QUEUE_INDEX = "cached_last_queue_index"
        private const val KEY_CACHED_LAST_TRACK_ID = "cached_last_track_id"
        private const val KEY_CACHED_LAST_POSITION = "cached_last_position"
        private const val KEY_CACHED_SORT_ORDER = "cached_sort_order"

        private const val MAX_MIGRATION_READ_BYTES = 512 * 1024
        private const val VALUE_SCAN_WINDOW = 64

        /**
         * Legacy migration path for installs that predate the SharedPreferences cache.
         *
         * The DataStore file is protobuf, so a plain substring scan over the whole file is
         * wrong: "DARK" also occurs as the MiniPlayerBgMode/ReverbPreset value stored in the
         * same file, which handed light-theme users a dark startup flash and then cached that
         * wrong answer. Locate the value only in the bytes that directly follow the
         * "theme_mode" key instead.
         */
        fun getInitialThemeMode(context: Context): ThemeMode {
            val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
            val name = prefs.getString(KEY_CACHED_THEME_MODE, null)
            if (name != null) {
                return try {
                    ThemeMode.valueOf(name)
                } catch (_: Exception) {
                    ThemeMode.SYSTEM
                }
            }

            try {
                val dataStoreFile = File(context.filesDir, "datastore/temp_settings.preferences_pb")
                if (dataStoreFile.exists() && dataStoreFile.length() in 1..MAX_MIGRATION_READ_BYTES) {
                    val content = dataStoreFile.readBytes().toString(Charsets.ISO_8859_1)
                    val keyIndex = content.indexOf("theme_mode")
                    if (keyIndex >= 0) {
                        // A protobuf string entry stores the value right after its key, so the
                        // enum name can only appear in the few bytes that follow it.
                        val end = minOf(content.length, keyIndex + "theme_mode".length + VALUE_SCAN_WINDOW)
                        val valueRegion = content.substring(keyIndex, end)
                        val detected = when {
                            valueRegion.contains("DARK") -> ThemeMode.DARK
                            valueRegion.contains("LIGHT") -> ThemeMode.LIGHT
                            valueRegion.contains("SYSTEM") -> ThemeMode.SYSTEM
                            else -> null
                        }
                        if (detected != null) {
                            saveCachedThemeMode(context, detected)
                            return detected
                        }
                    }
                }
            } catch (_: Exception) {}

            return ThemeMode.SYSTEM
        }

        fun saveCachedThemeMode(context: Context, mode: ThemeMode) {
            try {
                context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CACHED_THEME_MODE, mode.name)
                    .apply()
            } catch (_: Exception) {}
        }

        fun getInitialAccentColor(context: Context): AccentColor {
            val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
            val name = prefs.getString(KEY_CACHED_ACCENT_COLOR, null)
            if (name != null) {
                return try {
                    AccentColor.valueOf(name)
                } catch (_: Exception) {
                    AccentColor.TURQUOISE
                }
            }
            return AccentColor.TURQUOISE
        }

        fun saveCachedAccentColor(context: Context, accentColor: AccentColor) {
            try {
                context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_CACHED_ACCENT_COLOR, accentColor.name)
                    .apply()
            } catch (_: Exception) {}
        }

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_ACCENT_COLOR = stringPreferencesKey("accent_color")
        private val KEY_GLOBAL_BACKGROUND_ENABLED = booleanPreferencesKey("global_background_enabled")
        private val KEY_VISUALIZER_ENABLED = booleanPreferencesKey("visualizer_enabled")
        private val KEY_VISUALIZER_MODE = stringPreferencesKey("visualizer_mode")
        private val KEY_VISUALIZER_BANDS = intPreferencesKey("visualizer_bands")
        private val KEY_VISUALIZER_SENSITIVITY = floatPreferencesKey("visualizer_sensitivity")
        private val KEY_LAST_TRACK_ID = longPreferencesKey("last_track_id")
        private val KEY_LAST_POSITION = longPreferencesKey("last_position")
        private val KEY_REPEAT_MODE = stringPreferencesKey("repeat_mode")
        private val KEY_SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        private val KEY_EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        private val KEY_EQ_PRESET = stringPreferencesKey("eq_preset")
        private val KEY_EQ_LEVELS = stringPreferencesKey("eq_levels")
        private val KEY_EQ_PREAMP = intPreferencesKey("eq_preamp")
        private val KEY_BASS_BOOST_ENABLED = booleanPreferencesKey("bass_boost_enabled")
        private val KEY_BASS_BOOST_STRENGTH = intPreferencesKey("bass_boost_strength")
        private val KEY_VIRTUALIZER_ENABLED = booleanPreferencesKey("virtualizer_enabled")
        private val KEY_VIRTUALIZER_STRENGTH = intPreferencesKey("virtualizer_strength")
        private val KEY_REVERB_ENABLED = booleanPreferencesKey("reverb_enabled")
        private val KEY_REVERB_PRESET = stringPreferencesKey("reverb_preset")
        private val KEY_LOUDNESS_ENABLED = booleanPreferencesKey("loudness_enabled")
        private val KEY_LOUDNESS_GAIN = intPreferencesKey("loudness_gain")
        private val KEY_PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        private val KEY_PLAYBACK_PITCH = floatPreferencesKey("playback_pitch")
        private val KEY_MINI_PLAYER_BG_MODE = stringPreferencesKey("mini_player_bg_mode")
        private val KEY_MINI_PLAYER_CUSTOM_COLOR = longPreferencesKey("mini_player_custom_color")
        private val KEY_AUTO_ROTATE = booleanPreferencesKey("auto_rotate")
        private val KEY_LIQUID_GLASS_PLAYER_ENABLED = booleanPreferencesKey("liquid_glass_player_enabled")
        private val KEY_EXPANDED_PLAYER_SKIN = stringPreferencesKey("expanded_player_skin")
        private val KEY_REPLAY_GAIN_ENABLED = booleanPreferencesKey("replay_gain_enabled")
        private val KEY_CROSSFADE_ENABLED = booleanPreferencesKey("crossfade_enabled")
        private val KEY_CROSSFADE_DURATION_SECONDS = intPreferencesKey("crossfade_duration_seconds")
        private val KEY_QUEUE_TRACK_IDS = stringPreferencesKey("queue_track_ids")
        private val KEY_LAST_QUEUE_INDEX = intPreferencesKey("last_queue_index")
        private val KEY_CUSTOM_ALL_TRACKS_ORDER = stringPreferencesKey("custom_all_tracks_order")
        private val KEY_MUSIC_FOLDERS = stringPreferencesKey("music_folders")
        private val KEY_MUSIC_FOLDER_SETUP_COMPLETED = booleanPreferencesKey("music_folder_setup_completed")
    }

    val musicFoldersFlow: Flow<List<String>> = context.dataStore.data.map { preferences ->
        preferences[KEY_MUSIC_FOLDERS]
            ?.split("\n")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    val musicFolderSetupCompletedFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_MUSIC_FOLDER_SETUP_COMPLETED] ?: false
    }

    suspend fun completeMusicFolderSetup() {
        context.dataStore.edit { preferences ->
            preferences[KEY_MUSIC_FOLDER_SETUP_COMPLETED] = true
        }
    }

    suspend fun saveMusicFolders(uris: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[KEY_MUSIC_FOLDERS] = uris.distinct().joinToString("\n")
        }
    }

    fun getInitialCustomAllTracksOrder(): List<Long> {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHED_CUSTOM_ALL_TRACKS_ORDER, null) ?: ""
        return if (raw.isBlank()) emptyList() else raw.split(",").mapNotNull { it.trim().toLongOrNull() }
    }

    /**
     * Reads the saved queue only. Falling back to the library's manual order here made an
     * intentionally empty queue restore the whole library as the playback queue on next start.
     */
    fun getInitialQueueTrackIds(): List<Long> {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHED_QUEUE_TRACK_IDS, null) ?: ""
        return if (raw.isBlank()) emptyList() else raw.split(",").mapNotNull { it.trim().toLongOrNull() }
    }

    /**
     * Returns null only when no queue snapshot has ever been saved. An empty list is a
     * deliberately saved empty queue and must not be confused with missing legacy data.
     */
    suspend fun getSavedQueueTrackIds(): List<Long>? {
        val stored = context.dataStore.data.first()
        if (stored.contains(KEY_QUEUE_TRACK_IDS)) {
            val raw = stored[KEY_QUEUE_TRACK_IDS].orEmpty()
            return if (raw.isBlank()) emptyList() else raw.split(",").mapNotNull { it.trim().toLongOrNull() }
        }

        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_CACHED_QUEUE_TRACK_IDS)) return null
        val raw = prefs.getString(KEY_CACHED_QUEUE_TRACK_IDS, "").orEmpty()
        return if (raw.isBlank()) emptyList() else raw.split(",").mapNotNull { it.trim().toLongOrNull() }
    }

    fun getInitialFavoritesOrder(): List<Long> {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("cached_favorites_order", null) ?: ""
        return if (raw.isBlank()) emptyList() else raw.split(",").mapNotNull { it.trim().toLongOrNull() }
    }

    fun saveCachedFavoritesOrder(ids: List<Long>) {
        try {
            context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("cached_favorites_order", ids.joinToString(","))
                .apply()
        } catch (_: Exception) {}
    }

    fun getInitialSortOrder(): SortOrder {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CACHED_SORT_ORDER, null) ?: return SortOrder.BY_TITLE
        return try {
            SortOrder.valueOf(raw)
        } catch (_: Exception) {
            SortOrder.BY_TITLE
        }
    }

    fun saveCachedSortOrder(order: SortOrder) {
        try {
            context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_SORT_ORDER, order.name)
                .apply()
        } catch (_: Exception) {}
    }

    fun getInitialPlaylistOrder(playlistId: Long): List<Long> {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("cached_playlist_order_$playlistId", null) ?: ""
        return if (raw.isBlank()) emptyList() else raw.split(",").mapNotNull { it.trim().toLongOrNull() }
    }

    fun saveCachedPlaylistOrder(playlistId: Long, ids: List<Long>) {
        try {
            context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("cached_playlist_order_$playlistId", ids.joinToString(","))
                .apply()
        } catch (_: Exception) {}
    }

    fun getInitialLastQueueIndex(): Int {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_CACHED_LAST_QUEUE_INDEX, -1)
    }

    fun getInitialLastTrackId(): Long {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_CACHED_LAST_TRACK_ID, -1L)
    }

    fun getInitialLastPosition(): Long {
        val prefs = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_CACHED_LAST_POSITION, 0L)
    }

    val customAllTracksOrderFlow: Flow<List<Long>> = context.dataStore.data.map { preferences ->
        val raw = preferences[KEY_CUSTOM_ALL_TRACKS_ORDER] ?: ""
        if (raw.isBlank()) {
            getInitialCustomAllTracksOrder()
        } else {
            raw.split(",").mapNotNull { it.trim().toLongOrNull() }
        }
    }.onStart {
        val initial = getInitialCustomAllTracksOrder()
        emit(initial)
    }

    /**
     * Persists only the library's manual order. It must not touch the queue keys: this is
     * called whenever the user reorders the library, and overwriting the saved queue here
     * replaced the playback queue with the whole library the next time the app started.
     */
    suspend fun saveCustomAllTracksOrder(trackIds: List<Long>) {
        val str = trackIds.joinToString(",")
        try {
            context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_CUSTOM_ALL_TRACKS_ORDER, str)
                .apply()
        } catch (_: Exception) {}
        context.dataStore.edit { preferences ->
            preferences[KEY_CUSTOM_ALL_TRACKS_ORDER] = str
        }
    }

    val queueTrackIdsFlow: Flow<List<Long>> = context.dataStore.data.map { preferences ->
        val raw = preferences[KEY_QUEUE_TRACK_IDS] ?: ""
        if (raw.isBlank()) {
            getInitialQueueTrackIds()
        } else {
            raw.split(",").mapNotNull { it.trim().toLongOrNull() }
        }
    }.onStart {
        val initial = getInitialQueueTrackIds()
        emit(initial)
    }

    val lastQueueIndexFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_LAST_QUEUE_INDEX] ?: -1
    }

    val crossfadeEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_CROSSFADE_ENABLED] ?: true
    }

    val crossfadeDurationSecondsFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_CROSSFADE_DURATION_SECONDS] ?: 4
    }

    val replayGainEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_REPLAY_GAIN_ENABLED] ?: true
    }

    val autoRotateFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_AUTO_ROTATE] ?: true
    }

    val expandedPlayerSkinFlow: Flow<ExpandedPlayerSkin> = context.dataStore.data.map { preferences ->
        val storedSkin = preferences[KEY_EXPANDED_PLAYER_SKIN]
        if (storedSkin != null) {
            runCatching { ExpandedPlayerSkin.valueOf(storedSkin) }.getOrDefault(ExpandedPlayerSkin.CLASSIC)
        } else if (preferences[KEY_LIQUID_GLASS_PLAYER_ENABLED] == true) {
            ExpandedPlayerSkin.LIQUID_GLASS
        } else {
            ExpandedPlayerSkin.CLASSIC
        }
    }

    val miniPlayerBgModeFlow: Flow<MiniPlayerBgMode> = context.dataStore.data.map { preferences ->
        val name = preferences[KEY_MINI_PLAYER_BG_MODE] ?: MiniPlayerBgMode.ALBUM_ART.name
        try {
            MiniPlayerBgMode.valueOf(name).let { mode ->
                if (mode == MiniPlayerBgMode.SYSTEM) MiniPlayerBgMode.ALBUM_ART else mode
            }
        } catch (_: Exception) {
            MiniPlayerBgMode.ALBUM_ART
        }
    }

    val miniPlayerCustomColorFlow: Flow<Long> = context.dataStore.data.map { preferences ->
        preferences[KEY_MINI_PLAYER_CUSTOM_COLOR] ?: 0xFF1E1F24L
    }

    val themeModeFlow: Flow<ThemeMode> = context.dataStore.data.map { preferences ->
        val name = preferences[KEY_THEME_MODE]
        if (name != null) {
            try {
                saveCachedThemeMode(context, ThemeMode.valueOf(name))
            } catch (_: Exception) {}
        }
        val currentName = name ?: getInitialThemeMode(context).name
        try {
            ThemeMode.valueOf(currentName)
        } catch (_: Exception) {
            ThemeMode.SYSTEM
        }
    }

    val globalBackgroundEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_GLOBAL_BACKGROUND_ENABLED] ?: true
    }

    val accentColorFlow: Flow<AccentColor> = context.dataStore.data.map { preferences ->
        val name = preferences[KEY_ACCENT_COLOR]
        if (name != null) {
            try {
                saveCachedAccentColor(context, AccentColor.valueOf(name))
            } catch (_: Exception) {}
        }
        val currentName = name ?: getInitialAccentColor(context).name
        try {
            AccentColor.valueOf(currentName)
        } catch (_: Exception) {
            AccentColor.TURQUOISE
        }
    }

    val visualizerEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_VISUALIZER_ENABLED] ?: true
    }

    val visualizerModeFlow: Flow<VisualizerMode> = context.dataStore.data.map { preferences ->
        val name = preferences[KEY_VISUALIZER_MODE] ?: VisualizerMode.AMPLITUDE.name
        try {
            VisualizerMode.valueOf(name)
        } catch (_: Exception) {
            VisualizerMode.AMPLITUDE
        }
    }

    val visualizerBandsFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_VISUALIZER_BANDS] ?: 32
    }

    val visualizerSensitivityFlow: Flow<Float> = context.dataStore.data.map { preferences ->
        preferences[KEY_VISUALIZER_SENSITIVITY] ?: 1.0f
    }

    val lastTrackIdFlow: Flow<Long> = context.dataStore.data.map { preferences ->
        preferences[KEY_LAST_TRACK_ID] ?: -1L
    }

    val lastPositionFlow: Flow<Long> = context.dataStore.data.map { preferences ->
        preferences[KEY_LAST_POSITION] ?: 0L
    }

    val repeatModeFlow: Flow<RepeatMode> = context.dataStore.data.map { preferences ->
        val name = preferences[KEY_REPEAT_MODE] ?: RepeatMode.OFF.name
        try {
            RepeatMode.valueOf(name)
        } catch (_: Exception) {
            RepeatMode.OFF
        }
    }

    val shuffleEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_SHUFFLE_ENABLED] ?: false
    }

    val eqEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_EQ_ENABLED] ?: true
    }

    val eqPresetFlow: Flow<EqualizerPreset> = context.dataStore.data.map { preferences ->
        val name = preferences[KEY_EQ_PRESET] ?: EqualizerPreset.FLAT.name
        try {
            EqualizerPreset.valueOf(name)
        } catch (_: Exception) {
            EqualizerPreset.FLAT
        }
    }

    val eqLevelsFlow: Flow<List<Int>> = context.dataStore.data.map { preferences ->
        val raw = preferences[KEY_EQ_LEVELS] ?: "0,0,0,0,0"
        raw.split(",").mapNotNull { it.trim().toIntOrNull() }.ifEmpty { listOf(0, 0, 0, 0, 0) }
    }

    val eqPreampFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_EQ_PREAMP] ?: 0
    }

    val bassBoostEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_BASS_BOOST_ENABLED] ?: false
    }

    val bassBoostStrengthFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_BASS_BOOST_STRENGTH] ?: 0
    }

    val virtualizerEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_VIRTUALIZER_ENABLED] ?: false
    }

    val virtualizerStrengthFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_VIRTUALIZER_STRENGTH] ?: 0
    }

    val reverbEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_REVERB_ENABLED] ?: false
    }

    val reverbPresetFlow: Flow<ReverbPreset> = context.dataStore.data.map { preferences ->
        val name = preferences[KEY_REVERB_PRESET] ?: ReverbPreset.NONE.name
        try {
            ReverbPreset.valueOf(name)
        } catch (_: Exception) {
            ReverbPreset.NONE
        }
    }

    val loudnessEnabledFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_LOUDNESS_ENABLED] ?: false
    }

    val loudnessGainFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_LOUDNESS_GAIN] ?: 0
    }

    val playbackSpeedFlow: Flow<Float> = context.dataStore.data.map { preferences ->
        preferences[KEY_PLAYBACK_SPEED] ?: 1.0f
    }

    val playbackPitchFlow: Flow<Float> = context.dataStore.data.map { preferences ->
        preferences[KEY_PLAYBACK_PITCH] ?: 1.0f
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        saveCachedThemeMode(context, mode)
        context.dataStore.edit { preferences ->
            preferences[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setGlobalBackgroundEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_GLOBAL_BACKGROUND_ENABLED] = enabled
        }
    }

    suspend fun setAccentColor(accentColor: AccentColor) {
        saveCachedAccentColor(context, accentColor)
        context.dataStore.edit { preferences ->
            preferences[KEY_ACCENT_COLOR] = accentColor.name
        }
    }

    suspend fun setVisualizerEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_VISUALIZER_ENABLED] = enabled
        }
    }

    suspend fun setVisualizerMode(mode: VisualizerMode) {
        context.dataStore.edit { preferences ->
            preferences[KEY_VISUALIZER_MODE] = mode.name
        }
    }

    suspend fun setVisualizerBands(bands: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_VISUALIZER_BANDS] = bands
        }
    }

    suspend fun setVisualizerSensitivity(sensitivity: Float) {
        context.dataStore.edit { preferences ->
            preferences[KEY_VISUALIZER_SENSITIVITY] = sensitivity
        }
    }

    /**
     * Saves the playback session only. The queue and the library's manual order are separate
     * lists: writing the queue into the custom-order keys here meant that simply listening to
     * music replaced the user's hand-arranged library order (this runs on every track change).
     */
    suspend fun savePlaybackState(
        trackId: Long,
        position: Long,
        queueIds: List<Long>? = null,
        queueIndex: Int? = null
    ) {
        try {
            val editor = context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE).edit()
            editor.putLong(KEY_CACHED_LAST_TRACK_ID, trackId)
            editor.putLong(KEY_CACHED_LAST_POSITION, position)
            if (queueIds != null) {
                editor.putString(KEY_CACHED_QUEUE_TRACK_IDS, queueIds.joinToString(","))
            }
            if (queueIndex != null) {
                editor.putInt(KEY_CACHED_LAST_QUEUE_INDEX, queueIndex)
            }
            // apply() writes in the background; commit() blocked the caller until the disk
            // flush completed, and this runs on UI-adjacent paths.
            editor.apply()
        } catch (_: Exception) {}
        context.dataStore.edit { preferences ->
            preferences[KEY_LAST_TRACK_ID] = trackId
            preferences[KEY_LAST_POSITION] = position
            if (queueIds != null) {
                preferences[KEY_QUEUE_TRACK_IDS] = queueIds.joinToString(",")
            }
            if (queueIndex != null) {
                preferences[KEY_LAST_QUEUE_INDEX] = queueIndex
            }
        }
    }

    suspend fun saveQueue(trackIds: List<Long>, queueIndex: Int) {
        val qStr = trackIds.joinToString(",")
        try {
            context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_QUEUE_TRACK_IDS, qStr)
                .putInt(KEY_CACHED_LAST_QUEUE_INDEX, queueIndex)
                .apply()
        } catch (_: Exception) {}
        context.dataStore.edit { preferences ->
            preferences[KEY_QUEUE_TRACK_IDS] = qStr
            preferences[KEY_LAST_QUEUE_INDEX] = queueIndex
        }
    }

    suspend fun setRepeatMode(mode: RepeatMode) {
        context.dataStore.edit { preferences ->
            preferences[KEY_REPEAT_MODE] = mode.name
        }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SHUFFLE_ENABLED] = enabled
        }
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_EQ_ENABLED] = enabled
        }
    }

    suspend fun setEqualizerPreset(preset: EqualizerPreset) {
        context.dataStore.edit { preferences ->
            preferences[KEY_EQ_PRESET] = preset.name
        }
    }

    suspend fun setEqualizerLevels(levels: List<Int>) {
        context.dataStore.edit { preferences ->
            preferences[KEY_EQ_LEVELS] = levels.joinToString(",")
        }
    }

    suspend fun setEqPreamp(preamp: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_EQ_PREAMP] = preamp
        }
    }

    suspend fun setBassBoostEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BASS_BOOST_ENABLED] = enabled
        }
    }

    suspend fun setBassBoostStrength(strength: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BASS_BOOST_STRENGTH] = strength.coerceIn(0, 1000)
        }
    }

    suspend fun setVirtualizerEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_VIRTUALIZER_ENABLED] = enabled
        }
    }

    suspend fun setVirtualizerStrength(strength: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_VIRTUALIZER_STRENGTH] = strength.coerceIn(0, 1000)
        }
    }

    suspend fun setReverbEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_REVERB_ENABLED] = enabled
        }
    }

    suspend fun setReverbPreset(preset: ReverbPreset) {
        context.dataStore.edit { preferences ->
            preferences[KEY_REVERB_PRESET] = preset.name
        }
    }

    suspend fun setLoudnessEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LOUDNESS_ENABLED] = enabled
        }
    }

    suspend fun setLoudnessGain(gain: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LOUDNESS_GAIN] = gain.coerceIn(0, 1000)
        }
    }

    suspend fun setPlaybackSpeed(speed: Float) {
        context.dataStore.edit { preferences ->
            preferences[KEY_PLAYBACK_SPEED] = speed.coerceIn(0.25f, 3.0f)
        }
    }

    suspend fun setPlaybackPitch(pitch: Float) {
        context.dataStore.edit { preferences ->
            preferences[KEY_PLAYBACK_PITCH] = pitch.coerceIn(0.25f, 3.0f)
        }
    }

    suspend fun setMiniPlayerBgMode(mode: MiniPlayerBgMode) {
        context.dataStore.edit { preferences ->
            val supportedMode = if (mode == MiniPlayerBgMode.SYSTEM) MiniPlayerBgMode.ALBUM_ART else mode
            preferences[KEY_MINI_PLAYER_BG_MODE] = supportedMode.name
        }
    }

    suspend fun setMiniPlayerCustomColor(color: Long) {
        context.dataStore.edit { preferences ->
            preferences[KEY_MINI_PLAYER_CUSTOM_COLOR] = color
        }
    }

    suspend fun setAutoRotate(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AUTO_ROTATE] = enabled
        }
    }

    suspend fun setExpandedPlayerSkin(skin: ExpandedPlayerSkin) {
        context.dataStore.edit { preferences ->
            preferences[KEY_EXPANDED_PLAYER_SKIN] = skin.name
            preferences[KEY_LIQUID_GLASS_PLAYER_ENABLED] = skin == ExpandedPlayerSkin.LIQUID_GLASS
        }
    }

    suspend fun setReplayGainEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_REPLAY_GAIN_ENABLED] = enabled
        }
    }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CROSSFADE_ENABLED] = enabled
        }
    }

    suspend fun setCrossfadeDurationSeconds(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CROSSFADE_DURATION_SECONDS] = seconds.coerceIn(1, 10)
        }
    }

    /**
     * Clears both stores. The SharedPreferences cache feeds the synchronous startup reads and
     * the fallbacks in themeModeFlow/accentColorFlow, so clearing DataStore alone let the old
     * theme, accent, queue and sort order survive a "reset settings".
     */
    suspend fun resetSettings() {
        try {
            context.getSharedPreferences(PREFS_CACHE_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply()
        } catch (_: Exception) {}
        context.dataStore.edit { preferences ->
            preferences.clear()
        }
    }
}
