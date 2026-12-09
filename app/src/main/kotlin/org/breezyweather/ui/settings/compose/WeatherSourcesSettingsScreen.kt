/*
 * This file is part of Breezy Weather.
 *
 * Breezy Weather is free software: you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as published by the
 * Free Software Foundation, version 3 of the License.
 *
 * Breezy Weather is distributed in the hope that it will be useful, but
 * WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY
 * or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public
 * License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with Breezy Weather. If not, see <https://www.gnu.org/licenses/>.
 */

package org.breezyweather.ui.settings.compose

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import org.breezyweather.BreezyWeather
import org.breezyweather.BuildConfig
import org.breezyweather.R
import org.breezyweather.common.bus.EventBus
import org.breezyweather.common.extensions.currentLocale
import org.breezyweather.common.extensions.plus
import org.breezyweather.common.preference.EditTextPreference
import org.breezyweather.common.preference.ListPreference
import org.breezyweather.common.source.ConfigurableSource
import org.breezyweather.common.source.FeatureSource
import org.breezyweather.common.source.KoreaSources
import org.breezyweather.common.source.LocationSource
import org.breezyweather.common.source.NonFreeNetSource
import org.breezyweather.common.source.RemovedSource
import org.breezyweather.common.source.getName
import org.breezyweather.common.utils.helpers.SnackbarHelper
import org.breezyweather.domain.settings.SettingsChangedMessage
import org.breezyweather.domain.settings.SettingsManager
import org.breezyweather.ui.common.composables.AlertDialogLink
import org.breezyweather.ui.common.composables.SourceView
import org.breezyweather.ui.common.widgets.Material3ExpressiveCardListItem
import org.breezyweather.ui.common.widgets.Material3Scaffold
import org.breezyweather.ui.common.widgets.generateCollapsedScrollBehavior
import org.breezyweather.ui.common.widgets.insets.FitStatusBarTopAppBar
import org.breezyweather.ui.settings.preference.bottomInsetItem
import org.breezyweather.ui.settings.preference.clickablePreferenceItem
import org.breezyweather.ui.settings.preference.composables.EditTextPreferenceViewWithCard
import org.breezyweather.ui.settings.preference.composables.ListPreferenceView
import org.breezyweather.ui.settings.preference.composables.PreferenceScreen
import org.breezyweather.ui.settings.preference.composables.PreferenceViewWithCard
import org.breezyweather.ui.settings.preference.composables.SectionFooter
import org.breezyweather.ui.settings.preference.composables.SectionHeader
import org.breezyweather.ui.settings.preference.largeSeparatorItem
import org.breezyweather.ui.settings.preference.listPreferenceItem
import org.breezyweather.ui.settings.preference.sectionFooterItem
import org.breezyweather.ui.settings.preference.sectionHeaderItem
import org.breezyweather.ui.settings.preference.smallSeparatorItem
import java.text.Collator

/**
 * 날씨 소스 설정.
 *
 * 이 빌드는 대한민국 기상청(KMA)·에어코리아를 쓰기 위한 빌드라서,
 * 화면 맨 위에 기상청 공용 인증키 한 칸만 두고, 전 세계 수십 개 소스 목록은
 * 기본으로 숨긴다(필요하면 맨 아래 '다른 소스 보기'로 펼친다).
 */
@Composable
fun WeatherSourcesSettingsScreen(
    context: Context,
    onNavigateBack: () -> Unit,
    worldwideSources: ImmutableList<FeatureSource>,
    configurableSources: ImmutableList<ConfigurableSource>,
    onApplyKmaToKoreanLocations: (suspend () -> Int)? = null,
    modifier: Modifier = Modifier,
) {
    val scrollBehavior = generateCollapsedScrollBehavior()
    val scope = rememberCoroutineScope()
    var showAllSources by rememberSaveable { mutableStateOf(false) }

    val kmaSource = configurableSources.firstOrNull { it.id == KoreaSources.KMA_ID }
    val kmaConfigured = kmaSource?.isConfigured == true

    val otherConfigurableSources = configurableSources
        .filter {
            // 기상청은 위에서 따로 보여 준다
            it.id != KoreaSources.KMA_ID &&
                // 위치 소스는 자기 화면에서 설정한다
                it !is LocationSource &&
                it.getPreferences(context).isNotEmpty()
        }
        .sortedWith { ws1, ws2 ->
            Collator.getInstance(context.currentLocale).compare(ws1.name, ws2.name)
        }

    Material3Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            FitStatusBarTopAppBar(
                title = stringResource(R.string.settings_weather_sources),
                onBackPressed = onNavigateBack,
                actions = { AboutActivityIconButton(context) },
                scrollBehavior = scrollBehavior
            )
        }
    ) { paddings ->
        PreferenceScreen(
            paddingValues = paddings.plus(PaddingValues(horizontal = dimensionResource(R.dimen.normal_margin)))
        ) {
            if (BuildConfig.FLAVOR == "freenet") {
                clickablePreferenceItem(R.string.settings_weather_source_freenet_disclaimer) { id ->
                    val dialogLinkOpenState = remember { mutableStateOf(false) }

                    Material3ExpressiveCardListItem(
                        surface = MaterialTheme.colorScheme.secondaryContainer,
                        onSurface = MaterialTheme.colorScheme.onSecondaryContainer,
                        isFirst = true,
                        isLast = true,
                        modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.small_margin))
                    ) {
                        Column(
                            modifier = Modifier.padding(
                                top = dimensionResource(R.dimen.normal_margin),
                                start = dimensionResource(R.dimen.normal_margin),
                                end = dimensionResource(R.dimen.normal_margin)
                            )
                        ) {
                            Text(
                                text = stringResource(R.string.settings_weather_source_freenet_disclaimer),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (BuildConfig.INSTALL_INSTRUCTIONS_LINK.startsWith("https://") &&
                                (
                                    !BuildConfig.INSTALL_INSTRUCTIONS_LINK.contains("breezy", ignoreCase = true) ||
                                        BreezyWeather.instance.isSignedByBreezy ||
                                        BreezyWeather.instance.debugMode
                                    )
                            ) {
                                TextButton(
                                    modifier = Modifier.align(Alignment.CenterHorizontally),
                                    onClick = {
                                        dialogLinkOpenState.value = true
                                    }
                                ) {
                                    Text(
                                        text = stringResource(R.string.action_learn_more)
                                    )
                                }
                            }
                        }
                    }
                    if (dialogLinkOpenState.value) {
                        AlertDialogLink(
                            onClose = { dialogLinkOpenState.value = false },
                            linkToOpen = BuildConfig.INSTALL_INSTRUCTIONS_LINK
                        )
                    }
                }
                largeSeparatorItem()
            }

            // 1) 기상청 (대한민국): 공용 인증키 한 칸
            sectionHeaderItem(R.string.settings_weather_source_kma_title)
            if (kmaSource != null) {
                sourcePreferenceItems(context, kmaSource)
            }
            if (kmaConfigured && onApplyKmaToKoreanLocations != null) {
                largeSeparatorItem()
                clickablePreferenceItem(R.string.settings_weather_source_kma_apply_locations) { id ->
                    PreferenceViewWithCard(
                        title = stringResource(id),
                        summary = stringResource(R.string.settings_weather_source_kma_apply_locations_summary),
                        isFirst = true,
                        isLast = true
                    ) {
                        scope.launch {
                            val changed = onApplyKmaToKoreanLocations()
                            val message = if (changed > 0) {
                                context.getString(
                                    R.string.settings_weather_source_kma_apply_locations_done,
                                    changed
                                )
                            } else {
                                context.getString(R.string.settings_weather_source_kma_apply_locations_none)
                            }
                            SnackbarHelper.showSnackbar(message)
                        }
                    }
                }
            }
            if (!kmaConfigured) {
                smallSeparatorItem()
                item(key = "kma_api_key_hint") {
                    Material3ExpressiveCardListItem(
                        surface = MaterialTheme.colorScheme.secondaryContainer,
                        onSurface = MaterialTheme.colorScheme.onSecondaryContainer,
                        isFirst = false,
                        isLast = false,
                        modifier = Modifier.padding(horizontal = dimensionResource(R.dimen.small_margin))
                    ) {
                        Text(
                            text = stringResource(R.string.settings_weather_source_kma_api_key_needed_summary),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(dimensionResource(R.dimen.normal_margin))
                        )
                    }
                }
            }
            item(key = "footer_kma") {
                SectionFooter()
            }

            // 2) 기본 소스: 자동 / 기상청
            largeSeparatorItem()
            sectionHeaderItem(R.string.settings_weather_sources_section_general)
            listPreferenceItem(R.string.settings_weather_sources_default_source) { id ->
                val defaultWeatherSource = SettingsManager.getInstance(context).defaultForecastSource
                val visibleSources = worldwideSources.filter { source ->
                    showAllSources || source.id == KoreaSources.KMA_ID
                }
                val missingSelectedSource = defaultWeatherSource != "auto" &&
                    visibleSources.none { it.id == defaultWeatherSource }

                SourceView(
                    title = stringResource(id),
                    selectedKey = defaultWeatherSource,
                    sourceList = buildList {
                        add(Triple("auto", stringResource(R.string.settings_automatic), true))
                        visibleSources.forEach { source ->
                            add(
                                Triple(
                                    source.id,
                                    sourceLabel(context, source),
                                    isSelectable(source) &&
                                        (source.id != KoreaSources.KMA_ID || kmaConfigured)
                                )
                            )
                        }
                        if (missingSelectedSource) {
                            // 숨김 목록에 있는 예전 선택값은 그대로 보여 준다
                            add(
                                Triple(
                                    defaultWeatherSource,
                                    worldwideSources.firstOrNull { it.id == defaultWeatherSource }
                                        ?.getName(context)
                                        ?: defaultWeatherSource,
                                    true
                                )
                            )
                        }
                    }.toImmutableList(),
                    card = true,
                    isFirst = true,
                    isLast = true
                ) { defaultSource ->
                    SettingsManager.getInstance(context).defaultForecastSource = defaultSource
                }
            }
            sectionFooterItem(R.string.settings_weather_sources_section_general)

            // 3) 다른 나라·기타 소스는 접어 둔다
            largeSeparatorItem()
            clickablePreferenceItem(R.string.settings_weather_sources_show_all) { id ->
                val summaryText = if (showAllSources) {
                    stringResource(R.string.settings_weather_sources_show_all_on)
                } else {
                    stringResource(R.string.settings_weather_sources_show_all_off)
                }
                PreferenceViewWithCard(
                    title = stringResource(id),
                    summary = summaryText,
                    iconId = R.drawable.ic_settings,
                    isFirst = true,
                    isLast = true
                ) {
                    showAllSources = !showAllSources
                }
            }

            if (showAllSources) {
                otherConfigurableSources.forEach { preferenceSource ->
                    largeSeparatorItem()
                    item(key = "header_${preferenceSource.id}") {
                        SectionHeader(title = preferenceSource.name)
                    }
                    sourcePreferenceItems(context, preferenceSource)
                    item(key = "footer_${preferenceSource.id}") {
                        SectionFooter()
                    }
                }
            }

            bottomInsetItem()
        }
    }
}

/**
 * 한 소스의 설정 항목들을 카드로 그린다.
 *
 * LazyColumn 키는 소스 id와 항목 순서로 만든다. (여러 소스가 'API 키' 같은
 * 같은 제목 문자열을 함께 쓰기 때문에 제목만으로 키를 만들면 충돌한다)
 */
private fun LazyListScope.sourcePreferenceItems(
    context: Context,
    source: ConfigurableSource,
) {
    val preferences = source.getPreferences(context)
    preferences.forEachIndexed { index, preference ->
        val isFirst = index == 0
        val isLast = index == preferences.lastIndex
        val itemKey = "pref_${source.id}_$index"
        when (preference) {
            is ListPreference -> {
                item(key = itemKey) {
                    ListPreferenceView(
                        titleId = preference.titleId,
                        selectedKey = preference.selectedKey,
                        valueArrayId = preference.valueArrayId,
                        nameArrayId = preference.nameArrayId,
                        card = true,
                        isFirst = isFirst,
                        isLast = isLast,
                        onValueChanged = preference.onValueChanged
                    )
                }
            }

            is EditTextPreference -> {
                item(key = itemKey) {
                    EditTextPreferenceViewWithCard(
                        titleId = preference.titleId,
                        summary = preference.summary,
                        content = preference.content,
                        placeholder = preference.placeholder,
                        regex = preference.regex,
                        regexError = preference.regexError,
                        keyboardType = preference.keyboardType,
                        isFirst = isFirst,
                        isLast = isLast,
                        onValueChanged = { value ->
                            preference.onValueChanged(value)
                            // 키를 넣으면 메인 화면이 새 설정으로 다시 읽도록 알린다
                            EventBus.instance
                                .with(SettingsChangedMessage::class.java)
                                .postValue(SettingsChangedMessage())
                        }
                    )
                }
            }
        }
        if (!isLast) {
            smallSeparatorItem()
        }
    }
}

@Composable
private fun sourceLabel(context: Context, source: FeatureSource): String {
    val name = source.getName(context)
    return when {
        source.id == KoreaSources.KMA_ID && source is ConfigurableSource && !source.isConfigured ->
            stringResource(R.string.settings_weather_source_kma_api_key_needed, name)

        source is ConfigurableSource && !source.isConfigured ->
            stringResource(R.string.settings_weather_source_not_configured, name)

        else -> name
    }
}

private fun isSelectable(source: FeatureSource): Boolean {
    return source !is RemovedSource &&
        (source !is ConfigurableSource || source.isConfigured) &&
        (BuildConfig.FLAVOR != "freenet" || source !is NonFreeNetSource)
}
