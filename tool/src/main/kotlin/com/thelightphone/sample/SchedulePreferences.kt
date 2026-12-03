package com.thelightphone.sample

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val SCHEDULE_KEY = stringPreferencesKey("shot_schedule")
private val REMINDERS_ENABLED_KEY = booleanPreferencesKey("shot_reminders_enabled")

internal fun Preferences.toShotSchedule(): ShotSchedule = ShotSchedule.parse(this[SCHEDULE_KEY])

/** Reminders are on unless the user turned them off. */
internal fun Preferences.remindersEnabled(): Boolean = this[REMINDERS_ENABLED_KEY] ?: true

fun scheduleFlow(dataStore: DataStore<Preferences>): Flow<ShotSchedule> =
    dataStore.data.map { it.toShotSchedule() }

fun remindersEnabledFlow(dataStore: DataStore<Preferences>): Flow<Boolean> =
    dataStore.data.map { it.remindersEnabled() }

suspend fun setShotSchedule(dataStore: DataStore<Preferences>, schedule: ShotSchedule) {
    dataStore.edit { prefs -> prefs[SCHEDULE_KEY] = schedule.serialize() }
}

suspend fun setRemindersEnabled(dataStore: DataStore<Preferences>, enabled: Boolean) {
    dataStore.edit { prefs -> prefs[REMINDERS_ENABLED_KEY] = enabled }
}
