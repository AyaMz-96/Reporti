package com.example.reporti.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.adminDataStore: DataStore<Preferences> by preferencesDataStore(name = "admin_stats_prefs")

data class AdminStatsFilter(
    val period: String = "MONTH", // "WEEK", "MONTH", "YEAR", "ALL"
    val categoryId: Long? = null,
    val sectorId: Long? = null,
    val status: String? = null
)

class AdminPreferencesDataStore(private val context: Context) {

    companion object {
        val KEY_PERIOD = stringPreferencesKey("stats_period")
        val KEY_CATEGORY_ID = longPreferencesKey("stats_category_id")
        val KEY_SECTOR_ID = longPreferencesKey("stats_sector_id")
        val KEY_STATUS = stringPreferencesKey("stats_status")
    }

    val statsFilterFlow: Flow<AdminStatsFilter> = context.adminDataStore.data.map { prefs ->
        AdminStatsFilter(
            period = prefs[KEY_PERIOD] ?: "MONTH",
            categoryId = prefs[KEY_CATEGORY_ID]?.takeIf { it != -1L },
            sectorId = prefs[KEY_SECTOR_ID]?.takeIf { it != -1L },
            status = prefs[KEY_STATUS]?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun saveStatsFilter(filter: AdminStatsFilter) {
        context.adminDataStore.edit { prefs ->
            prefs[KEY_PERIOD] = filter.period
            prefs[KEY_CATEGORY_ID] = filter.categoryId ?: -1L
            prefs[KEY_SECTOR_ID] = filter.sectorId ?: -1L
            prefs[KEY_STATUS] = filter.status ?: ""
        }
    }
}