package com.viceren.tplayer.ui.preferences

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.AppearancePreferences
import com.viceren.tplayer.preferences.BrowserPreferences
import com.viceren.tplayer.preferences.GesturePreferences
import com.viceren.tplayer.preferences.MultiChoiceSegmentedButton
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.preferences.components.ThemePicker
import com.viceren.tplayer.ui.theme.DarkMode
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.SliderPreference
import me.zhanghai.compose.preference.SwitchPreference
import me.zhanghai.compose.preference.TextFieldPreference
import org.koin.compose.koinInject
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

@Serializable
object AppearancePreferencesScreen : Screen {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Content() {
        val preferences = koinInject<AppearancePreferences>()
        val browserPreferences = koinInject<BrowserPreferences>()
        val gesturePreferences = koinInject<GesturePreferences>()
        val backstack = LocalBackStack.current
        val systemDarkTheme = isSystemInDarkTheme()

        val darkMode by preferences.darkMode.collectAsState()
        val appTheme by preferences.appTheme.collectAsState()

        // Determine if we're in dark mode for theme preview
        val isDarkMode = when (darkMode) {
            DarkMode.Dark -> true
            DarkMode.Light -> false
            DarkMode.System -> systemDarkTheme
        }

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.pref_appearance_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = backstack::removeLastOrNull) {
                            Icon(
                                Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    },
                )
            },
        ) { padding ->
            ProvideFlatPreferenceTheme {
                LazyColumn(
                    modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(padding),
                ) {
                    item {
                        PreferenceSectionHeader(title = stringResource(id = R.string.pref_appearance_category_theme))
                    }

                    item {
                        PreferenceCard {
                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                // Dark mode selector
                                MultiChoiceSegmentedButton(
                                    choices = DarkMode.entries.map { stringResource(it.titleRes) }.toImmutableList(),
                                    selectedIndices = persistentListOf(DarkMode.entries.indexOf(darkMode)),
                                    onClick = { preferences.darkMode.set(DarkMode.entries[it]) },
                                )
                            }
                        }
                    }

                    item {
                        PreferenceSectionHeader(title = stringResource(id = R.string.pref_appearance_category_theme))
                    }

                    item {
                        PreferenceCard {
                            // AMOLED mode state - need it before theme picker
                            val amoledMode by preferences.amoledMode.collectAsState()

                            // Theme picker - Aniyomi style
                            ThemePicker(
                                currentTheme = appTheme,
                                isDarkMode = isDarkMode,
                                onThemeSelected = { preferences.appTheme.set(it) },
                                modifier = Modifier.padding(vertical = 8.dp),
                            )

                            PreferenceDivider()

                            // AMOLED mode toggle
                            SwitchPreference(
                                value = amoledMode,
                                onValueChange = { newValue ->
                                    preferences.amoledMode.set(newValue)
                                },
                                title = { Text(text = stringResource(id = R.string.pref_appearance_amoled_mode_title)) },
                                summary = {
                                    Text(
                                        text = stringResource(id = R.string.pref_appearance_amoled_mode_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                                enabled = darkMode != DarkMode.Light
                            )

                            PreferenceDivider()

                            // P2-5: Theme editor entry
                            me.zhanghai.compose.preference.Preference(
                                title = { Text(stringResource(R.string.pref_theme_editor_title)) },
                                summary = {
                                    Text(
                                        stringResource(R.string.pref_theme_editor_manage_category),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                                icon = {
                                    Icon(
                                        androidx.compose.material.icons.Icons.Outlined.Edit,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                },
                                onClick = { backstack.add(ThemeEditorScreen) },
                            )
                        }
                    }

                    item {
                        PreferenceSectionHeader(title = stringResource(R.string.pref_appearance_category_player_ui))
                    }

                    item {
                        PreferenceCard {
                            val controlsScale by preferences.playerControlsScale.collectAsState()
                            val panelAlpha by preferences.playerPanelAlpha.collectAsState()
                            val liquidGlass by preferences.liquidGlassEnabled.collectAsState()
                            val animStyle by preferences.controlsAnimStyle.collectAsState()
                            val animSpeed by preferences.animationSpeed.collectAsState()
                            val m3ePreset by preferences.m3eStylePreset.collectAsState()

                            SliderPreference(
                                value = controlsScale,
                                onValueChange = { preferences.playerControlsScale.set(it) },
                                title = { Text(stringResource(R.string.pref_player_controls_scale_title)) },
                                summary = {
                                    Text(
                                        stringResource(R.string.pref_player_controls_scale_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                                valueRange = 0.8f..1.4f,
                                sliderValue = controlsScale,
                                onSliderValueChange = { preferences.playerControlsScale.set(it) },
                            )

                            PreferenceDivider()

                            SliderPreference(
                                value = panelAlpha,
                                onValueChange = { preferences.playerPanelAlpha.set(it) },
                                title = { Text(stringResource(R.string.pref_player_panel_alpha_title)) },
                                summary = {
                                    Text(
                                        stringResource(R.string.pref_player_panel_alpha_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                                valueRange = 0.2f..1.0f,
                                sliderValue = panelAlpha,
                                onSliderValueChange = { preferences.playerPanelAlpha.set(it) },
                            )

                            PreferenceDivider()

                            SwitchPreference(
                                value = liquidGlass,
                                onValueChange = { preferences.liquidGlassEnabled.set(it) },
                                title = { Text(stringResource(R.string.pref_liquid_glass_title)) },
                                summary = {
                                    Text(
                                        stringResource(R.string.pref_liquid_glass_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                            )

                            PreferenceDivider()

                            ListPreference(
                                value = animStyle,
                                onValueChange = { preferences.controlsAnimStyle.set(it) },
                                values = AppearancePreferences.ControlsAnimStyle.entries,
                                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                                title = { Text(stringResource(R.string.pref_controls_anim_style_title)) },
                            )

                            PreferenceDivider()

                            SliderPreference(
                                value = animSpeed,
                                onValueChange = { preferences.animationSpeed.set(it) },
                                title = { Text(stringResource(R.string.pref_animation_speed_title)) },
                                summary = {
                                    Text(
                                        stringResource(R.string.pref_animation_speed_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                                valueRange = 0.5f..2.0f,
                                sliderValue = animSpeed,
                                onSliderValueChange = { preferences.animationSpeed.set(it) },
                            )

                            PreferenceDivider()

                            ListPreference(
                                value = m3ePreset,
                                onValueChange = { preferences.m3eStylePreset.set(it) },
                                values = AppearancePreferences.M3eStylePreset.entries,
                                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                                title = { Text(stringResource(R.string.pref_m3e_preset_title)) },
                                summary = {
                                    Text(
                                        stringResource(R.string.pref_m3e_preset_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                            )
                        }
                    }

                    item {
                        PreferenceSectionHeader(title = stringResource(id = R.string.pref_appearance_category_file_browser))
                    }

                    item {
                        PreferenceCard {
                            val unlimitedNameLines by preferences.unlimitedNameLines.collectAsState()
                            SwitchPreference(
                                value = unlimitedNameLines,
                                onValueChange = { preferences.unlimitedNameLines.set(it) },
                                title = {
                                    Text(
                                        text = stringResource(id = R.string.pref_appearance_unlimited_name_lines_title),
                                    )
                                },
                                summary = {
                                    Text(
                                        text = stringResource(id = R.string.pref_appearance_unlimited_name_lines_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            )

                            PreferenceDivider()

                            val showUnplayedOldVideoLabel by preferences.showUnplayedOldVideoLabel.collectAsState()
                            SwitchPreference(
                                value = showUnplayedOldVideoLabel,
                                onValueChange = { preferences.showUnplayedOldVideoLabel.set(it) },
                                title = {
                                    Text(
                                        text = stringResource(id = R.string.pref_appearance_show_unplayed_old_video_label_title),
                                    )
                                },
                                summary = {
                                    Text(
                                        text = stringResource(id = R.string.pref_appearance_show_unplayed_old_video_label_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            )

                            PreferenceDivider()

                            val unplayedOldVideoDays by preferences.unplayedOldVideoDays.collectAsState()
                            SliderPreference(
                                value = unplayedOldVideoDays.toFloat(),
                                onValueChange = { preferences.unplayedOldVideoDays.set(it.roundToInt()) },
                                title = { Text(text = stringResource(id = R.string.pref_appearance_unplayed_old_video_days_title)) },
                                valueRange = 1f..30f,
                                summary = {
                                    Text(
                                        text = pluralStringResource(
                                            R.plurals.pref_appearance_unplayed_old_video_days_summary,
                                            unplayedOldVideoDays,
                                            unplayedOldVideoDays,
                                        ),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                                onSliderValueChange = { preferences.unplayedOldVideoDays.set(it.roundToInt()) },
                                sliderValue = unplayedOldVideoDays.toFloat(),
                                enabled = showUnplayedOldVideoLabel
                            )

                            PreferenceDivider()

                            val autoScrollToLastPlayed by browserPreferences.autoScrollToLastPlayed.collectAsState()
                            SwitchPreference(
                                value = autoScrollToLastPlayed,
                                onValueChange = { browserPreferences.autoScrollToLastPlayed.set(it) },
                                title = {
                                    Text(text = stringResource(R.string.pref_appearance_auto_scroll_title))
                                },
                                summary = {
                                    Text(
                                        text = stringResource(R.string.pref_appearance_auto_scroll_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            )

                            PreferenceDivider()

                            val watchedThreshold by browserPreferences.watchedThreshold.collectAsState()
                            SliderPreference(
                                value = watchedThreshold.toFloat(),
                                onValueChange = { browserPreferences.watchedThreshold.set(it.roundToInt()) },
                                sliderValue = watchedThreshold.toFloat(),
                                onSliderValueChange = { browserPreferences.watchedThreshold.set(it.roundToInt()) },
                                title = { Text(text = stringResource(id = R.string.pref_appearance_watched_threshold_title)) },
                                valueRange = 50f..100f,
                                valueSteps = 9,
                                summary = {
                                    Text(
                                        text = stringResource(
                                            id = R.string.pref_appearance_watched_threshold_summary,
                                            watchedThreshold,
                                        ),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                },
                            )

                            PreferenceDivider()

                            val tapThumbnailToSelect by gesturePreferences.tapThumbnailToSelect.collectAsState()
                            SwitchPreference(
                                value = tapThumbnailToSelect,
                                onValueChange = { gesturePreferences.tapThumbnailToSelect.set(it) },
                                title = {
                                    Text(
                                        text = stringResource(id = R.string.pref_gesture_tap_thumbnail_to_select_title),
                                    )
                                },
                                summary = {
                                    Text(
                                        text = stringResource(id = R.string.pref_gesture_tap_thumbnail_to_select_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            )

                            PreferenceDivider()

                            val showNetworkThumbnails by preferences.showNetworkThumbnails.collectAsState()
                            SwitchPreference(
                                value = showNetworkThumbnails,
                                onValueChange = { preferences.showNetworkThumbnails.set(it) },
                                title = {
                                    Text(
                                        text = stringResource(id = R.string.pref_appearance_show_network_thumbnails_title),
                                    )
                                },
                                summary = {
                                    Text(
                                        text = stringResource(id = R.string.pref_appearance_show_network_thumbnails_summary),
                                        color = MaterialTheme.colorScheme.outline,
                                    )
                                }
                            )
                        }
                    }

                    // Navigation Section
                    item {
                        PreferenceSectionHeader(title = stringResource(R.string.pref_nav_category))
                    }

                    item {
                        val showHomeTab by browserPreferences.showHomeTab.collectAsState()
                        val defaultTab by browserPreferences.defaultTab.collectAsState()
                        val bottomNavOrder by browserPreferences.bottomNavOrder.collectAsState()
                        val bottomNavIconOnly by browserPreferences.bottomNavIconOnly.collectAsState()

                        PreferenceCard {
                            SwitchPreference(
                                value = showHomeTab,
                                onValueChange = { browserPreferences.showHomeTab.set(it) },
                                title = { Text(stringResource(R.string.pref_show_home_tab_title)) },
                                summary = {
                                  Text(
                                    stringResource(R.string.pref_show_home_tab_summary),
                                    color = MaterialTheme.colorScheme.outline,
                                  )
                                },
                            )

                            PreferenceDivider()

                            ListPreference(
                                value = defaultTab,
                                onValueChange = { browserPreferences.defaultTab.set(it) },
                                values = listOf(0, 1, 2, 3),
                                valueToText = { AnnotatedString(stringResource(
                                  when (it) {
                                    0 -> R.string.pref_default_tab_home
                                    1 -> R.string.pref_default_tab_browser
                                    2 -> R.string.pref_default_tab_search
                                    3 -> R.string.pref_default_tab_settings
                                    else -> R.string.pref_default_tab_home
                                  }
                                )) },
                                title = { Text(stringResource(R.string.pref_default_tab_title)) },
                                summary = {
                                  Text(
                                    stringResource(R.string.pref_default_tab_summary),
                                    color = MaterialTheme.colorScheme.outline,
                                  )
                                },
                            )

                            PreferenceDivider()

                            TextFieldPreference(
                                value = bottomNavOrder,
                                onValueChange = { browserPreferences.bottomNavOrder.set(it) },
                                textToValue = { it },
                                title = { Text(stringResource(R.string.pref_bottom_nav_order_title)) },
                                summary = {
                                  Text(
                                    stringResource(R.string.pref_bottom_nav_order_summary),
                                    color = MaterialTheme.colorScheme.outline,
                                  )
                                },
                                textField = { value, onValueChange, _ ->
                                  Column {
                                    Text(stringResource(R.string.tab_order_hint))
                                    TextField(
                                      value,
                                      onValueChange,
                                      modifier = Modifier.fillMaxWidth(),
                                    )
                                  }
                                },
                            )

                            PreferenceDivider()

                            SwitchPreference(
                                value = bottomNavIconOnly,
                                onValueChange = { browserPreferences.bottomNavIconOnly.set(it) },
                                title = { Text(stringResource(R.string.pref_bottom_nav_icon_only_title)) },
                                summary = {
                                  Text(
                                    stringResource(R.string.pref_bottom_nav_icon_only_summary),
                                    color = MaterialTheme.colorScheme.outline,
                                  )
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
