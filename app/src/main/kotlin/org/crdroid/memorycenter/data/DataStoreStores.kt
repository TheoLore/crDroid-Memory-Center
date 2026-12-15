package org.crdroid.memorycenter.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.crdroid.memorycenter.engine.CleanerPreferences
import org.crdroid.memorycenter.engine.CleanerStateStore
import org.crdroid.memorycenter.performance.PerformancePolicyState
import org.crdroid.memorycenter.performance.PerformanceStateStore
import org.crdroid.memorycenter.sleep.SleepConfig
import org.crdroid.memorycenter.sleep.SleepConfigStore

private val Context.memoryCenterDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "memory_center_state",
)

private val sharedJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** Device-protected-friendly DataStore backed stores surviving reboot. */
class DataStoreSleepConfigStore(private val context: Context) : SleepConfigStore {
    private val key = stringPreferencesKey("sleep_config_json")

    override suspend fun load(): SleepConfig {
        val raw = context.memoryCenterDataStore.data.first()[key] ?: return SleepConfig()
        return runCatching { sharedJson.decodeFromString<SleepConfig>(raw) }.getOrDefault(SleepConfig())
    }

    override suspend fun save(config: SleepConfig) {
        context.memoryCenterDataStore.edit { prefs ->
            prefs[key] = sharedJson.encodeToString(config)
        }
    }
}

class DataStoreCleanerStateStore(private val context: Context) : CleanerStateStore {
    private val key = stringPreferencesKey("cleaner_prefs_json")

    override suspend fun load(): CleanerPreferences {
        val raw = context.memoryCenterDataStore.data.first()[key] ?: return CleanerPreferences()
        return runCatching { sharedJson.decodeFromString<CleanerPreferences>(raw) }.getOrDefault(CleanerPreferences())
    }

    override suspend fun save(prefs: CleanerPreferences) {
        context.memoryCenterDataStore.edit { store ->
            store[key] = sharedJson.encodeToString(prefs)
        }
    }
}

class DataStorePerformanceStateStore(private val context: Context) : PerformanceStateStore {
    private val key = stringPreferencesKey("performance_policy_json")

    override suspend fun load(): PerformancePolicyState {
        val raw = context.memoryCenterDataStore.data.first()[key] ?: return PerformancePolicyState()
        return runCatching { sharedJson.decodeFromString<PerformancePolicyState>(raw) }
            .getOrDefault(PerformancePolicyState())
    }

    override suspend fun save(state: PerformancePolicyState) {
        context.memoryCenterDataStore.edit { store ->
            store[key] = sharedJson.encodeToString(state)
        }
    }
}
