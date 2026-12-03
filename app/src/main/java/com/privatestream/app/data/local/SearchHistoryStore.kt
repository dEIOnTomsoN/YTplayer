package com.privatestream.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.searchHistoryDataStore: DataStore<Preferences> by preferencesDataStore(name = "search_history")

/** Recent searches (newest first, case-insensitively de-duplicated, capped at [MAX_ITEMS]). */
@Singleton
class SearchHistoryStore @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val key = stringPreferencesKey("queries")

    val history: Flow<List<String>> = context.searchHistoryDataStore.data.map { it.read() }

    suspend fun add(query: String) {
        val q = query.trim().replace('\n', ' ')
        if (q.isEmpty()) return
        context.searchHistoryDataStore.edit { prefs ->
            val updated = (listOf(q) + prefs.read().filterNot { it.equals(q, ignoreCase = true) })
                .take(MAX_ITEMS)
            prefs[key] = updated.joinToString("\n")
        }
    }

    suspend fun remove(query: String) {
        context.searchHistoryDataStore.edit { prefs ->
            prefs[key] = prefs.read().filterNot { it == query }.joinToString("\n")
        }
    }

    suspend fun clear() {
        context.searchHistoryDataStore.edit { it.remove(key) }
    }

    private fun Preferences.read(): List<String> =
        this[key].orEmpty().split('\n').filter { it.isNotBlank() }

    private companion object {
        const val MAX_ITEMS = 15
    }
}
