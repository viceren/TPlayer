package com.viceren.tplayer.ui.preferences

import androidx.core.net.toUri
import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.documentfile.provider.DocumentFile
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import com.viceren.tplayer.utils.media.OpenDocumentTreeContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import com.viceren.tplayer.repository.wyzie.WyzieEncodings
import com.viceren.tplayer.repository.wyzie.WyzieFormats
import com.viceren.tplayer.repository.wyzie.WyzieSources
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.domain.translate.GgufProbe
import com.viceren.tplayer.domain.translate.LlmModelStore
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.utils.LocalBackStack
import com.viceren.tplayer.utils.media.CustomFontEntry
import com.viceren.tplayer.utils.media.copyFontsFromDirectory
import com.viceren.tplayer.utils.media.loadCustomFontEntries
import com.viceren.tplayer.utils.locale.AppLocale
import com.github.k1rakishou.fsaf.FileManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.ListPreference
import me.zhanghai.compose.preference.Preference
import me.zhanghai.compose.preference.SliderPreference
import me.zhanghai.compose.preference.SwitchPreference
import org.koin.compose.koinInject
import java.io.File
import me.zhanghai.compose.preference.TextFieldPreference
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.ui.text.AnnotatedString
import android.net.Uri
import com.viceren.tplayer.repository.subtitle.SubtitleProvider
import com.viceren.tplayer.repository.wyzie.WyzieLanguages
import org.koin.compose.koinInject

@Serializable
object SubtitlesPreferencesScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backstack = LocalBackStack.current
    val preferences = koinInject<SubtitlesPreferences>()
    val fileManager = koinInject<FileManager>()

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(R.string.pref_subtitles),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            IconButton(
              onClick = backstack::removeLastOrNull,
            ) {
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
        val fontsFolder by preferences.fontsFolder.collectAsState()
        var availableFonts by remember { mutableStateOf<List<String>>(emptyList()) }
        var customFontEntries by remember { mutableStateOf<List<CustomFontEntry>>(emptyList()) }
        var fontLoadTrigger by remember { mutableIntStateOf(0) }
        var isLoadingFonts by remember { mutableStateOf(false) }

        val locationPicker =
          rememberLauncherForActivityResult(
            OpenDocumentTreeContract(),
          ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult

            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            preferences.fontsFolder.set(uri.toString())

            // Copy fonts immediately in background
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
              isLoadingFonts = true
              copyFontsFromDirectory(context, fileManager, uri.toString())
              withContext(Dispatchers.Main) {
                fontLoadTrigger++
                isLoadingFonts = false
              }
            }
          }

        // Load fonts when folder changes or trigger is fired
        LaunchedEffect(fontsFolder, fontLoadTrigger) {
          customFontEntries = loadCustomFontEntries(context)
          availableFonts = listOf("Default") + customFontEntries.map { it.familyName }
        }

        // Auto-refresh fonts on app restart if directory is set
        LaunchedEffect(Unit) {
          if (fontsFolder.isNotBlank()) {
            isLoadingFonts = true
            withContext(Dispatchers.IO) {
              copyFontsFromDirectory(context, fileManager, fontsFolder)
            }
            fontLoadTrigger++
            isLoadingFonts = false
          }
        }

        val subtitleSaveFolder by preferences.subtitleSaveFolder.collectAsState()
        val wyzieHearingImpaired by preferences.wyzieHearingImpaired.collectAsState()
        val wyzieSources by preferences.wyzieSources.collectAsState()
        val wyzieFormats by preferences.wyzieFormats.collectAsState()
        val wyzieEncodings by preferences.wyzieEncodings.collectAsState()

        val saveLocationPicker =
          rememberLauncherForActivityResult(
            OpenDocumentTreeContract(),
          ) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult

            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, flags)
            preferences.subtitleSaveFolder.set(uri.toString())
          }

        LazyColumn(
          modifier =
            Modifier
              .fillMaxSize()
              .padding(padding),
        ) {
          // === GENERAL SECTION ===
          item {
            PreferenceSectionHeader(title = stringResource(R.string.general))
          }

          item {
            PreferenceCard {

              val preferredLanguages by preferences.preferredLanguages.collectAsState()
              val preferredLanguageCode = LanguageOptions.sanitize(preferredLanguages)
              ListPreference(
                value = preferredLanguageCode,
                onValueChange = { preferences.preferredLanguages.set(it) },
                values = LanguageOptions.CODES,
                valueToText = { AnnotatedString(LanguageOptions.label(it)) },
                title = { Text(stringResource(R.string.pref_preferred_languages)) },
                summary = {
                  Text(
                    LanguageOptions.label(preferredLanguageCode),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
              
              PreferenceDivider()

              val autoload by preferences.autoloadMatchingSubtitles.collectAsState()
              SwitchPreference(
                value = autoload,
                onValueChange = { preferences.autoloadMatchingSubtitles.set(it) },
                title = { Text(stringResource(R.string.pref_subtitles_autoload_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_subtitles_autoload_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              val autoloadAll by preferences.autoloadAllSubtitlesInDirectory.collectAsState()
              SwitchPreference(
                value = autoloadAll,
                onValueChange = { preferences.autoloadAllSubtitlesInDirectory.set(it) },
                title = { Text(stringResource(R.string.pref_subtitle_autoload_all_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_subtitle_autoload_all_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              val overrideAss by preferences.overrideAssSubs.collectAsState()
              SwitchPreference(
                value = overrideAss,
                onValueChange = { preferences.overrideAssSubs.set(it) },
                title = { Text(stringResource(R.string.player_sheets_sub_override_ass)) },
                summary = {
                  Text(
                    stringResource(R.string.player_sheets_sub_override_ass_subtitle),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              val scaleByWindow by preferences.scaleByWindow.collectAsState()
              SwitchPreference(
                value = scaleByWindow,
                onValueChange = { preferences.scaleByWindow.set(it) },
                title = { Text(stringResource(R.string.player_sheets_sub_scale_by_window)) },
                summary = {
                  Text(
                    stringResource(R.string.player_sheets_sub_scale_by_window_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              // Directory picker preference with reload and clear icons on the right
              Box(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .clickable { locationPicker.launch(null) }
                    .padding(vertical = 16.dp, horizontal = 16.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  // Left side: Title + summary
                  Column(
                    modifier = Modifier.weight(1f),
                  ) {
                    Text(
                      stringResource(R.string.pref_subtitles_fonts_dir),
                      style = MaterialTheme.typography.titleMedium,
                    )
                    if (fontsFolder.isBlank()) {
                      Text(
                        stringResource(R.string.not_set_system_fonts),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    } else {
                      if (availableFonts.isNotEmpty()) {
                        Text(
                          pluralStringResource(R.plurals.fonts_loaded, availableFonts.size, availableFonts.size),
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                      }
                    }
                  }

                  // Right side: Action icons
                  if (fontsFolder.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                      // Refresh icon or loading spinner
                      if (isLoadingFonts) {
                        Box(
                          modifier = Modifier.size(48.dp),
                          contentAlignment = Alignment.Center,
                        ) {
                          CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                          )
                        }
                      } else {
                        IconButton(
                          onClick = {
                            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                              isLoadingFonts = true
                              copyFontsFromDirectory(context, fileManager, fontsFolder)
                              withContext(Dispatchers.Main) {
                                fontLoadTrigger++
                                isLoadingFonts = false
                              }
                            }
                          },
                        ) {
                          Icon(
                            Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.reload_fonts),
                            tint = MaterialTheme.colorScheme.primary,
                          )
                        }
                      }

                      // Clear icon (always visible when directory is set)
                      IconButton(
                        onClick = {
                          preferences.fontsFolder.set("")
                          fontLoadTrigger++
                        },
                      ) {
                        Icon(
                          Icons.Default.Clear,
                          contentDescription = stringResource(R.string.clear_font_directory),
                          tint = MaterialTheme.colorScheme.tertiary,
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          // === ONLINE SUBTITLE SECTION ===
          item {
            PreferenceSectionHeader(title = "字幕搜索")
          }

          item {
            PreferenceCard {
              // Location display
              Box(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { saveLocationPicker.launch(null) }
                  .padding(vertical = 16.dp, horizontal = 16.dp),
              ) {
                Column {
                  Text(
                    stringResource(R.string.pref_subtitles_save_location),
                    style = MaterialTheme.typography.titleMedium,
                  )
                  val folderPath = if (subtitleSaveFolder.isBlank()) {
                    stringResource(R.string.not_set_video_default)
                  } else {
                    subtitleSaveFolder.toUri().path ?: subtitleSaveFolder
                  }
                  Text(
                    text = folderPath,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }

              PreferenceDivider()

              var showClearDialog by remember { mutableStateOf(false) }
              val scope = androidx.compose.runtime.rememberCoroutineScope()

              PreferenceDivider()

              // Wyzie API Key（留空则关闭 Wyzie 搜索）
              val wyzieApiKey by preferences.wyzieApiKey.collectAsState()
              TextFieldPreference(
                value = wyzieApiKey,
                onValueChange = { preferences.wyzieApiKey.set(it.trim()) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_wyzie_api_key_title)) },
                summary = {
                  Text(
                    stringResource(
                      if (wyzieApiKey.isBlank()) R.string.pref_wyzie_api_key_summary_empty
                      else R.string.pref_wyzie_api_key_summary_set,
                    ),
                    color = if (wyzieApiKey.isBlank()) MaterialTheme.colorScheme.outline
                    else MaterialTheme.colorScheme.primary,
                  )
                },
                textField = { value, onValueChange, _ ->
                  TextField(
                    value,
                    onValueChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.pref_wyzie_api_key_placeholder)) },
                  )
                },
              )

              PreferenceDivider()

              // Wyzie Sources
              MultiChoicePreference(
                title = { Text(stringResource(R.string.subtitle_source)) },
                summary = {
                  val summaryText = if (wyzieSources.isEmpty() || wyzieSources.contains("all")) {
                    "全部"
                  } else {
                    wyzieSources.mapNotNull { WyzieSources.ALL[it] }.joinToString(", ")
                  }
                  Text(summaryText, color = MaterialTheme.colorScheme.outline)
                },
                values = WyzieSources.ALL,
                selectedValues = wyzieSources,
                onValuesChange = { preferences.wyzieSources.set(it) },
                hasAllOption = true
              )

              PreferenceDivider()

              // Languages
              val subdlLanguages by preferences.subdlLanguages.collectAsState()
              MultiChoicePreference(
                title = { Text(stringResource(R.string.pref_subtitles_subdl_languages)) },
                summary = {
                  val summaryText = if (subdlLanguages.isEmpty() || subdlLanguages.contains("all")) {
                    stringResource(R.string.all_languages)
                  } else {
                    subdlLanguages.mapNotNull { WyzieLanguages.ALL[it] }.joinToString(", ")
                  }
                  Text(summaryText, color = MaterialTheme.colorScheme.outline)
                },
                values = WyzieLanguages.SORTED,
                selectedValues = subdlLanguages,
                onValuesChange = { preferences.subdlLanguages.set(it) },
                hasAllOption = true
              )

              PreferenceDivider()

              // Advanced Filters (Toggleable)
              var showAdvanced by remember { mutableStateOf(false) }
              Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showAdvanced = !showAdvanced }
                    .padding(16.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween
                ) {
                  Text(
                    text = "高级搜索筛选",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                  )
                  Icon(
                    imageVector = if (showAdvanced) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                  )
                }
                
                if (showAdvanced) {
                  Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    SwitchPreference(
                      value = wyzieHearingImpaired,
                      onValueChange = { preferences.wyzieHearingImpaired.set(it) },
                      title = { Text(stringResource(R.string.hearing_impaired)) },
                      summary = { Text(stringResource(R.string.hearing_impaired_summary)) }
                    )

                    PreferenceDivider()

                    MultiChoicePreference(
                      title = { Text(stringResource(R.string.preferred_format)) },
                      summary = {
                        val summaryText = if (wyzieFormats.isEmpty() || wyzieFormats.contains("all")) {
                          "全部"
                        } else {
                          wyzieFormats.mapNotNull { WyzieFormats.ALL[it] }.joinToString(", ")
                        }
                        Text(summaryText, color = MaterialTheme.colorScheme.outline)
                      },
                      values = WyzieFormats.ALL,
                      selectedValues = wyzieFormats,
                      onValuesChange = { preferences.wyzieFormats.set(it) },
                      hasAllOption = true
                    )

                    PreferenceDivider()

                    MultiChoicePreference(
                      title = { Text(stringResource(R.string.preferred_encoding)) },
                      summary = {
                        val summaryText = if (wyzieEncodings.isEmpty() || wyzieEncodings.contains("all")) {
                          "全部"
                        } else {
                          wyzieEncodings.mapNotNull { WyzieEncodings.ALL[it] }.joinToString(", ")
                        }
                        Text(summaryText, color = MaterialTheme.colorScheme.outline)
                      },
                      values = WyzieEncodings.ALL,
                      selectedValues = wyzieEncodings,
                      onValuesChange = { preferences.wyzieEncodings.set(it) },
                      hasAllOption = true
                    )
                    
                    Spacer(modifier = Modifier.size(16.dp))
                  }
                }
              }

              PreferenceDivider()

              Preference(
                title = { Text(stringResource(R.string.pref_subtitles_clear_downloads), color = MaterialTheme.colorScheme.error) },
                summary = { Text(stringResource(R.string.pref_subtitles_clear_downloads_summary)) },
                onClick = { showClearDialog = true },
                enabled = subtitleSaveFolder.isNotBlank()
              )

              if (showClearDialog) {
                AlertDialog(
                  onDismissRequest = { showClearDialog = false },
                  title = { Text(stringResource(R.string.pref_subtitles_clear_downloads)) },
                  text = { Text(stringResource(R.string.pref_subtitles_clear_downloads_confirmation)) },
                  confirmButton = {
                    TextButton(
                      onClick = {
                        showClearDialog = false
                        scope.launch(Dispatchers.IO) {
                          runCatching {
                            val uri = subtitleSaveFolder.toUri()
                            val folder = DocumentFile.fromTreeUri(context, uri)
                            folder?.listFiles()?.forEach { it.delete() }
                            withContext(Dispatchers.Main) {
                              android.widget.Toast.makeText(context, R.string.toast_subtitles_cleared, android.widget.Toast.LENGTH_SHORT).show()
                            }
                          }.onFailure { e ->
                            withContext(Dispatchers.Main) {
                              android.widget.Toast.makeText(context, "错误：${e.message}", android.widget.Toast.LENGTH_SHORT).show()
                            }
                          }
                        }
                      }
                    ) {
                      Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                  },
                  dismissButton = {
                    TextButton(onClick = { showClearDialog = false }) {
                      Text(stringResource(android.R.string.cancel))
                    }
                  }
                )
              }

              PreferenceDivider()
              
              // Wyzie Tag
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
              ) {
                Text(
                  text = "字幕搜索由以下服务提供",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                  text = "sub.wyzie.ru",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.primary,
                  fontWeight = FontWeight.Bold,
                  modifier = Modifier.clickable {
                    val intent = Intent(Intent.ACTION_VIEW, "https://sub.wyzie.ru".toUri())
                    context.startActivity(intent)
                  }
                )
              }
            }
          }

          // Online Subtitle Search Section (P1-4)
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_online_subtitle_category))
          }

          item {
            val opensubtitlesApiKey by preferences.opensubtitlesApiKey.collectAsState()
            val opensubtitlesUserAgent by preferences.opensubtitlesUserAgent.collectAsState()
            val opensubtitlesLanguages by preferences.opensubtitlesLanguages.collectAsState()
            val autoSearchOnlineSubtitles by preferences.autoSearchOnlineSubtitles.collectAsState()
            val maxOnlineSubtitleResults by preferences.maxOnlineSubtitleResults.collectAsState()
            val preferredSubtitleProvider by preferences.preferredSubtitleProvider.collectAsState()

            PreferenceCard {
              SwitchPreference(
                value = autoSearchOnlineSubtitles,
                onValueChange = { preferences.autoSearchOnlineSubtitles.set(it) },
                title = { Text(stringResource(R.string.pref_auto_search_online_subtitles_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_search_online_subtitles_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              TextFieldPreference(
                value = opensubtitlesApiKey,
                onValueChange = { preferences.opensubtitlesApiKey.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_opensubtitles_api_key_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_opensubtitles_api_key_summary),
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

              TextFieldPreference(
                value = opensubtitlesUserAgent,
                onValueChange = { preferences.opensubtitlesUserAgent.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_opensubtitles_user_agent_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_opensubtitles_user_agent_summary),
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

              ListPreference(
                value = preferredSubtitleProvider,
                onValueChange = { v: String -> preferences.preferredSubtitleProvider.set(v) },
                values = SubtitleProvider.entries.map { it.name },
                valueToText = { AnnotatedString(it) },
                title = { Text(stringResource(R.string.pref_preferred_subtitle_provider_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_preferred_subtitle_provider_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SliderPreference(
                value = maxOnlineSubtitleResults.toFloat(),
                onValueChange = { preferences.maxOnlineSubtitleResults.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_max_online_subtitle_results_title)) },
                valueRange = 10f..200f,
                summary = {
                  Text(
                    "$maxOnlineSubtitleResults",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { preferences.maxOnlineSubtitleResults.set(it.toInt()) },
                sliderValue = maxOnlineSubtitleResults.toFloat(),
              )
            }
          }

          // AI Voice Transcription Section (P2)
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_ai_transcription_category))
          }

          item {
            AiSubtitlePreferencesCard(preferences)
          }

          // Subtitle Translation Section (P2)
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_translation_category))
          }

          item {
            val translationEngine by preferences.translationEngine.collectAsState()
            val targetLang by preferences.translationTargetLanguage.collectAsState()
            val autoTranslate by preferences.autoTranslateOnImport.collectAsState()
            val batchSize by preferences.translationBatchSize.collectAsState()

            PreferenceCard {
              ListPreference(
                value = translationEngine,
                onValueChange = { preferences.translationEngine.set(it) },
                values = SubtitlesPreferences.TranslationEngine.entries,
                valueToText = { AnnotatedString(stringResource(it.titleRes)) },
                title = { Text(stringResource(R.string.pref_translation_engine_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_translation_engine_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              ListPreference(
                value = targetLang,
                onValueChange = { preferences.translationTargetLanguage.set(it) },
                values = TRANSLATION_LANGUAGE_CODES,
                valueToText = { AnnotatedString(TRANSLATION_LANGUAGE_LABELS[it] ?: it) },
                title = { Text(stringResource(R.string.pref_translation_target_language_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_translation_target_language_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SwitchPreference(
                value = autoTranslate,
                onValueChange = { preferences.autoTranslateOnImport.set(it) },
                title = { Text(stringResource(R.string.pref_auto_translate_on_import_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_auto_translate_on_import_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )

              PreferenceDivider()

              SliderPreference(
                value = batchSize.toFloat(),
                onValueChange = { preferences.translationBatchSize.set(it.toInt()) },
                title = { Text(stringResource(R.string.pref_translation_batch_size_title)) },
                valueRange = 10f..100f,
                summary = {
                  Text(
                    "$batchSize",
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                onSliderValueChange = { preferences.translationBatchSize.set(it.toInt()) },
                sliderValue = batchSize.toFloat(),
              )
            }
          }

          // 本地 GGUF 大模型（仅在选择本地大模型引擎时显示）
          item {
            val engine by preferences.translationEngine.collectAsState()
            if (engine == SubtitlesPreferences.TranslationEngine.Llm) {
              val context = LocalContext.current
              val scope = rememberCoroutineScope()
              val modelStore = koinInject<LlmModelStore>()
              val modelPath by preferences.llmModelPath.collectAsState()
              val contextLines by preferences.llmContextLines.collectAsState()
              val threads by preferences.llmThreads.collectAsState()
              var downloading by remember { mutableStateOf(false) }
              var downloadingPreset by remember { mutableStateOf<String?>(null) }
              var confirmPreset by remember { mutableStateOf<LlmModelStore.Preset?>(null) }
              var managePreset by remember { mutableStateOf<LlmModelStore.Preset?>(null) }
              var progress by remember { mutableFloatStateOf(0f) }
              var error by remember { mutableStateOf<String?>(null) }

              fun startDownload(preset: LlmModelStore.Preset) {
                scope.launch {
                  downloading = true
                  downloadingPreset = preset.id
                  error = null
                  progress = 0f
                  modelStore.download(preset) { progress = it }
                    .onSuccess { file ->
                      preferences.llmModelPath.set(file.absolutePath)
                      preferences.llmModelName.set(file.name)
                    }
                    .onFailure { error = it.message }
                  downloading = false
                  downloadingPreset = null
                }
              }

              val importer = rememberLauncherForActivityResult(
                ActivityResultContracts.OpenDocument()
              ) { uri ->
                if (uri != null) {
                  scope.launch {
                    error = null
                    modelStore.import(uri)
                      .onSuccess { file ->
                        preferences.llmModelPath.set(file.absolutePath)
                        preferences.llmModelName.set(file.name)
                      }
                      .onFailure { error = it.message }
                  }
                }
              }

              PreferenceCard {
                Preference(
                  title = { Text(stringResource(R.string.pref_translation_llm_model)) },
                  summary = {
                    Text(
                      if (modelPath.isBlank()) {
                        stringResource(R.string.pref_translation_llm_model_empty)
                      } else {
                        stringResource(R.string.pref_translation_llm_model_ready, File(modelPath).name)
                      },
                      color = MaterialTheme.colorScheme.outline,
                    )
                  },
                  onClick = { importer.launch(arrayOf("*/*")) },
                )

                PreferenceDivider()

                // 当前所选模型的格式兼容性：预编译内核（llama.cpp PR #22836 + STQ1_0=42）
                // 支持 1.25-bit；其他自定义/更新量化会在加载前探测并给出明确警告，
                // 避免"已下载但不生效"。
                val selectedFile = modelPath.takeIf { it.isNotBlank() }?.let { File(it) }
                val selectedProbe = remember(modelPath) {
                    selectedFile?.takeIf { it.isFile }?.let { GgufProbe.probe(it) }
                }
                val selectedIncompatible =
                    selectedProbe != null && selectedProbe.valid && !selectedProbe.compatible
                if (selectedIncompatible) {
                  Text(
                    "当前模型（${selectedFile?.name}）使用了当前内核不支持的量化格式，" +
                      "翻译不会生效；请在下方改用受支持的模型。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                  )
                  PreferenceDivider()
                }

                LlmModelStore.PRESETS.forEachIndexed { index, preset ->
                  if (index > 0) PreferenceDivider()
                  val file = modelStore.fileFor(preset)
                  // 已下载 = 文件存在；使用中 = 偏好指向该文件
                  val installed = file.isFile && file.length() >= preset.minValidBytes
                  val active = installed && modelPath == file.absolutePath
                  Preference(
                    title = { Text(preset.displayName) },
                    summary = {
                      when {
                        downloadingPreset == preset.id -> Text(
                          "${(progress * 100).toInt()}%",
                          color = MaterialTheme.colorScheme.primary,
                        )
                        error != null && downloadingPreset == preset.id ->
                          Text(error!!, color = MaterialTheme.colorScheme.error)
                        active -> Text(
                          "使用中 · ${file.length() / (1024 * 1024)}MB",
                          color = MaterialTheme.colorScheme.primary,
                        )
                        installed -> Text(
                          "已下载 ${file.length() / (1024 * 1024)}MB · 点击使用",
                          color = MaterialTheme.colorScheme.outline,
                        )
                        else -> Text(
                          "约 ${preset.approxBytes / (1024 * 1024 * 1024)}GB · 点击下载",
                          color = MaterialTheme.colorScheme.outline,
                        )
                      }
                    },
                    enabled = !downloading,
                    onClick = {
                      when {
                        installed -> managePreset = preset
                        preset.id == "hy-mt2-7b" -> confirmPreset = preset
                        else -> startDownload(preset)
                      }
                    },
                  )
                }

                PreferenceDivider()

                val forceCpu by preferences.llmForceCpu.collectAsState()
                SwitchPreference(
                  value = forceCpu,
                  onValueChange = { preferences.llmForceCpu.set(it) },
                  title = { Text(stringResource(R.string.pref_translation_llm_force_cpu)) },
                  summary = {
                    Text(
                      stringResource(R.string.pref_translation_llm_force_cpu_summary),
                      color = MaterialTheme.colorScheme.outline,
                    )
                  },
                )

                PreferenceDivider()

                SliderPreference(
                  value = contextLines.toFloat(),
                  onValueChange = { preferences.llmContextLines.set(it.toInt()) },
                  title = { Text(stringResource(R.string.pref_translation_llm_context)) },
                  summary = {
                    Text(
                      "$contextLines · ${stringResource(R.string.pref_translation_llm_context_summary)}",
                      color = MaterialTheme.colorScheme.outline,
                    )
                  },
                  valueRange = 0f..8f,
                  onSliderValueChange = { preferences.llmContextLines.set(it.toInt()) },
                  sliderValue = contextLines.toFloat(),
                )

                PreferenceDivider()

                SliderPreference(
                  value = threads.toFloat(),
                  onValueChange = { preferences.llmThreads.set(it.toInt()) },
                  title = { Text(stringResource(R.string.pref_translation_llm_threads)) },
                  summary = {
                    Text("$threads", color = MaterialTheme.colorScheme.outline)
                  },
                  valueRange = 2f..8f,
                  onSliderValueChange = { preferences.llmThreads.set(it.toInt()) },
                  sliderValue = threads.toFloat(),
                )
              }

              confirmPreset?.let { preset ->
                AlertDialog(
                  onDismissRequest = { confirmPreset = null },
                  title = { Text(preset.displayName) },
                  text = {
                    Text(stringResource(R.string.llm_7b_download_warning))
                  },
                  confirmButton = {
                    TextButton(onClick = {
                      confirmPreset = null
                      startDownload(preset)
                    }) { Text(stringResource(android.R.string.ok)) }
                  },
                  dismissButton = {
                    TextButton(onClick = { confirmPreset = null }) {
                      Text(stringResource(R.string.generic_cancel))
                    }
                  },
                )
              }

              // 已下载模型的管理：切换使用 / 删除
              managePreset?.let { preset ->
                val file = modelStore.fileFor(preset)
                val isActive = modelPath == file.absolutePath
                AlertDialog(
                  onDismissRequest = { managePreset = null },
                  title = { Text(preset.displayName) },
                  text = {
                    Text(
                      buildString {
                        append("已下载 ${file.length() / (1024 * 1024)}MB")
                        if (isActive) append("，当前正在使用")
                      },
                    )
                  },
                  confirmButton = {
                    TextButton(onClick = {
                      managePreset = null
                      if (!isActive) {
                        // 切换模型：更新偏好，翻译器下次调用时自动加载
                        preferences.llmModelPath.set(file.absolutePath)
                        preferences.llmModelName.set(file.name)
                      }
                    }) { Text(stringResource(R.string.use)) }
                  },
                  dismissButton = {
                    TextButton(onClick = {
                      managePreset = null
                      modelStore.delete(preset.fileName)
                      if (isActive) {
                        preferences.llmModelPath.set("")
                        preferences.llmModelName.set("")
                      }
                    }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
                  },
                )
              }
            }
          }

          // Language Section (P1-4)
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_language_category))
          }
          item {
            val uiLanguage by preferences.uiLanguage.collectAsState()
            val activity = LocalActivity.current

            PreferenceCard {
              ListPreference(
                value = uiLanguage,
                onValueChange = { tag ->
                  preferences.uiLanguage.set(tag)
                  activity?.recreate()
                },
                values = listOf(
                  AppLocale.SYSTEM,
                  AppLocale.DEFAULT,
                  "en",
                ),
                valueToText = {
                  AnnotatedString(
                    when (it) {
                      AppLocale.SYSTEM -> stringResource(R.string.pref_ui_language_system)
                      "en" -> stringResource(R.string.pref_ui_language_english)
                      else -> stringResource(R.string.pref_ui_language_chinese)
                    },
                  )
                },
                title = { Text(stringResource(R.string.pref_ui_language_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_ui_language_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }
          }

          // Accessibility Section (P1-4)
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_accessibility_category))
          }

          item {
            PreferenceCard {
              SwitchPreference(
                value = false,
                onValueChange = { },
                title = { Text(stringResource(R.string.pref_talkback_support_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_talkback_support_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = false,
              )

              PreferenceDivider()

              SwitchPreference(
                value = false,
                onValueChange = { },
                title = { Text(stringResource(R.string.pref_high_contrast_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_high_contrast_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = false,
              )

              PreferenceDivider()

              SwitchPreference(
                value = false,
                onValueChange = { },
                title = { Text(stringResource(R.string.pref_large_text_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_large_text_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                enabled = false,
              )
            }
          }
        }
      }
    }
  }
}

/** 目标语言候选（与翻译对话框保持一致） */
private val TRANSLATION_LANGUAGE_LABELS: Map<String, String> = linkedMapOf(
    "zh" to "中文（简体）",
    "zh-TW" to "中文（繁体）",
    "en" to "英语",
    "ja" to "日语",
    "ko" to "韩语",
    "fr" to "法语",
    "de" to "德语",
    "es" to "西班牙语",
    "ru" to "俄语",
    "pt" to "葡萄牙语",
    "it" to "意大利语",
    "ar" to "阿拉伯语",
    "hi" to "印地语",
    "th" to "泰语",
    "vi" to "越南语",
    "tr" to "土耳其语",
    "id" to "印度尼西亚语",
    "ms" to "马来语",
)

private val TRANSLATION_LANGUAGE_CODES: List<String> = TRANSLATION_LANGUAGE_LABELS.keys.toList()

@Composable
private fun AiSubtitlePreferencesCard(preferences: SubtitlesPreferences) {
    val modelManager = koinInject<com.viceren.tplayer.domain.ai.AiSubtitleModelManager>()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val selectedModelId by preferences.aiSubtitleModel.collectAsState()
    val outputFormat by preferences.aiSubtitleFormat.collectAsState()
    var downloadingId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var refreshTick by remember { mutableIntStateOf(0) }

    val models = com.viceren.tplayer.domain.ai.AiSubtitleModels.ALL
    val selected = models.firstOrNull { it.id == selectedModelId } ?: models.first()

    PreferenceCard {
        ListPreference(
            value = selectedModelId,
            onValueChange = { preferences.aiSubtitleModel.set(it) },
            values = models.map { it.id },
            valueToText = { id -> AnnotatedString(models.firstOrNull { it.id == id }?.displayName ?: id) },
            title = { Text(stringResource(R.string.pref_ai_transcription_model_title)) },
            summary = { Text(selected.hint, color = MaterialTheme.colorScheme.outline) },
        )

        PreferenceDivider()

        ListPreference(
            value = outputFormat,
            onValueChange = { preferences.aiSubtitleFormat.set(it) },
            values = listOf("srt", "ass", "vtt"),
            valueToText = { AnnotatedString(it.uppercase()) },
            title = { Text(stringResource(R.string.pref_ai_transcription_format_title)) },
            summary = {
                Text(
                    stringResource(R.string.pref_ai_transcription_format_summary),
                    color = MaterialTheme.colorScheme.outline,
                )
            },
        )

        PreferenceDivider()

        // 模型状态 + 下载 / 删除
        val downloaded = remember(selected.id, refreshTick) { modelManager.isDownloaded(selected) }
        val downloadedMb = remember(selected.id, refreshTick) {
            modelManager.downloadedBytes(selected) / (1024 * 1024)
        }
        Preference(
            title = { Text(stringResource(R.string.pref_ai_transcription_status_title)) },
            summary = {
                if (downloadingId == selected.id) {
                    Column(horizontalAlignment = Alignment.Start) {
                        CircularProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                        Text(
                            text = "${(downloadProgress * 100).toInt()}%",
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                } else {
                    Text(
                        text = (if (downloaded) {
                            stringResource(
                                R.string.pref_ai_transcription_status_downloaded,
                                downloadedMb,
                                selected.approxSizeMB,
                            )
                        } else {
                            stringResource(R.string.pref_ai_transcription_status_missing, selected.approxSizeMB)
                        }) + " · " + stringResource(
                            if (downloaded) R.string.pref_ai_transcription_delete
                            else R.string.pref_ai_transcription_download,
                        ),
                        color = if (downloaded) MaterialTheme.colorScheme.outline
                        else MaterialTheme.colorScheme.primary,
                    )
                }
            },
            onClick = {
                if (downloadingId != null) return@Preference
                if (downloaded) {
                    modelManager.delete(selected)
                    refreshTick++
                } else {
                    downloadingId = selected.id
                    downloadProgress = 0f
                    scope.launch {
                        modelManager.download(selected, onProgress = { downloadProgress = it })
                            .onSuccess { refreshTick++ }
                        downloadingId = null
                    }
                }
            },
        )

        PreferenceDivider()

        // 识别方式：本地离线 / 在线 OpenAI 兼容
        val asrMode by preferences.asrMode.collectAsState()
        ListPreference(
            value = asrMode,
            onValueChange = { preferences.asrMode.set(it) },
            values = SubtitlesPreferences.AsrMode.entries,
            valueToText = { AnnotatedString(stringResource(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_asr_mode_title)) },
        )

        if (asrMode == SubtitlesPreferences.AsrMode.Online) {
            val asrBaseUrl by preferences.onlineAsrBaseUrl.collectAsState()
            val asrApiKey by preferences.onlineAsrApiKey.collectAsState()
            val asrModel by preferences.onlineAsrModel.collectAsState()
            val asrLanguage by preferences.onlineAsrLanguage.collectAsState()
            PreferenceDivider()
            TextFieldPreference(
                value = asrBaseUrl,
                onValueChange = { preferences.onlineAsrBaseUrl.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_online_asr_base_url_title)) },
                textField = { value, onValueChange, _ ->
                    TextField(value, onValueChange, modifier = Modifier.fillMaxWidth())
                },
            )
            PreferenceDivider()
            TextFieldPreference(
                value = asrApiKey,
                onValueChange = { preferences.onlineAsrApiKey.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_online_asr_api_key_title)) },
                textField = { value, onValueChange, _ ->
                    TextField(value, onValueChange, modifier = Modifier.fillMaxWidth())
                },
            )
            PreferenceDivider()
            TextFieldPreference(
                value = asrModel,
                onValueChange = { preferences.onlineAsrModel.set(it) },
                textToValue = { it },
                title = { Text(stringResource(R.string.pref_online_asr_model_title)) },
                textField = { value, onValueChange, _ ->
                    TextField(value, onValueChange, modifier = Modifier.fillMaxWidth())
                },
            )
            PreferenceDivider()
            val asrLanguageCode = LanguageOptions.sanitize(asrLanguage)
            ListPreference(
              value = asrLanguageCode,
              onValueChange = { preferences.onlineAsrLanguage.set(it) },
              values = LanguageOptions.CODES,
              valueToText = { AnnotatedString(LanguageOptions.label(it)) },
              title = { Text(stringResource(R.string.pref_online_asr_language_title)) },
              summary = {
                Text(
                  LanguageOptions.label(asrLanguageCode),
                  color = MaterialTheme.colorScheme.outline,
                )
              },
            )
        }

        PreferenceDivider()

        // 实时字幕
        val realtimeEnabled by preferences.realtimeSubtitleEnabled.collectAsState()
        val realtimeWindow by preferences.realtimeSubtitleWindowSeconds.collectAsState()
        SwitchPreference(
            value = realtimeEnabled,
            onValueChange = { preferences.realtimeSubtitleEnabled.set(it) },
            title = { Text(stringResource(R.string.pref_realtime_enabled_title)) },
            summary = {
                Text(
                    stringResource(R.string.pref_realtime_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                )
            },
        )
        PreferenceDivider()
        SliderPreference(
            value = realtimeWindow.toFloat(),
            onValueChange = { preferences.realtimeSubtitleWindowSeconds.set(it.toInt()) },
            valueRange = 1f..30f,
            sliderValue = realtimeWindow.toFloat(),
            onSliderValueChange = { preferences.realtimeSubtitleWindowSeconds.set(it.toInt()) },
            title = { Text(stringResource(R.string.pref_realtime_window_title)) },
            summary = {
                Text(
                    stringResource(R.string.pref_realtime_window_summary),
                    color = MaterialTheme.colorScheme.outline,
                )
            },
        )

        PreferenceDivider()

        // 双语字幕
        val bilingualEnabled by preferences.bilingualSubtitlesEnabled.collectAsState()
        val bilingualOrder by preferences.bilingualOrder.collectAsState()
        SwitchPreference(
            value = bilingualEnabled,
            onValueChange = { preferences.bilingualSubtitlesEnabled.set(it) },
            title = { Text(stringResource(R.string.pref_bilingual_enabled_title)) },
            summary = {
                Text(
                    stringResource(R.string.pref_bilingual_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                )
            },
        )
        PreferenceDivider()
        ListPreference(
            value = bilingualOrder,
            onValueChange = { preferences.bilingualOrder.set(it) },
            values = SubtitlesPreferences.BilingualOrder.entries,
            valueToText = { AnnotatedString(stringResource(it.titleRes)) },
            title = { Text(stringResource(R.string.pref_bilingual_order_title)) },
        )
    }
}

@Composable
fun MultiChoicePreference(  title: @Composable () -> Unit,
  summary: @Composable () -> Unit,
  values: Map<String, String>,
  selectedValues: Set<String>,
  onValuesChange: (Set<String>) -> Unit,
  hasAllOption: Boolean = false
) {
  var showDialog by remember { mutableStateOf(false) }

  Preference(
    title = title,
    summary = summary,
    onClick = { showDialog = true }
  )

  if (showDialog) {
    AlertDialog(
      onDismissRequest = { showDialog = false },
      title = title,
      text = {
        // 只在对话框打开时转换一次：原先每次重组都跑 values.toList()，
        // 且 items() 缺 key 会导致勾选状态串位
        val entries = remember(values) { values.toList() }
        LazyColumn {
          items(
            count = entries.size,
            key = { index -> entries[index].first },
          ) { index ->
            val entry = entries[index]
            val key = entry.first
            val checked = if (hasAllOption && (selectedValues.isEmpty() || selectedValues.contains("all"))) {
              key == "all"
            } else {
              selectedValues.contains(key)
            }
            
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  val newSet = selectedValues.toMutableSet()
                  if (hasAllOption) {
                    if (key == "all") {
                      newSet.clear()
                      newSet.add("all")
                    } else {
                      newSet.remove("all")
                      if (checked) newSet.remove(key) else newSet.add(key)
                      if (newSet.isEmpty()) newSet.add("all")
                    }
                  } else {
                    if (checked) newSet.remove(key) else newSet.add(key)
                  }
                  onValuesChange(newSet)
                }
                .padding(vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = null
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(text = entry.second)
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showDialog = false }) {
          Text(stringResource(android.R.string.ok))
        }
      }
    )
  }
}
