package com.viceren.tplayer.ui.preferences

import android.media.MediaScannerConnection
import android.os.storage.StorageVolume
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.BrowserPreferences
import com.viceren.tplayer.preferences.FoldersPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.repository.MediaFileRepository
import com.viceren.tplayer.ui.browser.components.BrowserTopBar
import com.viceren.tplayer.ui.utils.LocalBackStack
import com.viceren.tplayer.utils.media.MediaLibraryEvents
import com.viceren.tplayer.utils.storage.FolderViewScanner
import com.viceren.tplayer.utils.storage.StorageVolumeUtils
import com.viceren.tplayer.utils.storage.TreeViewScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private const val MB = 1024L * 1024L

private val DURATION_OPTIONS = listOf(0, 3, 5, 10, 30, 60, 300)
private val SIZE_OPTIONS = listOf(0L, 1L * MB, 5L * MB, 10L * MB, 50L * MB, 100L * MB, 500L * MB)

@Serializable
object FoldersPreferencesScreen : Screen {
  @Composable
  override fun Content() {
    val browserPreferences = koinInject<BrowserPreferences>()
    val foldersPreferences = koinInject<FoldersPreferences>()
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val includeHiddenFolders by browserPreferences.includeHiddenFolders.collectAsState()
    val includeNoMediaFolders by browserPreferences.includeNoMediaFolders.collectAsState()
    val scanMinDurationSeconds by browserPreferences.scanMinDurationSeconds.collectAsState()
    val scanMinSizeBytes by browserPreferences.scanMinSizeBytes.collectAsState()
    val useWhitelist by browserPreferences.useWhitelist.collectAsState()
    val blacklistedFolders by foldersPreferences.blacklistedFolders.collectAsState()
    val whitelistedFolders by foldersPreferences.whitelistedFolders.collectAsState()

    val storageVolumes = remember {
      StorageVolumeUtils.getAllStorageVolumes(context.applicationContext)
    }

    var showDurationDialog by remember { mutableStateOf(false) }
    var showSizeDialog by remember { mutableStateOf(false) }
    var showScanPathsDialog by remember { mutableStateOf(false) }

    Scaffold(
      topBar = {
        BrowserTopBar(
          title = stringResource(R.string.pref_folders_title),
          isInSelectionMode = false,
          selectedCount = 0,
          totalCount = 0,
          onCancelSelection = { },
          onBackClick = backstack::removeLastOrNull,
        )
      },
    ) { padding ->
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .padding(padding),
        contentPadding = PaddingValues(bottom = 32.dp),
      ) {
        item { NeoSectionHeader(stringResource(R.string.pref_folders_section_content)) }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Folder,
            title = stringResource(R.string.pref_folders_include_nomedia_title),
            summary = stringResource(R.string.pref_folders_include_nomedia_summary),
            onClick = {
              browserPreferences.includeNoMediaFolders.set(!includeNoMediaFolders)
              MediaLibraryEvents.notifyChanged()
            },
            trailing = {
              Switch(
                checked = includeNoMediaFolders,
                onCheckedChange = {
                  browserPreferences.includeNoMediaFolders.set(it)
                  MediaLibraryEvents.notifyChanged()
                },
              )
            },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Visibility,
            title = stringResource(R.string.pref_folders_include_hidden_title),
            summary = stringResource(R.string.pref_folders_include_hidden_summary),
            onClick = {
              browserPreferences.includeHiddenFolders.set(!includeHiddenFolders)
              MediaLibraryEvents.notifyChanged()
            },
            trailing = {
              Switch(
                checked = includeHiddenFolders,
                onCheckedChange = {
                  browserPreferences.includeHiddenFolders.set(it)
                  MediaLibraryEvents.notifyChanged()
                },
              )
            },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Timer,
            title = stringResource(R.string.pref_folders_filter_duration_title),
            summary = stringResource(R.string.pref_folders_filter_duration_summary) +
              " · " + durationLabel(context, scanMinDurationSeconds),
            onClick = { showDurationDialog = true },
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.FilterList,
            title = stringResource(R.string.pref_folders_filter_size_title),
            summary = stringResource(R.string.pref_folders_filter_size_summary) +
              " · " + sizeLabel(context, scanMinSizeBytes),
            onClick = { showSizeDialog = true },
          )
        }

        item { NeoSectionHeader(stringResource(R.string.pref_folders_section_rules)) }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.VisibilityOff,
            title = stringResource(R.string.pref_folders_blacklist),
            summary = if (blacklistedFolders.isEmpty()) {
              stringResource(R.string.pref_folders_blacklist_empty)
            } else {
              stringResource(R.string.pref_folders_blacklist_count, blacklistedFolders.size)
            },
            onClick = { backstack.add(FoldersBlacklistScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Folder,
            title = stringResource(R.string.pref_folders_whitelist),
            summary = if (!useWhitelist) {
              stringResource(R.string.pref_folders_whitelist_disabled)
            } else {
              stringResource(R.string.pref_folders_whitelist_enabled, whitelistedFolders.size)
            },
            onClick = { backstack.add(FoldersWhitelistScreen) },
            showChevron = true,
          )
        }

        item { NeoSettingDivider() }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.CreateNewFolder,
            title = stringResource(R.string.pref_folders_scan_paths_title),
            summary = stringResource(R.string.pref_folders_scan_paths_summary, storageVolumes.size),
            onClick = { showScanPathsDialog = true },
            showChevron = true,
          )
        }

        item { NeoSectionHeader(stringResource(R.string.pref_folders_section_maintenance)) }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.Refresh,
            title = stringResource(R.string.pref_folders_rescan_title),
            summary = null,
            onClick = {
              MediaFileRepository.clearCache()
              FolderViewScanner.clearCache()
              TreeViewScanner.clearCache()
              coroutineScope.launch(Dispatchers.IO) {
                val paths = StorageVolumeUtils.getAllStorageVolumes(context.applicationContext)
                  .mapNotNull { StorageVolumeUtils.getVolumePath(it) }
                  .toTypedArray()
                MediaScannerConnection.scanFile(context, paths, null, null)
                MediaLibraryEvents.notifyChanged()
              }
              Toast.makeText(
                context,
                context.getString(R.string.pref_folders_rescan_started),
                Toast.LENGTH_SHORT,
              ).show()
            },
            showChevron = true,
          )
        }
      }
    }

    if (showDurationDialog) {
      NeoChoiceDialog(
        title = stringResource(R.string.pref_folders_filter_duration_title),
        options = durationOptions(context, scanMinDurationSeconds),
        selectedValue = scanMinDurationSeconds.toLong(),
        onSelect = {
          browserPreferences.scanMinDurationSeconds.set(it.toInt())
          MediaLibraryEvents.notifyChanged()
          showDurationDialog = false
        },
        onDismiss = { showDurationDialog = false },
      )
    }

    if (showSizeDialog) {
      NeoChoiceDialog(
        title = stringResource(R.string.pref_folders_filter_size_title),
        options = sizeOptions(context, scanMinSizeBytes),
        selectedValue = scanMinSizeBytes,
        onSelect = {
          browserPreferences.scanMinSizeBytes.set(it)
          MediaLibraryEvents.notifyChanged()
          showSizeDialog = false
        },
        onDismiss = { showSizeDialog = false },
      )
    }

    if (showScanPathsDialog) {
      ScanPathsDialog(
        volumes = storageVolumes,
        onDismiss = { showScanPathsDialog = false },
      )
    }
  }
}

private fun durationLabel(context: android.content.Context, seconds: Int): String = when {
  seconds <= 0 -> context.getString(R.string.pref_folders_unlimited)
  seconds >= 60 && seconds % 60 == 0 ->
    context.getString(R.string.pref_folders_minutes, seconds / 60)
  else -> context.getString(R.string.pref_folders_seconds, seconds)
}

private fun sizeLabel(context: android.content.Context, bytes: Long): String = when {
  bytes <= 0L -> context.getString(R.string.pref_folders_unlimited)
  bytes >= MB && bytes % MB == 0L -> "${bytes / MB} MB"
  bytes >= 1024L -> "${bytes / 1024L} KB"
  else -> "$bytes B"
}

private fun durationOptions(context: android.content.Context, current: Int): List<Pair<String, Long>> {
  val values = DURATION_OPTIONS.toMutableList().apply {
    if (current !in this) add(current)
  }
  return values.sorted().map { seconds -> durationLabel(context, seconds) to seconds.toLong() }
}

private fun sizeOptions(context: android.content.Context, current: Long): List<Pair<String, Long>> {
  val values = SIZE_OPTIONS.toMutableList().apply {
    if (current !in this) add(current)
  }
  return values.sorted().map { bytes -> sizeLabel(context, bytes) to bytes }
}

@Composable
internal fun NeoSectionHeader(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.Bold,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 8.dp),
  )
}

@Composable
internal fun NeoSettingDivider() {
  HorizontalDivider(
    modifier = Modifier.padding(start = 68.dp, end = 20.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
  )
}

@Composable
internal fun NeoSettingRow(
  icon: ImageVector,
  title: String,
  summary: String?,
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  trailing: (@Composable () -> Unit)? = null,
  showChevron: Boolean = false,
) {
  val clickModifier = onClick?.let { Modifier.clickable(onClick = it) } ?: Modifier

  Row(
    modifier = modifier
      .fillMaxWidth()
      .then(clickModifier)
      .padding(horizontal = 20.dp, vertical = 14.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      modifier = Modifier.size(24.dp),
      tint = MaterialTheme.colorScheme.secondary,
    )
    Spacer(modifier = Modifier.width(24.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (summary != null) {
        Text(
          text = summary,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 2.dp),
        )
      }
    }
    trailing?.let { content ->
      Spacer(modifier = Modifier.width(12.dp))
      content()
    }
    if (showChevron) {
      Spacer(modifier = Modifier.width(4.dp))
      Icon(
        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
        contentDescription = null,
        modifier = Modifier.size(24.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
      )
    }
  }
}

@Composable
private fun NeoChoiceDialog(
  title: String,
  options: List<Pair<String, Long>>,
  selectedValue: Long,
  onSelect: (Long) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        options.forEach { (label, value) ->
          val selected = value == selectedValue
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = { onSelect(value) },
              )
              .padding(horizontal = 4.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(selected = selected, onClick = null)
            Spacer(modifier = Modifier.width(12.dp))
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.pref_folders_done))
      }
    },
  )
}

@Composable
private fun ScanPathsDialog(
  volumes: List<StorageVolume>,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.pref_folders_scan_paths_dialog_title)) },
    text = {
      Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
        Text(
          text = stringResource(R.string.pref_folders_scan_paths_note),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.size(12.dp))
        if (volumes.isEmpty()) {
          Text(
            text = stringResource(R.string.pref_folders_no_folders),
            style = MaterialTheme.typography.bodyMedium,
          )
        } else {
          volumes.forEach { volume ->
            val path = StorageVolumeUtils.getVolumePath(volume)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = Icons.Outlined.Folder,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.secondary,
              )
              Spacer(modifier = Modifier.width(16.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = volume.getDescription(context),
                  style = MaterialTheme.typography.bodyMedium,
                )
                if (path != null) {
                  Text(
                    text = path,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(stringResource(R.string.pref_folders_done))
      }
    },
  )
}
