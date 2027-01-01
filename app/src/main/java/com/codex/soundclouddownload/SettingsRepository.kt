package com.gxbriel.soundo

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.soundoSettingsDataStore by preferencesDataStore(name = "soundo_settings")

object SettingsRepository {
    private val KEY_LANGUAGE = stringPreferencesKey("language")
    private val KEY_LANGUAGE_MIGRATED = booleanPreferencesKey("application_language_migrated")
    private val KEY_THEME = stringPreferencesKey("theme")
    private val KEY_PERFORMANCE_MODE = booleanPreferencesKey("performance_mode")
    private val KEY_SHOW_LAST_TRACK_ON_START = stringPreferencesKey("show_last_track_on_start")
    private val KEY_NETWORK_TEST_AT_MS = longPreferencesKey("network_test_at_ms")
    private val KEY_NETWORK_TEST_PROFILE_ID = stringPreferencesKey("network_test_profile_id")
    const val LANGUAGE_RU = "ru"
    const val LANGUAGE_EN = "en"
    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"
    const val THEME_MINT = "mint"

    fun language(context: Context): Flow<String> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_LANGUAGE] ?: LANGUAGE_RU
        }

    fun theme(context: Context): Flow<String> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_THEME] ?: THEME_DARK
        }

    fun performanceMode(context: Context): Flow<Boolean> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_PERFORMANCE_MODE] ?: false
        }

    fun showLastTrackOnStart(context: Context): Flow<Boolean> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_SHOW_LAST_TRACK_ON_START] != "false"
        }

    fun networkTestAtMs(context: Context): Flow<Long?> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_NETWORK_TEST_AT_MS]
        }

    fun networkTestProfileId(context: Context): Flow<String?> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_NETWORK_TEST_PROFILE_ID]
        }

    suspend fun setLanguage(context: Context, language: String) {
        val normalized = when (language) {
            LANGUAGE_EN -> LANGUAGE_EN
            else -> LANGUAGE_RU
        }
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            preferences[KEY_LANGUAGE] = normalized
            preferences[KEY_LANGUAGE_MIGRATED] = true
        }
        withContext(Dispatchers.Main.immediate) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(normalized))
        }
    }

    /** Migrate the existing picker once, then respect changes made in Android app settings. */
    suspend fun initializeLanguage(context: Context) {
        StartupTrace.traceSuspend("SounDo:SettingsInitializeLanguage") {
            val preferences = context.applicationContext.soundoSettingsDataStore.data.first()
            val appLanguage = AppCompatDelegate.getApplicationLocales().get(0)?.language
            if (preferences[KEY_LANGUAGE_MIGRATED] != true && appLanguage == null) {
                setLanguage(context, preferences[KEY_LANGUAGE] ?: LANGUAGE_RU)
            } else {
                val effectiveLanguage = appLanguage ?: context.resources.configuration.locales[0].language
                val normalized = if (effectiveLanguage == LANGUAGE_EN) LANGUAGE_EN else LANGUAGE_RU
                if (preferences[KEY_LANGUAGE] != normalized || preferences[KEY_LANGUAGE_MIGRATED] != true) {
                    context.applicationContext.soundoSettingsDataStore.edit {
                        it[KEY_LANGUAGE] = normalized
                        it[KEY_LANGUAGE_MIGRATED] = true
                    }
                }
            }
        }
    }

    suspend fun setTheme(context: Context, theme: String) {
        val normalized = when (theme) {
            THEME_LIGHT -> THEME_LIGHT
            THEME_MINT -> THEME_MINT
            else -> THEME_DARK
        }
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            preferences[KEY_THEME] = normalized
        }
    }

    suspend fun setPerformanceMode(context: Context, enabled: Boolean) {
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            preferences[KEY_PERFORMANCE_MODE] = enabled
        }
    }

    suspend fun setShowLastTrackOnStart(context: Context, enabled: Boolean) {
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            preferences[KEY_SHOW_LAST_TRACK_ON_START] = enabled.toString()
        }
    }

    suspend fun setNetworkTestAtMs(context: Context, timestampMs: Long?) {
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            if (timestampMs == null) {
                preferences.remove(KEY_NETWORK_TEST_AT_MS)
            } else {
                preferences[KEY_NETWORK_TEST_AT_MS] = timestampMs
            }
        }
    }

    suspend fun setNetworkTestProfileId(context: Context, profileId: String?) {
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            if (profileId.isNullOrBlank()) {
                preferences.remove(KEY_NETWORK_TEST_PROFILE_ID)
            } else {
                preferences[KEY_NETWORK_TEST_PROFILE_ID] = profileId
            }
        }
    }

    private val KEY_DISMISSED_NETWORK_TIP = stringPreferencesKey("dismissed_network_tip")
    private val KEY_DISMISSED_NETWORK_TIP_PROFILE_ID = stringPreferencesKey("dismissed_network_tip_profile_id")
    private val KEY_SEARCH_HISTORY = stringPreferencesKey("search_history")

    fun dismissedNetworkTip(context: Context): Flow<Boolean> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_DISMISSED_NETWORK_TIP] == "true"
        }

    fun dismissedNetworkTipProfileId(context: Context): Flow<String?> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            preferences[KEY_DISMISSED_NETWORK_TIP_PROFILE_ID]
        }

    suspend fun setDismissedNetworkTip(context: Context, dismissed: Boolean = true) {
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            preferences[KEY_DISMISSED_NETWORK_TIP] = dismissed.toString()
        }
    }

    suspend fun setDismissedNetworkTipForProfile(context: Context, profileId: String?) {
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            preferences[KEY_DISMISSED_NETWORK_TIP] = "true"
            if (profileId.isNullOrBlank()) {
                preferences.remove(KEY_DISMISSED_NETWORK_TIP_PROFILE_ID)
            } else {
                preferences[KEY_DISMISSED_NETWORK_TIP_PROFILE_ID] = profileId
            }
        }
    }

    fun searchHistory(context: Context): Flow<List<String>> =
        context.applicationContext.soundoSettingsDataStore.data.map { preferences ->
            val raw = preferences[KEY_SEARCH_HISTORY] ?: return@map emptyList()
            try {
                val json = org.json.JSONArray(raw)
                val list = mutableListOf<String>()
                for (i in 0 until json.length()) {
                    val item = json.optString(i).trim()
                    if (item.isNotEmpty() && !list.contains(item)) {
                        list.add(item)
                    }
                }
                list
            } catch (t: Throwable) {
                emptyList()
            }
        }

    suspend fun addSearchQuery(context: Context, query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2 || trimmed.startsWith("http://") || trimmed.startsWith("https://")) return
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            val raw = preferences[KEY_SEARCH_HISTORY] ?: "[]"
            val list = mutableListOf<String>()
            try {
                val json = org.json.JSONArray(raw)
                for (i in 0 until json.length()) {
                    val item = json.optString(i).trim()
                    if (item.isNotEmpty() && !item.equals(trimmed, ignoreCase = true)) {
                        list.add(item)
                    }
                }
            } catch (_: Throwable) {}
            list.add(0, trimmed)
            val trimmedList = list.take(8)
            val jsonArr = org.json.JSONArray()
            trimmedList.forEach { jsonArr.put(it) }
            preferences[KEY_SEARCH_HISTORY] = jsonArr.toString()
        }
    }

    suspend fun removeSearchQuery(context: Context, query: String) {
        val trimmed = query.trim()
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            val raw = preferences[KEY_SEARCH_HISTORY] ?: return@edit
            val list = mutableListOf<String>()
            try {
                val json = org.json.JSONArray(raw)
                for (i in 0 until json.length()) {
                    val item = json.optString(i).trim()
                    if (item.isNotEmpty() && !item.equals(trimmed, ignoreCase = true)) {
                        list.add(item)
                    }
                }
            } catch (_: Throwable) {}
            val jsonArr = org.json.JSONArray()
            list.forEach { jsonArr.put(it) }
            preferences[KEY_SEARCH_HISTORY] = jsonArr.toString()
        }
    }

    suspend fun clearSearchHistory(context: Context) {
        context.applicationContext.soundoSettingsDataStore.edit { preferences ->
            preferences.remove(KEY_SEARCH_HISTORY)
        }
    }
}

