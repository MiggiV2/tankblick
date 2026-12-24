package de.mymiggi.tankblick.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A DataStore that keeps its preferences in memory, for JVM tests.
 *
 * The file-backed DataStore writes a scratch file and renames it over the real
 * one. On Windows that rename fails whenever the target exists, so tests built
 * on it only passed on Linux. The stores under test only see the DataStore
 * interface, which this implements the same way: updates run one at a time and
 * every collector sees the new value.
 */
class InMemoryDataStore(
    initial: Preferences = emptyPreferences(),
) : DataStore<Preferences> {

    private val state = MutableStateFlow(initial)
    private val mutex = Mutex()

    override val data: Flow<Preferences> = state

    override suspend fun updateData(
        transform: suspend (t: Preferences) -> Preferences,
    ): Preferences = mutex.withLock {
        // Frozen copy, so a caller holding on to the MutablePreferences it
        // edited cannot change the stored value behind the store's back.
        transform(state.value).toPreferences().also { state.value = it }
    }
}
