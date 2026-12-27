package com.mikhailspeaks.masjidly.features.compare

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import com.mikhailspeaks.masjidly.ui.glass.GlassLayer
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.domain.Mosque
import com.mikhailspeaks.masjidly.domain.MosqueSelection
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingPickerDivider
import com.mikhailspeaks.masjidly.features.onboarding.SearchableDropdownPanel
import com.mikhailspeaks.masjidly.features.settings.OnboardingMenuPickerRow
import com.mikhailspeaks.masjidly.features.settings.SettingsPickerOption
import com.mikhailspeaks.masjidly.features.settings.rememberSettingsSheetColors
import com.mikhailspeaks.masjidly.ui.haptic.hapticClickable
import com.mikhailspeaks.masjidly.ui.home.MasjidlyColors
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.theme.rememberAppTextStyle
import com.mikhailspeaks.masjidly.ui.glass.liquidGlass
import com.mikhailspeaks.masjidly.features.onboarding.PickerDropdown
import kotlinx.coroutines.launch

/** Multi-select masjid picker for Compare. Pick a country, then a city, then tick masjids in that city. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun CompareMosquePicker(
    mosques: List<Mosque>,
    homeMosqueId: String?,
    model: CompareViewModel,
    theme: ResolvedTheme,
    language: AppLanguage,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val colors = rememberSettingsSheetColors(theme)
    var search by remember { mutableStateOf("") }

    val visible = remember(mosques) { MosqueSelection.visibleMosques(mosques) }
    val home = remember(visible, homeMosqueId) { visible.firstOrNull { it.id == homeMosqueId } }
    var countryKey by remember {
        mutableStateOf(
            home?.let { MosqueSelection.countryGroupingKey(it) }
                ?: MosqueSelection.countryOptions(visible).firstOrNull()?.first.orEmpty(),
        )
    }
    var cityKey by remember {
        mutableStateOf(
            home?.cityGroupingKey
                ?: MosqueSelection.cityOptions(visible, countryKey).firstOrNull()?.first.orEmpty(),
        )
    }
    var openField by remember { mutableStateOf<String?>(null) }
    val countryOptions = remember(visible) { MosqueSelection.countryOptions(visible) }
    val cityOptions = remember(visible, countryKey) { MosqueSelection.cityOptions(visible, countryKey) }
    val query = search.trim()
    val cityMosques = MosqueSelection.mosquesInSelectedCity(visible, countryKey, cityKey)
        .filter { query.isEmpty() || it.name.contains(query, ignoreCase = true) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.background,
        dragHandle = null,
    ) {
        // The sheet is its own window, so its glass needs something here to refract.
        GlassLayer(
            modifier = Modifier.fillMaxHeight(0.85f),
            background = { Box(Modifier.matchParentSize().background(colors.background)) },
        ) {
            Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = LocaleStrings.t("compare.add", language),
                        color = colors.primaryText,
                        style = rememberAppTextStyle(17f, FontWeight.SemiBold),
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = LocaleStrings.t("compare.done", language),
                        color = colors.primaryText,
                        style = rememberAppTextStyle(16f, FontWeight.SemiBold),
                        modifier = Modifier
                            .liquidGlass(RoundedCornerShape(percent = 50), colors.primaryText.copy(alpha = 0.08f))
                            .hapticClickable {
                                scope.launch {
                                    sheetState.hide()
                                    onDismiss()
                                }
                            }
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                    )
                }
                OnboardingMenuPickerRow(
                    label = LocaleStrings.t("settings.country.picker", language),
                    displayValue = countryOptions.firstOrNull { it.first == countryKey }?.second.orEmpty(),
                    textColor = colors.primaryText,
                    onClick = { openField = if (openField == "country") null else "country" },
                )
                PickerDropdown(open = openField == "country") {
                    SearchableDropdownPanel(
                        options = countryOptions.map { SettingsPickerOption(it.first, it.second) },
                        selectedKey = countryKey,
                        theme = theme,
                        searchPlaceholder = "Search countries…",
                        onSelect = { key ->
                            countryKey = key
                            cityKey = MosqueSelection.cityOptions(visible, key).firstOrNull()?.first.orEmpty()
                            openField = null
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                OnboardingPickerDivider(colors.primaryText)
                OnboardingMenuPickerRow(
                    label = LocaleStrings.t("settings.city.picker", language),
                    displayValue = cityOptions.firstOrNull { it.first == cityKey }?.second.orEmpty(),
                    textColor = colors.primaryText,
                    onClick = { openField = if (openField == "city") null else "city" },
                )
                PickerDropdown(open = openField == "city") {
                    SearchableDropdownPanel(
                        options = cityOptions.map { SettingsPickerOption(it.first, it.second) },
                        selectedKey = cityKey,
                        theme = theme,
                        searchPlaceholder = "Search cities…",
                        onSelect = { key ->
                            cityKey = key
                            openField = null
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(top = 8.dp)
                        .liquidGlass(RoundedCornerShape(percent = 50), colors.rowBackground)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Search, contentDescription = null, tint = colors.primaryText.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                    androidx.compose.foundation.layout.Box {
                        if (search.isEmpty()) {
                            Text(
                                LocaleStrings.t("compare.search", language),
                                color = colors.primaryText.copy(alpha = 0.4f),
                                style = rememberAppTextStyle(16f),
                            )
                        }
                        BasicTextField(
                            value = search,
                            onValueChange = { search = it },
                            singleLine = true,
                            textStyle = rememberAppTextStyle(16f).copy(color = colors.primaryText),
                            cursorBrush = SolidColor(colors.primaryText),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (!model.canAddMore) {
                    Text(
                        text = LocaleStrings.t("compare.limit", language),
                        color = colors.primaryText.copy(alpha = 0.7f),
                        style = rememberAppTextStyle(13f, FontWeight.Medium),
                        modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                    )
                }
                LazyColumn(modifier = Modifier.weight(1f).padding(top = 8.dp)) {
                    items(cityMosques.size, key = { "m-${cityMosques[it].id}" }) { index ->
                        PickerRow(cityMosques[index], homeMosqueId, model, colors.primaryText)
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(
    mosque: Mosque,
    homeMosqueId: String?,
    model: CompareViewModel,
    textColor: androidx.compose.ui.graphics.Color,
) {
    val listed = model.isListed(mosque)
    val isYours = model.isYours(mosque)
    val disabled = isYours || (!listed && !model.canAddMore)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isYours) 0.6f else if (disabled) 0.4f else 1f)
            .hapticClickable(enabled = !disabled) {
                if (listed) model.remove(mosque) else model.add(mosque)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = mosque.name,
            color = textColor,
            style = rememberAppTextStyle(16f, if (mosque.id == homeMosqueId) FontWeight.SemiBold else FontWeight.Normal),
            modifier = Modifier.weight(1f),
        )
        Icon(
            if (listed) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (listed) MasjidlyColors.accent else textColor.copy(alpha = 0.4f),
            modifier = Modifier.size(22.dp),
        )
    }
}
