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
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class InjectionSitesViewModel(
    private val lightContext: SealedLightContext,
) : LightViewModel<Unit>() {

    val enabledBodyParts = MutableStateFlow(BodyPart.entries.toSet())

    init {
        viewModelScope.launch {
            profileFlow(lightContext.dataStore).collect { enabledBodyParts.value = it.enabledBodyParts }
        }
    }

    fun toggle(bodyPart: BodyPart) {
        val enabled = bodyPart !in enabledBodyParts.value
        // NonCancellable: leaving the screen right after a tap must not cut the write off.
        viewModelScope.launch { withContext(NonCancellable) { setBodyPartEnabled(lightContext.dataStore, bodyPart, enabled) } }
    }
}

/** Which injection sites are in the rotation; at least one always stays on. */
class InjectionSitesScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, InjectionSitesViewModel>(sealedActivity) {

    override val viewModelClass: Class<InjectionSitesViewModel>
        get() = InjectionSitesViewModel::class.java

    override fun createViewModel() = InjectionSitesViewModel(lightContext)

    @Composable
    override fun Content() {
        val enabledBodyParts by viewModel.enabledBodyParts.collectAsState()
        val themeColors by LightThemeController.colors.collectAsState()

        LightTheme(colors = themeColors) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
            ) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Injection Sites"),
                    modifier = Modifier.padding(bottom = 1f.gridUnitsAsDp()),
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 1f.gridUnitsAsDp()),
                ) {
                    BodyPart.entries.forEach { part ->
                        val enabled = part in enabledBodyParts
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggle(part) }
                                .padding(vertical = 0.6f.gridUnitsAsDp()),
                        ) {
                            RadioIndicator(selected = enabled, modifier = Modifier.padding(end = 1f.gridUnitsAsDp()))
                            LightText(text = part.label, variant = LightTextVariant.Heading, lighten = !enabled)
                        }
                    }
                    LightText(
                        text = "Shots rotate through the sites that are on.",
                        variant = LightTextVariant.Detail,
                        lighten = true,
                        modifier = Modifier.padding(top = 1f.gridUnitsAsDp()),
                    )
                }
            }
        }
    }
}
