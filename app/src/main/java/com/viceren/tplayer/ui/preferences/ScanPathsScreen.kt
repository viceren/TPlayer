package com.viceren.tplayer.ui.preferences

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.FoldersPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.repository.MediaFileRepository
import com.viceren.tplayer.ui.browser.components.BrowserTopBar
import com.viceren.tplayer.ui.utils.LocalBackStack
import com.viceren.tplayer.utils.media.MediaLibraryEvents
import com.viceren.tplayer.utils.storage.SafPathUtils
import com.viceren.tplayer.utils.storage.StorageVolumeUtils
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
object ScanPathsScreen : Screen {
  @Composable
  override fun Content() {
    val foldersPreferences = koinInject<FoldersPreferences>()
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    // #43 lint 清零：Toast 文案改走 applicationContext.getString
    val appContext = context.applicationContext

    val scanPaths by foldersPreferences.scanPaths.collectAsState()
    val customPaths = remember(scanPaths) { scanPaths.sorted() }
    val storageVolumes = remember {
      StorageVolumeUtils.getAllStorageVolumes(context.applicationContext)
    }

    val addPathLauncher = rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult

      val path = SafPathUtils.treeUriToPath(uri)
      when {
        path == null -> Toast.makeText(
          context,
          appContext.getString(R.string.pref_folders_scan_paths_resolve_failed),
          Toast.LENGTH_LONG,
        ).show()

        path in scanPaths -> Toast.makeText(
          context,
          appContext.getString(R.string.pref_folders_scan_paths_exists),
          Toast.LENGTH_SHORT,
        ).show()

        else -> {
          try {
            context.contentResolver.takePersistableUriPermission(
              uri,
              Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
          } catch (_: SecurityException) {
            // Persisting is best-effort; the resolved filesystem path is what we scan
          }
          foldersPreferences.scanPaths.set(scanPaths + path)
          MediaFileRepository.clearCache()
          MediaLibraryEvents.notifyChanged()
          Toast.makeText(
            context,
            appContext.getString(R.string.pref_folders_scan_paths_added, path),
            Toast.LENGTH_SHORT,
          ).show()
        }
      }
    }

    val removePath: (String) -> Unit = { path ->
      foldersPreferences.scanPaths.set(scanPaths - path)
      MediaFileRepository.clearCache()
      MediaLibraryEvents.notifyChanged()
    }

    Scaffold(
      topBar = {
        BrowserTopBar(
          title = stringResource(R.string.pref_folders_scan_paths_title),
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
        item { NeoSectionHeader(stringResource(R.string.pref_folders_scan_paths_section_system)) }

        storageVolumes.forEach { volume ->
          val path = StorageVolumeUtils.getVolumePath(volume)
          item {
            NeoSettingRow(
              icon = Icons.Outlined.Storage,
              title = volume.getDescription(context),
              summary = path ?: stringResource(R.string.pref_folders_scan_paths_unavailable),
            )
          }
          item { NeoSettingDivider() }
        }

        item { NeoSectionHeader(stringResource(R.string.pref_folders_scan_paths_section_custom)) }

        if (customPaths.isEmpty()) {
          item {
            Text(
              text = stringResource(R.string.pref_folders_scan_paths_empty),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
          }
        } else {
          customPaths.forEach { path ->
            item {
              NeoSettingRow(
                icon = Icons.Outlined.Folder,
                title = path.substringAfterLast('/').ifBlank { path },
                summary = path,
                trailing = {
                  IconButton(onClick = { removePath(path) }) {
                    Icon(
                      imageVector = Icons.Filled.RemoveCircle,
                      contentDescription = stringResource(R.string.delete),
                      tint = MaterialTheme.colorScheme.error,
                    )
                  }
                },
              )
            }
            item { NeoSettingDivider() }
          }
        }

        item {
          NeoSettingRow(
            icon = Icons.Outlined.CreateNewFolder,
            title = stringResource(R.string.pref_folders_add_scan_path),
            summary = stringResource(R.string.pref_folders_add_scan_path_summary),
            onClick = { addPathLauncher.launch(null) },
            showChevron = true,
          )
        }
      }
    }
  }
}
