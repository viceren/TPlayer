package com.viceren.tplayer.ui.preferences

import android.app.Application
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.domain.media.model.VideoFolder
import com.viceren.tplayer.preferences.BrowserPreferences
import com.viceren.tplayer.preferences.FoldersPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.browser.components.BrowserTopBar
import com.viceren.tplayer.ui.browser.states.EmptyState
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

@Serializable
object FoldersWhitelistScreen : Screen {
  @Composable
  override fun Content() {
    val foldersPreferences = koinInject<FoldersPreferences>()
    val browserPreferences = koinInject<BrowserPreferences>()
    val backstack = LocalBackStack.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val useWhitelist by browserPreferences.useWhitelist.collectAsState()
    val whitelistedFolders by foldersPreferences.whitelistedFolders.collectAsState()

    var availableFolders by remember { mutableStateOf<List<VideoFolder>>(emptyList()) }
    var showAddDialog by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    val whitelistedFoldersList = remember(whitelistedFolders) { whitelistedFolders.toList() }

    Scaffold(
      topBar = {
        BrowserTopBar(
          title = stringResource(R.string.pref_folders_whitelist),
          isInSelectionMode = false,
          selectedCount = 0,
          totalCount = 0,
          onCancelSelection = { },
          onBackClick = backstack::removeLastOrNull,
        )
      },
    ) { padding ->
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(padding),
      ) {
        NeoSettingRow(
          icon = Icons.Filled.Folder,
          title = stringResource(R.string.pref_folders_use_whitelist_title),
          summary = stringResource(R.string.pref_folders_use_whitelist_summary),
          onClick = { browserPreferences.useWhitelist.set(!useWhitelist) },
          trailing = {
            Switch(
              checked = useWhitelist,
              onCheckedChange = { browserPreferences.useWhitelist.set(it) },
            )
          },
        )

        NeoSettingDivider()

        if (whitelistedFolders.isEmpty()) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f),
          ) {
            EmptyState(
              icon = Icons.Filled.FolderOff,
              title = stringResource(R.string.pref_folders_whitelist_empty_title),
              message = stringResource(R.string.pref_folders_whitelist_empty_message),
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier
              .weight(1f)
              .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(whitelistedFoldersList) { folderPath ->
              RuleFolderItem(
                folderPath = folderPath,
                isSelected = false,
                isInSelectionMode = false,
                onRemove = {
                  val updated = whitelistedFolders.toMutableSet().apply { remove(folderPath) }
                  foldersPreferences.whitelistedFolders.set(updated)
                },
                onLongClick = { },
                onClick = { },
              )
            }
          }
        }

        Card(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .clickable {
              showAddDialog = true
              isLoading = true
              coroutineScope.launch(Dispatchers.IO) {
                try {
                  availableFolders = scanAllVideoFolders(context.applicationContext as Application)
                } finally {
                  isLoading = false
                }
              }
            },
          colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
          ),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Default.Folder,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(modifier = Modifier.padding(8.dp))
            Text(
              text = stringResource(R.string.pref_folders_add_to_whitelist),
              style = MaterialTheme.typography.titleMedium,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
      }
    }

    if (showAddDialog) {
      AddFolderDialog(
        folders = availableFolders,
        excludedFolders = whitelistedFolders,
        isLoading = isLoading,
        onDismiss = { showAddDialog = false },
        onAddFolders = { folderPaths ->
          val updated = whitelistedFolders.toMutableSet().apply { addAll(folderPaths) }
          foldersPreferences.whitelistedFolders.set(updated)
        },
      )
    }
  }
}
