package com.example.splashskipper.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

/**
 * In-memory DataStore test double that serializes read-modify-write transforms with a Mutex
 * (like the real single-process DataStore) and can fail writes on demand.
 */
internal class FakeDataStore(initial: Preferences = emptyPreferences()) : DataStore<Preferences> {
    private val state = MutableStateFlow(initial)
    private val mutex = Mutex()

    @Volatile
    var failWrites: Boolean = false

    var writeCount: Int = 0
        private set

    override val data: Flow<Preferences> get() = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        mutex.withLock {
            if (failWrites) throw IOException("simulated disk write failure")
            val updated = transform(state.value)
            state.value = updated
            writeCount++
            updated
        }
}
