package com.thelightphone.sample

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SealedLightContext
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalTime

class ScheduleViewModel(
    private val lightContext: SealedLightContext,
) : LightViewModel<Unit>() {

    val schedule = MutableStateFlow<ShotSchedule>(ShotSchedule.Default)
    val remindersOn = MutableStateFlow(true)
    val timeFormat = MutableStateFlow(TimeFormat.HOUR_12)

    init {
        viewModelScope.launch { scheduleFlow(lightContext.dataStore).collect { schedule.value = it } }
        viewModelScope.launch { remindersEnabledFlow(lightContext.dataStore).collect { remindersOn.value = it } }
        viewModelScope.launch { timeFormatFlow(lightContext.dataStore).collect { timeFormat.value = it } }
    }

    fun choose(preset: SchedulePreset) = save(preset.starting(schedule.value))

    fun nextDay(slot: ScheduleSlot) = save(schedule.value.withNextDay(slot))

    fun shiftRollingDays(amount: Int) {
        val current = schedule.value as? ShotSchedule.Rolling ?: return
        save(ShotSchedule.Rolling((current.days + amount).coerceIn(ShotSchedule.MIN_ROLLING_DAYS, ShotSchedule.MAX_ROLLING_DAYS)))
    }

    fun setReminders(on: Boolean) {
        remindersOn.value = on
        ShotReminder.setEnabled(lightContext, on)
        // NonCancellable: leaving the screen right after a tap must not cut the write off.
        viewModelScope.launch(Dispatchers.IO) { withContext(NonCancellable) { setRemindersEnabled(lightContext.dataStore, on) } }
    }

    private fun save(new: ShotSchedule) {
        schedule.value = new
        viewModelScope.launch(Dispatchers.IO) { withContext(NonCancellable) { setShotSchedule(lightContext.dataStore, new) } }
    }
}

/** Choose how often the next shot is due, with the details for the chosen schedule below the choices. */
class ScheduleScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, ScheduleViewModel>(sealedActivity) {

    override val viewModelClass: Class<ScheduleViewModel>
        get() = ScheduleViewModel::class.java

    override fun createViewModel() = ScheduleViewModel(lightContext)

    @Composable
    override fun Content() {
        val schedule by viewModel.schedule.collectAsState()
        val remindersOn by viewModel.remindersOn.collectAsState()
        val timeFormat by viewModel.timeFormat.collectAsState()
        val themeColors by LightThemeController.colors.collectAsState()

        fun time(slot: ScheduleSlot) = schedule.timeOf(slot)?.format(timeFormat.timeFormatter()).orEmpty()

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Schedule"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                LightScrollView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 1f.gridUnitsAsDp()),
                ) {
                    SchedulePreset.entries.forEach { preset ->
                        val selected = schedule.preset == preset
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.choose(preset) }
                                .padding(vertical = 0.45f.gridUnitsAsDp()),
                        ) {
                            RadioIndicator(selected = selected, modifier = Modifier.padding(end = 1f.gridUnitsAsDp()))
                            LightText(text = preset.label, variant = LightTextVariant.Copy, lighten = !selected)
                        }
                    }

                    LightText(
                        text = when (schedule) {
                            is ShotSchedule.Weekly -> "The same day every week."
                            is ShotSchedule.Daily -> "Every day, for daily medicines."
                            is ShotSchedule.SplitDose -> "Two days a week, each with its own time."
                            is ShotSchedule.Rolling -> "A set number of days after your last shot."
                            is ShotSchedule.TwiceMonthly -> "The 1st and the 15th of every month."
                        },
                        variant = LightTextVariant.Detail,
                        lighten = true,
                        modifier = Modifier.padding(top = 0.75f.gridUnitsAsDp()),
                    )

                    when (val s = schedule) {
                        is ShotSchedule.Weekly -> {
                            SelectSettingRow("Day", s.day.fullName(), { viewModel.nextDay(ScheduleSlot.FIRST) }, showEditIcon = true)
                            SelectSettingRow("Time", time(ScheduleSlot.FIRST), { navigateTo(screenFactory = { ScheduleTimeScreen(it, ScheduleSlot.FIRST) }) }, showEditIcon = true)
                        }
                        is ShotSchedule.Daily -> {
                            SelectSettingRow("Time", time(ScheduleSlot.FIRST), { navigateTo(screenFactory = { ScheduleTimeScreen(it, ScheduleSlot.FIRST) }) }, showEditIcon = true)
                        }
                        is ShotSchedule.SplitDose -> {
                            SelectSettingRow("First day", s.firstDay.fullName(), { viewModel.nextDay(ScheduleSlot.FIRST) }, showEditIcon = true)
                            SelectSettingRow("First time", time(ScheduleSlot.FIRST), { navigateTo(screenFactory = { ScheduleTimeScreen(it, ScheduleSlot.FIRST) }) }, showEditIcon = true)
                            SelectSettingRow("Second day", s.secondDay.fullName(), { viewModel.nextDay(ScheduleSlot.SECOND) }, showEditIcon = true)
                            SelectSettingRow("Second time", time(ScheduleSlot.SECOND), { navigateTo(screenFactory = { ScheduleTimeScreen(it, ScheduleSlot.SECOND) }) }, showEditIcon = true)
                        }
                        is ShotSchedule.Rolling -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(top = 1f.gridUnitsAsDp()),
                            ) {
                                LightText(text = "Every", variant = LightTextVariant.Copy)
                                SpinnerSegment(
                                    value = s.days.toString(),
                                    onIncrement = { viewModel.shiftRollingDays(1) },
                                    onDecrement = { viewModel.shiftRollingDays(-1) },
                                )
                                LightText(text = "days", variant = LightTextVariant.Copy)
                            }
                        }
                        is ShotSchedule.TwiceMonthly -> {
                            SelectSettingRow("Time", time(ScheduleSlot.FIRST), { navigateTo(screenFactory = { ScheduleTimeScreen(it, ScheduleSlot.FIRST) }) }, showEditIcon = true)
                        }
                    }

                    ToggleSelectorRow(
                        optionOff = false,
                        optionOn = true,
                        selected = remindersOn,
                        labelOff = "Off",
                        labelOn = "On",
                        onSelect = viewModel::setReminders,
                        title = "Reminder notification",
                        modifier = Modifier.padding(top = 1f.gridUnitsAsDp()),
                    )
                    LightText(
                        text = "A notification when the next shot is due. It can arrive up to an hour late.",
                        variant = LightTextVariant.Detail,
                        lighten = true,
                        modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                    )
                }
            }
        }
    }
}

class ScheduleTimeViewModel(
    private val lightContext: SealedLightContext,
    private val slot: ScheduleSlot,
) : LightViewModel<Unit>() {

    val time = MutableStateFlow(LocalTime.of(8, 0))
    val timeFormat = MutableStateFlow(TimeFormat.HOUR_12)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            timeFormat.value = timeFormatFlow(lightContext.dataStore).first()
            scheduleFlow(lightContext.dataStore).first().timeOf(slot)?.let { time.value = it }
        }
    }

    fun shiftHour(amount: Long) = change(time.value.plusHours(amount))

    fun shiftMinute(amount: Long) = change(time.value.plusMinutes(amount))

    fun toggleAmPm() = change(time.value.plusHours(12))

    private fun change(new: LocalTime) {
        time.value = new
        viewModelScope.launch(Dispatchers.IO) {
            withContext(NonCancellable) {
                val current = scheduleFlow(lightContext.dataStore).first()
                setShotSchedule(lightContext.dataStore, current.withTime(slot, new))
            }
        }
    }
}

/** Sets one time of the schedule with hour and minute spinners; every change saves at once. */
class ScheduleTimeScreen(
    sealedActivity: SealedLightActivity,
    private val slot: ScheduleSlot,
) : LightScreen<Unit, ScheduleTimeViewModel>(sealedActivity) {

    override val viewModelClass: Class<ScheduleTimeViewModel>
        get() = ScheduleTimeViewModel::class.java

    override fun createViewModel() = ScheduleTimeViewModel(lightContext, slot)

    @Composable
    override fun Content() {
        val time by viewModel.time.collectAsState()
        val timeFormat by viewModel.timeFormat.collectAsState()
        val themeColors by LightThemeController.colors.collectAsState()

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Time"),
                    rightButton = LightBarButton.Icon(
                        painter = rememberSaveIconPainter(),
                        contentDescription = "Save",
                        onClick = { goBack() },
                    ),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                TimeSpinnerRow(
                    time = time,
                    use24Hour = timeFormat == TimeFormat.HOUR_24,
                    onShiftHour = viewModel::shiftHour,
                    onShiftMinute = viewModel::shiftMinute,
                    onToggleAmPm = viewModel::toggleAmPm,
                    modifier = Modifier.padding(top = 2f.gridUnitsAsDp()),
                )
            }
        }
    }
}
