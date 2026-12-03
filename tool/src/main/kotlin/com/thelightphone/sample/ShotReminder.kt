package com.thelightphone.sample

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.thelightphone.sdk.LightAlert
import com.thelightphone.sdk.SealedLightContext
import com.thelightphone.sdk.ui.LightFullscreenModal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The "shot day" reminder: one alert, due 7 days after the latest logged shot. It follows the real last shot, so
 * logging early or late, editing a shot or deleting one moves or clears it.
 */
object ShotReminder {
    private const val ALERT_ID = "next-shot"
    private const val CYCLE_DAYS = 7L

    /**
     * Schedules the reminder for [latestShotMillis] + 7 days, or clears it when there is no shot or that time has
     * already passed. A time in the past is never scheduled: the SDK would deliver it at once, on every call.
     */
    fun sync(lightContext: SealedLightContext, latestShotMillis: Long?, nowMillis: Long = System.currentTimeMillis()) {
        val notifications = lightContext.notifications
        val dueAt = latestShotMillis?.let { dueAtMillis(it) }
        if (dueAt == null || dueAt <= nowMillis) {
            notifications.cancel(ALERT_ID)
            return
        }
        // Without the "alerts" capability (an older build of the host) scheduling throws; the countdown still works.
        runCatching {
            notifications.schedule(id = ALERT_ID, triggerAtMillis = dueAt, title = "Shot day", text = "Time for your next shot.")
        }
    }

    fun sync(lightContext: SealedLightContext, repository: ShotRepository) {
        sync(lightContext, repository.getLatestShot()?.timestampMillis)
    }

    /** When the next shot is due after one taken at [shotMillis]. */
    fun dueAtMillis(shotMillis: Long): Long = shotMillis.toZonedDateTime().plusDays(CYCLE_DAYS).toInstant().toEpochMilli()
}

/** The most recent reminder delivered to the tool, until the user closes it. */
object PokeyAlerts {
    private val _received = MutableStateFlow<LightAlert?>(null)
    val received: StateFlow<LightAlert?> = _received.asStateFlow()

    fun receive(alert: LightAlert) {
        _received.value = alert
    }

    fun clear() {
        _received.value = null
    }
}

/** Shows a delivered reminder over the screen; closing it dismisses the notification so LightOS stops bringing the tool back. */
@Composable
fun PokeyAlertModal() {
    val alert by PokeyAlerts.received.collectAsState()
    alert?.let { shown ->
        LightFullscreenModal(
            message = listOf(shown.title, shown.text).filter(String::isNotBlank).joinToString("\n"),
            onClose = {
                shown.dismiss()
                PokeyAlerts.clear()
            },
        )
    }
}
