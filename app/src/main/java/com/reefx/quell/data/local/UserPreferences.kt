package com.reefx.quell.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

import com.reefx.quell.ui.i18n.AppLanguage

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "syspulse_prefs")

enum class ThemePreference { DARK, LIGHT, SYSTEM }
enum class TempUnit { CELSIUS, FAHRENHEIT }
enum class SizeUnit { BINARY_MIB, METRIC_MB }

data class UserSettings(
    val theme: ThemePreference = ThemePreference.DARK,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val refreshIntervalMs: Int = 1500,
    val tempUnit: TempUnit = TempUnit.CELSIUS,
    val sizeUnit: SizeUnit = SizeUnit.BINARY_MIB,
    val showSystemAppsByDefault: Boolean = false,
    val autoForceStopOnRestrict: Boolean = true,
    val hasSeenPrivilegePrompt: Boolean = false,
    val guardServiceEnabled: Boolean = false,
    val strictGuardMode: Boolean = true,
    val semiFreezeMode: Boolean = true,
    val guardWatchdogIntervalMin: Int = 0
)

class UserPreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME = stringPreferencesKey("theme")
        val LANGUAGE = stringPreferencesKey("language")
        val REFRESH_MS = intPreferencesKey("refresh_ms")
        val TEMP_UNIT = stringPreferencesKey("temp_unit")
        val SIZE_UNIT = stringPreferencesKey("size_unit")
        val SHOW_SYSTEM = booleanPreferencesKey("show_system_apps")
        val AUTO_STOP = booleanPreferencesKey("auto_stop_on_restrict")
        val SEEN_PRIV_PROMPT = booleanPreferencesKey("seen_privilege_prompt")
        val GUARD_SERVICE = booleanPreferencesKey("guard_service_enabled")
        val STRICT_GUARD = booleanPreferencesKey("strict_guard_mode")
        val SEMI_FREEZE = booleanPreferencesKey("semi_freeze_mode")
        val WATCHDOG_INTERVAL_MIN = intPreferencesKey("guard_watchdog_interval_min")
    }

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            theme = runCatching { ThemePreference.valueOf(prefs[Keys.THEME] ?: ThemePreference.DARK.name) }
                .getOrDefault(ThemePreference.DARK),
            language = runCatching { AppLanguage.valueOf(prefs[Keys.LANGUAGE] ?: AppLanguage.SYSTEM.name) }
                .getOrDefault(AppLanguage.SYSTEM),
            refreshIntervalMs = prefs[Keys.REFRESH_MS] ?: 1500,
            tempUnit = runCatching { TempUnit.valueOf(prefs[Keys.TEMP_UNIT] ?: TempUnit.CELSIUS.name) }
                .getOrDefault(TempUnit.CELSIUS),
            sizeUnit = runCatching { SizeUnit.valueOf(prefs[Keys.SIZE_UNIT] ?: SizeUnit.BINARY_MIB.name) }
                .getOrDefault(SizeUnit.BINARY_MIB),
            showSystemAppsByDefault = prefs[Keys.SHOW_SYSTEM] ?: false,
            autoForceStopOnRestrict = prefs[Keys.AUTO_STOP] ?: true,
            hasSeenPrivilegePrompt = prefs[Keys.SEEN_PRIV_PROMPT] ?: false,
            guardServiceEnabled = prefs[Keys.GUARD_SERVICE] ?: false,
            strictGuardMode = prefs[Keys.STRICT_GUARD] ?: true,
            semiFreezeMode = prefs[Keys.SEMI_FREEZE] ?: true,
            guardWatchdogIntervalMin = prefs[Keys.WATCHDOG_INTERVAL_MIN] ?: 0
        )
    }

    suspend fun setTheme(theme: ThemePreference) {
        context.dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setRefreshInterval(intervalMs: Int) {
        context.dataStore.edit { it[Keys.REFRESH_MS] = intervalMs }
    }

    suspend fun setTempUnit(unit: TempUnit) {
        context.dataStore.edit { it[Keys.TEMP_UNIT] = unit.name }
    }

    suspend fun setSizeUnit(unit: SizeUnit) {
        context.dataStore.edit { it[Keys.SIZE_UNIT] = unit.name }
    }

    suspend fun setShowSystemApps(show: Boolean) {
        context.dataStore.edit { it[Keys.SHOW_SYSTEM] = show }
    }

    suspend fun setAutoForceStopOnRestrict(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_STOP] = enabled }
    }

    suspend fun setHasSeenPrivilegePrompt(seen: Boolean) {
        context.dataStore.edit { it[Keys.SEEN_PRIV_PROMPT] = seen }
    }

    suspend fun setGuardServiceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GUARD_SERVICE] = enabled }
    }

    suspend fun setStrictGuardMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.STRICT_GUARD] = enabled }
    }

    suspend fun setSemiFreezeMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SEMI_FREEZE] = enabled }
    }

    suspend fun setGuardWatchdogIntervalMin(minutes: Int) {
        context.dataStore.edit { it[Keys.WATCHDOG_INTERVAL_MIN] = minutes }
    }
}
