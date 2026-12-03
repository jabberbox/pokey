package com.thelightphone.sample

import android.annotation.SuppressLint
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.thelightphone.sdk.LightJob
import com.thelightphone.sdk.LightJobHandler
import com.thelightphone.sdk.LightJobResult
import com.thelightphone.sdk.LightWork
import com.thelightphone.sdk.SealedLightContext
import com.thelightphone.sdk.buildDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.hours

/** Which shot a reminder has already been posted for, so one shot gets one notification. */
private val LAST_REMINDED_SHOT_KEY = longPreferencesKey("last_reminded_shot_millis")

/** The background check behind the shot-day reminder. */
@LightJob(ShotReminder.JOB_KEY)
val shotReminderJob: LightJobHandler = { lightContext, _ ->
    ShotReminder.check(lightContext)
    LightJobResult.Success(outputFilePath = null, message = null)
}

/**
 * The "shot day" reminder: an ordinary notification, which LightOS shows as a mark next to the tool in its list. It
 * does not open the tool or wake the screen. A background job checks hourly whether the next shot (by the chosen
 * [ShotSchedule]) has come due and posts it once per shot. Opening Pokey clears it. Because the system decides when
 * background jobs run, a reminder can arrive up to an hour or so after the due time, more while the phone is idle.
 */
object ShotReminder {
    const val JOB_KEY = "shot-reminder"

    /** Keeps the hourly check running; safe to call every time a screen shows, since it replaces its own schedule. */
    fun schedule(lightContext: SealedLightContext) {
        LightWork.enqueuePeriodic(lightContext, JOB_KEY, 1.hours)
    }

    /** Turns the reminder on or off: off stops the check and removes a reminder that is showing. */
    fun setEnabled(lightContext: SealedLightContext, enabled: Boolean) {
        if (enabled) {
            schedule(lightContext)
        } else {
            LightWork.cancel(lightContext, JOB_KEY)
            clear(lightContext)
        }
    }

    /** Removes the reminder from the notification list, as when the user opens the tool. */
    fun clear(lightContext: SealedLightContext) {
        lightContext.notifications.cancel()
    }

    /** When the next shot is due after one taken at [shotMillis], on [schedule]. */
    fun dueAtMillis(shotMillis: Long, schedule: ShotSchedule): Long =
        schedule.nextDue(shotMillis.toZonedDateTime()).toInstant().toEpochMilli()

    /** True when the shot taken at [shotMillis] is due at [nowMillis] and no reminder has been posted for it yet. */
    fun shouldRemind(shotMillis: Long, schedule: ShotSchedule, remindedForMillis: Long?, nowMillis: Long): Boolean =
        nowMillis >= dueAtMillis(shotMillis, schedule) && remindedForMillis != shotMillis

    @SuppressLint("MissingPermission") // checked with canPostNotifications() just before posting
    suspend fun check(lightContext: SealedLightContext, nowMillis: Long = System.currentTimeMillis()) {
        val prefs = lightContext.dataStore.data.first()
        if (!prefs.remindersEnabled()) return
        val schedule = prefs.toShotSchedule()
        val database = AppDatabase.getInstance {
            lightContext.buildDatabase(AppDatabase::class.java, AppDatabase.DATABASE_NAME)
        }
        val latest = withContext(Dispatchers.IO) { ShotRepository.getInstance(database).getLatestShot() } ?: return
        val reminded = prefs[LAST_REMINDED_SHOT_KEY]
        if (!shouldRemind(latest.timestampMillis, schedule, reminded, nowMillis)) return
        val notifications = lightContext.notifications
        // Without the permission nothing is marked as reminded, so the next check tries again once it is granted.
        if (!notifications.canPostNotifications()) return
        notifications.post("Shot day", "Time for your next shot.")
        lightContext.dataStore.edit { it[LAST_REMINDED_SHOT_KEY] = latest.timestampMillis }
    }
}
