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
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SealedLightContext
import com.thelightphone.sdk.buildDatabase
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class LogShotField(val label: String) {
    DATE("Date"),
    TIME("Time"),
    SITE("Site"),
}

private fun suggestedNextSite(lastSite: InjectionSite?, enabledSites: List<InjectionSite>): InjectionSite {
    if (lastSite == null || lastSite !in enabledSites) return enabledSites.first()
    val nextIndex = (enabledSites.indexOf(lastSite) + 1) % enabledSites.size
    return enabledSites[nextIndex]
}

class LogShotViewModel(
    private val repository: ShotRepository,
    private val lightContext: SealedLightContext,
    private val editingShotId: Long?,
) : LightViewModel<Unit>() {

    val selectedDate = MutableStateFlow(LocalDate.now())
    val selectedTime = MutableStateFlow(LocalTime.now())
    val selectedSite = MutableStateFlow<InjectionSite?>(null)
    val validationMessage = MutableStateFlow<String?>(null)
    val selectedField = MutableStateFlow(LogShotField.DATE)
    val deleteArmed = MutableStateFlow(false)
    val timeFormat = MutableStateFlow(TimeFormat.HOUR_12)
    val enabledBodyParts = MutableStateFlow(BodyPart.entries.toSet())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val profile = profileFlow(lightContext.dataStore).first()
            timeFormat.value = profile.timeFormat
            enabledBodyParts.value = profile.enabledBodyParts
            if (editingShotId != null) {
                repository.getShotById(editingShotId)?.let { shot ->
                    selectedDate.value = shot.timestampMillis.toLocalDate()
                    selectedTime.value = shot.timestampMillis.toLocalTime()
                    selectedSite.value = shot.site
                }
            } else {
                val enabledSites = InjectionSite.entries.filter { it.bodyPart in profile.enabledBodyParts }
                selectedSite.value = suggestedNextSite(repository.getLatestShot()?.site, enabledSites)
            }
        }
    }

    fun selectField(field: LogShotField) {
        selectedField.value = field
        deleteArmed.value = false
    }

    fun shiftMonth(months: Long) {
        selectedDate.value = selectedDate.value.plusMonths(months)
    }

    fun shiftDay(days: Long) {
        selectedDate.value = selectedDate.value.plusDays(days)
    }

    fun shiftHour(hours: Long) {
        selectedTime.value = selectedTime.value.plusHours(hours)
    }

    fun shiftMinute(minutes: Long) {
        selectedTime.value = selectedTime.value.plusMinutes(minutes)
    }

    fun shiftYear(years: Long) {
        selectedDate.value = selectedDate.value.plusYears(years)
    }

    fun toggleAmPm() {
        selectedTime.value = selectedTime.value.plusHours(12)
    }

    fun selectSite(site: InjectionSite) {
        selectedSite.value = site
        validationMessage.value = null
    }

    fun armDelete() {
        deleteArmed.value = true
    }

    fun submit(onLogged: () -> Unit) {
        val site = selectedSite.value
        if (site == null) {
            validationMessage.value = "Select an injection site"
            return
        }
        val timestampMillis = selectedDate.value
            .atTime(selectedTime.value)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        viewModelScope.launch(Dispatchers.IO) {
            if (editingShotId != null) {
                repository.updateShot(editingShotId, timestampMillis, site)
            } else {
                repository.logShot(timestampMillis, site)
            }
            ShotReminder.sync(lightContext, repository)
            withContext(Dispatchers.Main) {
                onLogged()
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = editingShotId ?: return
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteShot(id)
            ShotReminder.sync(lightContext, repository)
            withContext(Dispatchers.Main) {
                onDeleted()
            }
        }
    }
}

class LogShotScreen(
    sealedActivity: SealedLightActivity,
    private val editingShotId: Long? = null,
) : LightScreen<Unit, LogShotViewModel>(sealedActivity) {

    private val database = AppDatabase.getInstance {
        lightContext.buildDatabase(AppDatabase::class.java, AppDatabase.DATABASE_NAME)
    }
    private val repository = ShotRepository.getInstance(database)

    override val viewModelClass: Class<LogShotViewModel>
        get() = LogShotViewModel::class.java

    override fun createViewModel() = LogShotViewModel(repository, lightContext, editingShotId)

    @Composable
    override fun Content() {
        val selectedDate by viewModel.selectedDate.collectAsState()
        val selectedTime by viewModel.selectedTime.collectAsState()
        val selectedSite by viewModel.selectedSite.collectAsState()
        val validationMessage by viewModel.validationMessage.collectAsState()
        val selectedField by viewModel.selectedField.collectAsState()
        val deleteArmed by viewModel.deleteArmed.collectAsState()
        val timeFormat by viewModel.timeFormat.collectAsState()
        val enabledBodyParts by viewModel.enabledBodyParts.collectAsState()
        val themeColors by LightThemeController.colors.collectAsState()

        LightTheme(colors = themeColors) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text(if (editingShotId != null) "Edit Shot" else "Log Shot"),
                    rightButton = LightBarButton.Icon(
                        painter = rememberSaveIconPainter(),
                        contentDescription = "Save",
                        onClick = { viewModel.submit(onLogged = { goBack() }) },
                    ),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                FieldSelectorRow(
                    fields = LogShotField.entries,
                    selected = selectedField,
                    label = { it.label },
                    value = { field ->
                        when (field) {
                            LogShotField.DATE -> DISPLAY_DATE_FORMAT.format(selectedDate)
                            LogShotField.TIME -> timeFormat.timeFormatter().format(selectedTime)
                            LogShotField.SITE -> selectedSite?.shortLabel ?: "Not selected"
                        }
                    },
                    onSelect = viewModel::selectField,
                    modifier = Modifier
                        .padding(horizontal = 1f.gridUnitsAsDp())
                        .padding(bottom = 1f.gridUnitsAsDp()),
                )

                LightScrollView(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 1f.gridUnitsAsDp()),
                ) {
                    when (selectedField) {
                        LogShotField.DATE -> DateSpinnerRow(
                            date = selectedDate,
                            onShiftMonth = viewModel::shiftMonth,
                            onShiftDay = viewModel::shiftDay,
                            onShiftYear = viewModel::shiftYear,
                        )

                        LogShotField.TIME -> TimeSpinnerRow(
                            time = selectedTime,
                            use24Hour = timeFormat == TimeFormat.HOUR_24,
                            onShiftHour = viewModel::shiftHour,
                            onShiftMinute = viewModel::shiftMinute,
                            onToggleAmPm = viewModel::toggleAmPm,
                        )

                        LogShotField.SITE -> Column {
                            InjectionSite.entries.filter { it.bodyPart in enabledBodyParts }.forEach { site ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.selectSite(site) }
                                        .padding(vertical = 0.25f.gridUnitsAsDp()),
                                ) {
                                    RadioIndicator(
                                        selected = selectedSite == site,
                                        modifier = Modifier.padding(end = 1f.gridUnitsAsDp()),
                                    )
                                    LightText(
                                        text = site.label,
                                        variant = LightTextVariant.Copy,
                                        lighten = selectedSite != site,
                                    )
                                }
                            }
                        }
                    }

                    validationMessage?.let {
                        LightText(
                            text = it,
                            variant = LightTextVariant.Detail,
                            modifier = Modifier.padding(top = 1f.gridUnitsAsDp()),
                        )
                    }

                    if (editingShotId != null) {
                        LightText(
                            text = if (deleteArmed) "Tap again to delete" else "Delete entry",
                            variant = LightTextVariant.Detail,
                            align = TextAlign.Center,
                            lighten = !deleteArmed,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (deleteArmed) {
                                        viewModel.delete(onDeleted = { goBack() })
                                    } else {
                                        viewModel.armDelete()
                                    }
                                }
                                .padding(top = 4f.gridUnitsAsDp()),
                        )
                    }
                }

                BottomNavBar(current = AppTab.LOG, onNavigate = { navigateToTab(it) })
            }
                PokeyAlertModal()
            }
        }
    }
}
