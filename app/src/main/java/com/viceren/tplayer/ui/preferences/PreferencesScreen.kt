package com.viceren.tplayer.ui.preferences

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewQuilt
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Gesture
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.browser.components.BrowserTopBar
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.serialization.Serializable

@Serializable
object PreferencesScreen : Screen {
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current

    Scaffold(
      topBar = {
        BrowserTopBar(
          title = stringResource(R.string.pref_preferences),
          isInSelectionMode = false,
          selectedCount = 0,
          totalCount = 0,
          onCancelSelection = { },
          onBackClick = backstack::removeLastOrNull,
          onSearchClick = { backstack.add(SettingsSearchScreen) },
        )
      },
    ) { padding ->
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .padding(padding),
        contentPadding = PaddingValues(bottom = 32.dp),
      ) {
        item { NeoSectionHeader("界面与外观") }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Palette,
            title = stringResource(R.string.pref_appearance_title),
            summary = stringResource(R.string.pref_appearance_summary),
            onClick = { backstack.add(AppearancePreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.AutoMirrored.Outlined.ViewQuilt,
            title = stringResource(R.string.pref_layout_title),
            summary = stringResource(R.string.pref_layout_summary),
            onClick = { backstack.add(PlayerControlsPreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSectionHeader("播放与控制") }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.PlayCircle,
            title = stringResource(R.string.pref_player),
            summary = stringResource(R.string.pref_player_summary),
            onClick = { backstack.add(PlayerPreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Gesture,
            title = stringResource(R.string.pref_gesture),
            summary = stringResource(R.string.pref_gesture_summary),
            onClick = { backstack.add(GesturePreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSectionHeader("媒体与文件") }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Folder,
            title = stringResource(R.string.pref_folders_title),
            summary = stringResource(R.string.pref_folders_summary),
            onClick = { backstack.add(FoldersPreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Memory,
            title = stringResource(R.string.pref_decoder),
            summary = stringResource(R.string.pref_decoder_summary),
            onClick = { backstack.add(DecoderPreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Subtitles,
            title = stringResource(R.string.pref_subtitles),
            summary = stringResource(R.string.pref_subtitles_summary),
            onClick = { backstack.add(SubtitlesPreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Audiotrack,
            title = stringResource(R.string.pref_audio),
            summary = stringResource(R.string.pref_audio_summary),
            onClick = { backstack.add(AudioPreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSectionHeader("高级与关于") }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Code,
            title = stringResource(R.string.pref_advanced),
            summary = stringResource(R.string.pref_advanced_summary),
            onClick = { backstack.add(AdvancedPreferencesScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Info,
            title = stringResource(R.string.pref_about_title),
            summary = stringResource(R.string.pref_about_summary),
            onClick = { backstack.add(AboutScreen) },
            showChevron = true,
          )
        }
      }
    }
  }
}
