package live.alist.mpv.gp.ui.player.controls.components.sheets

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import live.alist.mpv.gp.R
import live.alist.mpv.gp.preferences.SubtitlesPreferences
import live.alist.mpv.gp.preferences.preference.collectAsState
import live.alist.mpv.gp.ui.player.PlayerViewModel
import live.alist.mpv.gp.ui.theme.spacing
import org.koin.compose.koinInject

/**
 * 字幕翻译对话框（P2）。
 *
 * 选择引擎与目标语言 → 开始翻译 → 显示进度，完成后自动加载译文轨。
 */
@Composable
fun SubtitleTranslationDialog(
  viewModel: PlayerViewModel,
  onDismissRequest: () -> Unit,
  onSubtitleReady: (android.net.Uri) -> Unit,
) {
  val prefs = koinInject<SubtitlesPreferences>()
  val engine by prefs.translationEngine.collectAsState()
  val targetLang by prefs.translationTargetLanguage.collectAsState()
  val isTranslating by viewModel.isTranslatingSubtitle.collectAsState()
  val progress by viewModel.translationProgress.collectAsState()

  var errorMsg by remember { mutableStateOf<String?>(null) }
  var engineMenuExpanded by remember { mutableStateOf(false) }
  var langMenuExpanded by remember { mutableStateOf(false) }

  Dialog(
    onDismissRequest = { if (!isTranslating) onDismissRequest() },
    properties = DialogProperties(usePlatformDefaultWidth = true),
  ) {
    Surface(
      shape = MaterialTheme.shapes.extraLarge,
      tonalElevation = 6.dp,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(MaterialTheme.spacing.large)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.medium),
      ) {
        Text(
          text = stringResource(R.string.translate_subtitle_title),
          style = MaterialTheme.typography.headlineSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )

        // 引擎选择
        ExposedDropdownMenuBox(
          expanded = engineMenuExpanded && !isTranslating,
          onExpandedChange = { if (!isTranslating) engineMenuExpanded = it },
        ) {
          OutlinedTextField(
            value = stringResource(engine.titleRes),
            onValueChange = {},
            readOnly = true,
            enabled = !isTranslating,
            label = { Text(stringResource(R.string.pref_translation_engine_title)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = engineMenuExpanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
          )
          ExposedDropdownMenu(
            expanded = engineMenuExpanded && !isTranslating,
            onDismissRequest = { engineMenuExpanded = false },
          ) {
            SubtitlesPreferences.TranslationEngine.entries.forEach { e ->
              DropdownMenuItem(
                text = { Text(stringResource(e.titleRes)) },
                onClick = {
                  prefs.translationEngine.set(e)
                  engineMenuExpanded = false
                },
              )
            }
          }
        }

        // 目标语言选择
        ExposedDropdownMenuBox(
          expanded = langMenuExpanded && !isTranslating,
          onExpandedChange = { if (!isTranslating) langMenuExpanded = it },
        ) {
          OutlinedTextField(
            value = translationLabel(targetLang),
            onValueChange = {},
            readOnly = true,
            enabled = !isTranslating,
            label = { Text(stringResource(R.string.pref_translation_target_language_title)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langMenuExpanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(),
          )
          ExposedDropdownMenu(
            expanded = langMenuExpanded && !isTranslating,
            onDismissRequest = { langMenuExpanded = false },
          ) {
            TRANSLATION_LANGUAGES.forEach { (code, label) ->
              DropdownMenuItem(
                text = { Text(label) },
                onClick = {
                  prefs.translationTargetLanguage.set(code)
                  langMenuExpanded = false
                },
              )
            }
          }
        }

        if (engine == SubtitlesPreferences.TranslationEngine.MlKit && !isTranslating) {
          Text(
            text = stringResource(R.string.translate_language_pack_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
          )
        }

        if (isTranslating) {
          LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth(),
          )
          Text(
            text = stringResource(
              R.string.translate_progress,
              (progress * 100).toInt(),
              100,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
          )
        }

        errorMsg?.let {
          Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(onClick = onDismissRequest, enabled = !isTranslating) {
            Text(stringResource(R.string.generic_cancel))
          }
          Spacer(Modifier.width(8.dp))
          Button(
            enabled = !isTranslating,
            onClick = {
              errorMsg = null
              viewModel.translateCurrentSubtitle(
                targetLang = targetLang,
                engine = engine.name.uppercase(),
              ) { result ->
                result.fold(
                  onSuccess = { uri ->
                    onSubtitleReady(uri)
                    onDismissRequest()
                  },
                  onFailure = { errorMsg = it.message ?: "Translation failed" },
                )
              }
            },
          ) {
            Text(stringResource(R.string.translate_start))
          }
        }
      }
    }
  }
}

/** ML Kit 支持语言的一小部分常用子集（完整覆盖可后续扩展）。 */
private val TRANSLATION_LANGUAGES: List<Pair<String, String>> = listOf(
  "zh" to "Chinese (Simplified)",
  "zh-TW" to "Chinese (Traditional)",
  "en" to "English",
  "ja" to "Japanese",
  "ko" to "Korean",
  "fr" to "French",
  "de" to "German",
  "es" to "Spanish",
  "ru" to "Russian",
  "pt" to "Portuguese",
  "it" to "Italian",
  "ar" to "Arabic",
  "hi" to "Hindi",
  "th" to "Thai",
  "vi" to "Vietnamese",
  "tr" to "Turkish",
  "id" to "Indonesian",
  "ms" to "Malay",
)

private fun translationLabel(code: String): String =
  TRANSLATION_LANGUAGES.firstOrNull { it.first == code }?.second ?: code
