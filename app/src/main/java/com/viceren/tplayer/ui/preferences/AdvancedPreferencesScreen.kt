package com.viceren.tplayer.ui.preferences

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import com.viceren.tplayer.utils.media.OpenDocumentTreeContract
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.util.fastJoinToString
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.viceren.tplayer.R
import com.viceren.tplayer.database.MpvExDatabase
import com.viceren.tplayer.domain.thumbnail.ThumbnailRepository
import com.viceren.tplayer.preferences.AdvancedPreferences
import com.viceren.tplayer.preferences.SettingsManager
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.presentation.components.ConfirmDialog
import com.viceren.tplayer.presentation.crash.CrashActivity
import com.viceren.tplayer.ui.utils.LocalBackStack
import com.viceren.tplayer.utils.history.RecentlyPlayedOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.Preference
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.SliderPreference
import me.zhanghai.compose.preference.SwitchPreference
import me.zhanghai.compose.preference.TextFieldPreference
import me.zhanghai.compose.preference.TwoTargetIconButtonPreference
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.TextField
import org.koin.compose.koinInject
import java.io.File
import kotlin.io.path.deleteIfExists
import kotlin.io.path.outputStream
import kotlin.io.path.readLines

@Serializable
object AdvancedPreferencesScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    // 回调（协程 / withContext / onClick）中的 Toast 文案：在组合期求值后捕获，
    // 避免 LocalContext 读取随配置变化失效，同时消除 LocalContextGetResourceValueCall
    // lint 错误。带动态参数的格式串无法在组合期求值，改用 applicationContext 读取
    // （Toast 与剪贴板标签对配置变化不敏感）。
    val appContext = context.applicationContext
    val msgDirectoryReady = stringResource(R.string.mpv_directory_ready)
    val msgBackupCreated = stringResource(R.string.backup_created)
    val msgClearedHistory = stringResource(R.string.pref_advanced_cleared_playback_history)
    val msgClearedMpvConf = stringResource(R.string.mpv_conf_cache_cleared)
    val msgClearedThumbs = stringResource(R.string.thumbnail_cache_cleared)
    val msgClearedFonts = stringResource(R.string.pref_advanced_cleared_fonts_cache)
    val msgAllCachesCleared = stringResource(R.string.all_caches_cleared)
    val msgLogSaved = stringResource(R.string.log_saved)
    val backStack = LocalBackStack.current
    val preferences = koinInject<AdvancedPreferences>()
    val settingsManager = koinInject<SettingsManager>()
    val thumbnailRepository = koinInject<ThumbnailRepository>()
    val mpvexDatabase = koinInject<MpvExDatabase>()
    val scope = rememberCoroutineScope()
    var showImportDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var importStats by remember { mutableStateOf<SettingsManager.ImportStats?>(null) }
    var exportStats by remember { mutableStateOf<SettingsManager.ExportStats?>(null) }

    // Export settings launcher
    val exportLauncher =
      rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/xml"),
      ) { uri ->
        uri?.let {
          scope.launch {
            settingsManager.exportSettings(it).fold(
              onSuccess = { stats ->
                exportStats = stats
                showExportDialog = true
              },
              onFailure = { error ->
                Toast.makeText(
                  context,
                  appContext.getString(R.string.export_failed, error.message),
                  Toast.LENGTH_LONG,
                ).show()
              },
            )
          }
        }
      }

    // Import settings launcher
    val importLauncher =
      rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
      ) { uri ->
        uri?.let {
          scope.launch {
            settingsManager.importSettings(it).fold(
              onSuccess = { stats ->
                importStats = stats
                showImportDialog = true
              },
              onFailure = { error ->
                Toast.makeText(
                  context,
                  appContext.getString(R.string.import_failed, error.message),
                  Toast.LENGTH_LONG,
                ).show()
              },
            )
          }
        }
      }

    // Export results dialog
    if (showExportDialog && exportStats != null) {
      AlertDialog(
        onDismissRequest = { showExportDialog = false },
        title = { Text(stringResource(R.string.export_complete)) },
        text = {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .verticalScroll(rememberScrollState()),
          ) {
            Text(
              pluralStringResource(
                R.plurals.export_success_body,
                exportStats?.totalExported ?: 0,
                exportStats?.totalExported ?: 0,
              ),
            )
          }
        },
        confirmButton = {
          TextButton(onClick = { showExportDialog = false }) {
            Text(stringResource(R.string.ok))
          }
        },
      )
    }

    // Import results dialog
    if (showImportDialog && importStats != null) {
      AlertDialog(
        onDismissRequest = { showImportDialog = false },
        title = { Text(stringResource(R.string.import_complete)) },
        text = {
          Text(
            stringResource(
              R.string.import_success_body,
              importStats?.imported ?: 0,
              importStats?.failed ?: 0,
              importStats?.version ?: "",
            ),
          )
        },
        confirmButton = {
          TextButton(onClick = { showImportDialog = false }) {
            Text(stringResource(R.string.ok))
          }
        },
      )
    }

    Scaffold(
      topBar = {
        TopAppBar(
          title = { 
            Text(
              text = stringResource(R.string.pref_advanced),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            IconButton(onClick = backStack::removeLastOrNull) {
              Icon(
                Icons.AutoMirrored.Default.ArrowBack, 
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
              )
            }
          },
        )
      },
    ) { padding ->
      ProvideFlatPreferenceTheme {
        val locationPicker =
          rememberLauncherForActivityResult(
            OpenDocumentTreeContract(),
          ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult

            val flags = Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            preferences.mpvConfStorageUri.set(uri.toString())

            // Auto-create standard MPV folder structure
            scope.launch(Dispatchers.IO) {
              runCatching {
                val tree = DocumentFile.fromTreeUri(context, uri)
                if (tree != null && tree.exists() && tree.canWrite()) {
                  val subdirs = listOf("fonts", "script-opts", "scripts", "shaders")
                  for (name in subdirs) {
                    val existing = tree.listFiles().firstOrNull {
                      it.isDirectory && it.name?.equals(name, ignoreCase = true) == true
                    }
                    if (existing == null) {
                      tree.createDirectory(name)
                    }
                  }
                  // Create default mpv.conf if missing
                  val hasConf = tree.listFiles().any {
                    it.isFile && it.name?.equals("mpv.conf", ignoreCase = true) == true
                  }
                  if (!hasConf) {
                    tree.createFile("application/octet-stream", "mpv.conf")
                  }
                  withContext(Dispatchers.Main) {
                    Toast.makeText(context, msgDirectoryReady, Toast.LENGTH_SHORT).show()
                  }
                }
              }.onFailure { e ->
                android.util.Log.e("AdvancedPrefs", "Error creating MPV directory structure", e)
              }
            }
          }
        val mpvConfStorageLocation by preferences.mpvConfStorageUri.collectAsState()
        LazyColumn(
          modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        ) {
          // Backup & Restore Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.section_backup_restore))
          }
          item {
            PreferenceCard {
              Preference(
                title = { Text(text = stringResource(R.string.export_settings)) },
                summary = {
                  Text(
                    text = stringResource(R.string.export_settings_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
                icon = { 
                  Icon(
                    Icons.Outlined.FileUpload, 
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                  ) 
                },
                onClick = {
                  exportLauncher.launch(settingsManager.getDefaultExportFilename())
                },
              )
              
              PreferenceDivider()
              
              Preference(
                title = { Text(text = stringResource(R.string.import_settings)) },
                summary = {
                  Text(
                    text = stringResource(R.string.import_settings_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
                icon = { 
                  Icon(
                    Icons.Outlined.FileDownload, 
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                  ) 
                },
                onClick = {
                  importLauncher.launch(arrayOf("text/xml", "application/xml", "*/*"))
                },
              )
            }
          }

          // P2-6: Backup contents selection
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_backup_contents_category))
          }

          item {
            val backupPrefs = koinInject<com.viceren.tplayer.preferences.BackupPreferences>()
            val includePreferences by backupPrefs.includePreferences.collectAsState()
            val includeNetwork by backupPrefs.includeNetworkConnections.collectAsState()
            val includeTheme by backupPrefs.includeTheme.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = includePreferences,
                onValueChange = { backupPrefs.includePreferences.set(it) },
                title = { Text(stringResource(R.string.pref_backup_include_preferences_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_backup_include_preferences_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = includeNetwork,
                onValueChange = { backupPrefs.includeNetworkConnections.set(it) },
                title = { Text(stringResource(R.string.pref_backup_include_network_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_backup_include_network_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = includeTheme,
                onValueChange = { backupPrefs.includeTheme.set(it) },
                title = { Text(stringResource(R.string.pref_backup_include_theme_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_backup_include_theme_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }
          }

          // P2-6: Automatic backup
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_auto_backup_category))
          }

          item {
            val backupPrefs = koinInject<com.viceren.tplayer.preferences.BackupPreferences>()
            val autoBackupEnabled by backupPrefs.autoBackupEnabled.collectAsState()
            val backupFolder by backupPrefs.autoBackupFolderUri.collectAsState()
            val interval by backupPrefs.autoBackupInterval.collectAsState()
            val keepCount by backupPrefs.autoBackupKeepCount.collectAsState()

            val folderPicker =
              rememberLauncherForActivityResult(OpenDocumentTreeContract()) { uri ->
                uri ?: return@rememberLauncherForActivityResult
                val flags =
                  Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
                backupPrefs.autoBackupFolderUri.set(uri.toString())
              }

            PreferenceCard {
              SwitchPreference(
                value = autoBackupEnabled,
                onValueChange = { backupPrefs.autoBackupEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_auto_backup_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_backup_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              Preference(
                title = { Text(stringResource(R.string.pref_auto_backup_folder_title)) },
                summary = {
                  Text(
                    if (backupFolder.isBlank()) {
                      stringResource(R.string.pref_auto_backup_folder_summary)
                    } else {
                      getSimplifiedPathFromUri(backupFolder)
                    },
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = { folderPicker.launch(null) },
                enabled = autoBackupEnabled,
              )

              PreferenceDivider()

              me.zhanghai.compose.preference.ListPreference(
                value = interval,
                onValueChange = { backupPrefs.autoBackupInterval.set(it) },
                values = com.viceren.tplayer.preferences.BackupPreferences.AutoBackupInterval.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_auto_backup_interval_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_backup_interval_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = autoBackupEnabled,
              )

              PreferenceDivider()

              SliderPreference(
                value = keepCount.toFloat(),
                onValueChange = { backupPrefs.autoBackupKeepCount.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_auto_backup_keep_title)) },
                valueRange = 1f..20f,
                summary = {
                  Text(
                    "$keepCount",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { backupPrefs.autoBackupKeepCount.set(it.toInt()) },
                sliderValue = keepCount.toFloat(),
                enabled = autoBackupEnabled,
              )

              PreferenceDivider()

              Preference(
                title = { Text(stringResource(R.string.pref_auto_backup_now_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_backup_now_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = {
                  scope.launch {
                    settingsManager.runAutoBackup().fold(
                      onSuccess = {
                        Toast.makeText(context, msgBackupCreated, Toast.LENGTH_SHORT).show()
                      },
                      onFailure = {
                        Toast.makeText(context, appContext.getString(R.string.backup_failed, it.message), Toast.LENGTH_LONG).show()
                      },
                    )
                  }
                },
                enabled = backupFolder.isNotBlank(),
              )
            }
          }

          // MPV Configuration Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.section_mpv_config))
          }
          
          item {
            PreferenceCard {
              var mpvConf by remember { mutableStateOf(preferences.mpvConf.get()) }
              var inputConf by remember { mutableStateOf(preferences.inputConf.get()) }
              
              // Load config files when storage location changes
              LaunchedEffect(mpvConfStorageLocation) {
                if (mpvConfStorageLocation.isBlank()) return@LaunchedEffect
                withContext(Dispatchers.IO) {
                  val tempFile = kotlin.io.path.createTempFile()
                  runCatching {
                    val tree =
                      DocumentFile.fromTreeUri(
                        context,
                        mpvConfStorageLocation.toUri(),
                      )
                    val mpvConfFile = tree?.findFile("mpv.conf")
                    if (mpvConfFile != null && mpvConfFile.exists()) {
                      context.contentResolver
                        .openInputStream(
                          mpvConfFile.uri,
                        )?.copyTo(tempFile.outputStream())
                      val content = tempFile.readLines().fastJoinToString("\n")
                      preferences.mpvConf.set(content)
                      File(context.filesDir, "mpv.conf").writeText(content)
                      withContext(Dispatchers.Main) {
                        mpvConf = content
                      }
                    }
                  }
                  tempFile.deleteIfExists()
                }
              }
              
              // Load input.conf when storage location changes
              LaunchedEffect(mpvConfStorageLocation) {
                if (mpvConfStorageLocation.isBlank()) return@LaunchedEffect
                withContext(Dispatchers.IO) {
                  val tempFile = kotlin.io.path.createTempFile()
                  runCatching {
                    val tree =
                      DocumentFile.fromTreeUri(
                        context,
                        mpvConfStorageLocation.toUri(),
                      )
                    val inputConfFile = tree?.findFile("input.conf")
                    if (inputConfFile != null && inputConfFile.exists()) {
                      context.contentResolver
                        .openInputStream(
                          inputConfFile.uri,
                        )?.copyTo(tempFile.outputStream())
                      val content = tempFile.readLines().fastJoinToString("\n")
                      preferences.inputConf.set(content)
                      File(context.filesDir, "input.conf").writeText(content)
                      withContext(Dispatchers.Main) {
                        inputConf = content
                      }
                    }
                  }
                  tempFile.deleteIfExists()
                }
              }
              
              TwoTargetIconButtonPreference(
                title = { Text(stringResource(R.string.pref_advanced_mpv_conf_storage_location)) },
                summary = {
                  if (mpvConfStorageLocation.isNotBlank()) {
                    Text(
                      getSimplifiedPathFromUri(mpvConfStorageLocation),
                      color = MaterialTheme.colorScheme.outline,
                    )
                  }
                },
                onClick = { locationPicker.launch(null) },
                iconButtonIcon = { 
                  Icon(
                    Icons.Default.Clear, 
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                  ) 
                },
                onIconButtonClick = { preferences.mpvConfStorageUri.delete() },
                iconButtonEnabled = mpvConfStorageLocation.isNotBlank(),
              )
              
              PreferenceDivider()
              
              Preference(
                title = { Text(stringResource(R.string.pref_advanced_mpv_conf)) },
                summary = {
                  val firstLine = mpvConf.lines().firstOrNull()
                  if (firstLine != null && firstLine.isNotBlank()) {
                    Text(
                      firstLine,
                      color = MaterialTheme.colorScheme.outline,
                    )
                  } else {
                    Text(
                      stringResource(R.string.tap_to_edit_config),
                      color = MaterialTheme.colorScheme.outline,
                    )
                  }
                },
                onClick = {
                  backStack.add(ConfigEditorScreen(ConfigEditorScreen.ConfigType.MPV_CONF))
                },
              )
              
              PreferenceDivider()
              
              Preference(
                title = { Text(stringResource(R.string.pref_advanced_input_conf)) },
                summary = {
                  val firstLine = inputConf.lines().firstOrNull()
                  if (firstLine != null && firstLine.isNotBlank()) {
                    Text(
                      firstLine,
                      color = MaterialTheme.colorScheme.outline,
                    )
                  } else {
                    Text(
                      stringResource(R.string.tap_to_edit_config),
                      color = MaterialTheme.colorScheme.outline,
                    )
                  }
                },
                onClick = {
                  backStack.add(ConfigEditorScreen(ConfigEditorScreen.ConfigType.INPUT_CONF))
                },
              )
            }
          }
          
          // Scripts Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_plugins_category))
          }

          item {
            val pluginsEnabled by preferences.pluginsEnabled.collectAsState()
            val enableBundledScripts by preferences.enableBundledScripts.collectAsState()
            val scriptSearchDirs by preferences.scriptSearchDirs.collectAsState()
            val scriptOpts by preferences.scriptOpts.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = pluginsEnabled,
                onValueChange = { preferences.pluginsEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_plugins_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_plugins_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = enableBundledScripts,
                onValueChange = { preferences.enableBundledScripts.set(it) },
                title = { Text(stringResource(R.string.pref_enable_bundled_scripts_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_enable_bundled_scripts_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = pluginsEnabled,
              )

              PreferenceDivider()

              TextFieldPreference(
                value = scriptSearchDirs,
                onValueChange = { preferences.scriptSearchDirs.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_script_search_dirs_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_script_search_dirs_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                  )
                },
                enabled = pluginsEnabled,
              )

              PreferenceDivider()

              TextFieldPreference(
                value = scriptOpts,
                onValueChange = { preferences.scriptOpts.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_script_opts_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_script_opts_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                  )
                },
                enabled = pluginsEnabled,
              )

              PreferenceDivider()

              Preference(
                title = {
                  Text(
                    stringResource(R.string.pref_plugins_apply_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = false,
              )
            }
          }

          // History Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.section_history))
          }
          
          item {
            PreferenceCard {
              var isConfirmDialogShown by remember { mutableStateOf(false) }
              val mpvexDatabase = koinInject<MpvExDatabase>()
              val enableRecentlyPlayed by preferences.enableRecentlyPlayed.collectAsState()
              
              SwitchPreference(
                value = enableRecentlyPlayed,
                onValueChange = preferences.enableRecentlyPlayed::set,
                title = { Text(stringResource(R.string.pref_advanced_enable_recently_played_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_advanced_enable_recently_played_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
              )
              
              PreferenceDivider()
              
              Preference(
                title = { Text(stringResource(R.string.pref_advanced_clear_playback_history)) },
                onClick = { isConfirmDialogShown = true },
              )
              
              if (isConfirmDialogShown) {
                ConfirmDialog(
                  stringResource(R.string.pref_advanced_clear_playback_history_confirm_title),
                  stringResource(R.string.pref_advanced_clear_playback_history_confirm_subtitle),
                  onConfirm = {
                    scope.launch(Dispatchers.IO) {
                      runCatching {
                        mpvexDatabase.videoDataDao().clearAllPlaybackStates()
                        RecentlyPlayedOps.clearAll()
                      }.onSuccess {
                        withContext(Dispatchers.Main) {
                          isConfirmDialogShown = false
                          Toast
                            .makeText(
                              context,
                              msgClearedHistory,
                              Toast.LENGTH_SHORT,
                            ).show()
                        }
                      }.onFailure { error ->
                        withContext(Dispatchers.Main) {
                          isConfirmDialogShown = false
                          Toast
                            .makeText(
                              context,
                              appContext.getString(R.string.clear_failed, error.message),
                              Toast.LENGTH_LONG,
                            ).show()
                        }
                      }
                    }
                  },
                  onCancel = { isConfirmDialogShown = false },
                )
              }
            }
          }
          
          // Cache Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.section_cache))
          }
          
          item {
            PreferenceCard {
              var mpvConf by remember { mutableStateOf(preferences.mpvConf.get()) }
              var isClearThumbsConfirmShown by remember { mutableStateOf(false) }
              val thumbnailRepository = koinInject<ThumbnailRepository>()
              
              Preference(
                title = { Text(text = stringResource(R.string.clear_mpv_conf_cache)) },
                summary = {
                  Text(
                    text = stringResource(R.string.clear_mpv_conf_cache_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
                onClick = {
                  scope.launch(Dispatchers.IO) {
                    val mpvConfFile = File(context.filesDir, "mpv.conf")
                    mpvConfFile.delete()
                    // Clear preferences too
                    preferences.mpvConf.delete()
                    withContext(Dispatchers.Main) {
                      mpvConf = ""
                      Toast
                        .makeText(
                          context,
                          msgClearedMpvConf,
                          Toast.LENGTH_SHORT,
                        ).show()
                    }
                  }
                },
              )
              
              PreferenceDivider()

              Preference(
                title = { Text(text = stringResource(R.string.clear_thumbnail_cache)) },
                summary = {
                  Text(
                    text = stringResource(R.string.clear_thumbnail_cache_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = { isClearThumbsConfirmShown = true },
              )

              if (isClearThumbsConfirmShown) {
                ConfirmDialog(
                  title = stringResource(R.string.confirm_clear_thumbnail_cache_title),
                  subtitle = stringResource(R.string.confirm_clear_thumbnail_cache_subtitle),
                  onConfirm = {
                    scope.launch(Dispatchers.IO) {
                      runCatching {
                        thumbnailRepository.clearThumbnailCache()
                      }.onSuccess {
                        withContext(Dispatchers.Main) {
                          isClearThumbsConfirmShown = false
                          Toast.makeText(context, msgClearedThumbs, Toast.LENGTH_SHORT).show()
                        }
                      }.onFailure { error ->
                        withContext(Dispatchers.Main) {
                          isClearThumbsConfirmShown = false
                          Toast.makeText(context, appContext.getString(R.string.clear_failed, error.message), Toast.LENGTH_LONG).show()
                        }
                      }
                    }
                  },
                  onCancel = { isClearThumbsConfirmShown = false },
                )
              }
              
              PreferenceDivider()
              
              Preference(
                title = { Text(text = stringResource(id = R.string.pref_advanced_clear_fonts_cache)) },
                summary = { 
                  Text(
                    text = stringResource(R.string.remove_cached_fonts),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
                onClick = {
                  scope.launch(Dispatchers.IO) {
                    val fontsDir = File(context.filesDir.path + "/fonts")
                    if (fontsDir.exists()) {
                      fontsDir.listFiles()?.forEach { file ->
                        // Delete all font files
                        if (file.isFile &&
                          file.name
                            .lowercase()
                            .matches(".*\\.[ot]tf$".toRegex())
                        ) {
                          file.delete()
                        }
                      }
                    }
                    withContext(Dispatchers.Main) {
                      Toast
                        .makeText(
                          context,
                          msgClearedFonts,
                          Toast.LENGTH_SHORT,
                        ).show()
                    }
                  }
                },
              )

              PreferenceDivider()

              // Unified Clear All Caches
              Preference(
                title = { Text(text = stringResource(R.string.clear_all_caches)) },
                summary = {
                  Text(
                    text = stringResource(R.string.clear_all_caches_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onClick = {
                  scope.launch(Dispatchers.IO) {
                    // Clear config cache
                    val mpvConfFile = File(context.filesDir, "mpv.conf")
                    mpvConfFile.delete()
                    preferences.mpvConf.delete()
                    
                    // Clear thumbnail cache
                    thumbnailRepository.clearThumbnailCache()
                    
                    // Clear font cache
                    val fontsDir = File(context.filesDir.path + "/fonts")
                    if (fontsDir.exists()) {
                      fontsDir.listFiles()?.forEach { file ->
                        if (file.isFile &&
                          file.name
                            .lowercase()
                            .matches(".*\\.[ot]tf$".toRegex())
                        ) {
                          file.delete()
                        }
                      }
                    }
                    
                    // Clear image cache
                    val imageCacheDir = File(context.cacheDir, "images")
                    if (imageCacheDir.exists()) {
                      imageCacheDir.listFiles()?.forEach { it.delete() }
                    }
                    
                    // Clear playback history
                    mpvexDatabase.videoDataDao().clearAllPlaybackStates()
                    RecentlyPlayedOps.clearAll()
                    
                    withContext(Dispatchers.Main) {
                      Toast
                        .makeText(
                          context,
                          msgAllCachesCleared,
                          Toast.LENGTH_SHORT,
                        ).show()
                    }
                  }
                },
              )
            }
          }
          
          // Private Folder Section (P1-3)
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_private_folder_category))
          }
          
          item {
            val privateFolderEnabled by preferences.privateFolderEnabled.collectAsState()
            val privateFolderPath by preferences.privateFolderPath.collectAsState()
            val privateFolderTimeout by preferences.privateFolderTimeout.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = privateFolderEnabled,
                onValueChange = { preferences.privateFolderEnabled.set(it) },
                title = { Text(stringResource(R.string.pref_private_folder_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_private_folder_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              TextFieldPreference(
                value = privateFolderPath,
                onValueChange = { preferences.privateFolderPath.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_private_folder_path_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_private_folder_path_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                  )
                },
                enabled = privateFolderEnabled,
              )

              PreferenceDivider()

              SliderPreference(
                value = privateFolderTimeout.toFloat(),
                onValueChange = { preferences.privateFolderTimeout.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_private_folder_timeout_title)) },
                valueRange = 1f..60f,
                summary = {
                  Text(
                    pluralStringResource(R.plurals.minutes, privateFolderTimeout, privateFolderTimeout),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { preferences.privateFolderTimeout.set(it.toInt()) },
                sliderValue = privateFolderTimeout.toFloat(),
                enabled = privateFolderEnabled,
              )
            }
          }

          // Font Management Section (P1-3)
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_font_management_category))
          }

          item {
            val fontDir by preferences.fontDir.collectAsState()
            val autoDownloadFonts by preferences.autoDownloadFonts.collectAsState()
            val preferredFontLanguage by preferences.preferredFontLanguage.collectAsState()

            PreferenceCard {
              TextFieldPreference(
                value = fontDir,
                onValueChange = { preferences.fontDir.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_font_dir_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_font_dir_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = autoDownloadFonts,
                onValueChange = { preferences.autoDownloadFonts.set(it) },
                title = { Text(stringResource(R.string.pref_auto_download_fonts_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_download_fonts_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              val preferredFontLanguageCode = LanguageOptions.sanitize(preferredFontLanguage)
              ListPreference(
                value = preferredFontLanguageCode,
                onValueChange = { preferences.preferredFontLanguage.set(it) },
                values = LanguageOptions.CODES,
                valueToText = { AnnotatedString(LanguageOptions.label(it)) },
                title = { Text(stringResource(R.string.pref_preferred_font_language_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_preferred_font_language_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }
          }

          // Logging Section
          item {
            PreferenceSectionHeader(title = stringResource(R.string.section_log))
          }
          
          item {
            PreferenceCard {
              val activity = LocalActivity.current!!
              val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
              val verboseLogging by preferences.verboseLogging.collectAsState()
              
              SwitchPreference(
                value = verboseLogging,
                onValueChange = preferences.verboseLogging::set,
                title = { Text(stringResource(R.string.pref_advanced_verbose_logging_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_advanced_verbose_logging_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
              )
              
              PreferenceDivider()

              Preference(
                title = { Text(stringResource(R.string.pref_advanced_dump_logs_title)) },
                summary = { 
                  Text(
                    stringResource(R.string.pref_advanced_dump_logs_summary),
                    color = MaterialTheme.colorScheme.outline,
                  ) 
                },
                onClick = {
                  scope.launch(Dispatchers.IO) {
                    val deviceInfo = CrashActivity.collectDeviceInfo()
                    val logcat = CrashActivity.collectLogcat()
    
                    clipboard.setText(AnnotatedString(CrashActivity.concatLogs(deviceInfo, null, logcat)))
                    CrashActivity.shareLogs(deviceInfo, null, logcat, activity)
                  }
                },
              )

              PreferenceDivider()

              // P2-7: Save logs to a file via SAF
              val logExportLauncher =
                rememberLauncherForActivityResult(
                  contract = ActivityResultContracts.CreateDocument("text/plain"),
                ) { uri ->
                  uri ?: return@rememberLauncherForActivityResult
                  scope.launch(Dispatchers.IO) {
                    runCatching {
                      val deviceInfo = CrashActivity.collectDeviceInfo()
                      val logcat = CrashActivity.collectLogcat()
                      val content = CrashActivity.concatLogs(deviceInfo, null, logcat)
                      context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray())
                      } ?: error("Failed to open output stream")
                    }.onSuccess {
                      withContext(Dispatchers.Main) {
                        Toast.makeText(context, msgLogSaved, Toast.LENGTH_SHORT).show()
                      }
                    }.onFailure { e ->
                      withContext(Dispatchers.Main) {
                        Toast.makeText(context, appContext.getString(R.string.log_save_failed, e.message), Toast.LENGTH_LONG).show()
                      }
                    }
                  }
                }

              Preference(
                title = { Text(stringResource(R.string.pref_advanced_save_logs_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_advanced_save_logs_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                icon = {
                  Icon(
                    Icons.Outlined.FileDownload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                  )
                },
                onClick = {
                  val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.US)
                    .format(java.util.Date())
                  logExportLauncher.launch("tplayer_logs_$stamp.txt")
                },
              )
            }
          }
        }
      }
    }
  }
}

fun getSimplifiedPathFromUri(uri: String): String =
  Environment.getExternalStorageDirectory().canonicalPath + "/" + Uri.decode(uri).substringAfterLast(":")
