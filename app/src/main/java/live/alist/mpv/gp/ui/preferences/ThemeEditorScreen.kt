package live.alist.mpv.gp.ui.preferences

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import live.alist.mpv.gp.R
import live.alist.mpv.gp.preferences.ThemeEditorPreferences
import live.alist.mpv.gp.preferences.preference.collectAsState
import live.alist.mpv.gp.presentation.Screen
import live.alist.mpv.gp.ui.utils.LocalBackStack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import me.zhanghai.compose.preference.Preference
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import me.zhanghai.compose.preference.SwitchPreference
import org.json.JSONObject
import org.koin.compose.koinInject

/**
 * Theme editor (P2-5).
 *
 * Lets the user override the accent colors used by the bundled themes with
 * custom primary / secondary / tertiary colors, and export or import the whole
 * palette as a JSON file so it can be shared or restored later.
 */
@Serializable
object ThemeEditorScreen : Screen {
  private val presetColors = listOf(
    0xFF6750A4, 0xFFD0BCFF, 0xFF7C4DFF, 0xFF3F51B5, 0xFF2196F3,
    0xFF00BCD4, 0xFF009688, 0xFF4CAF50, 0xFF8BC34A, 0xFFFFC107,
    0xFFFF9800, 0xFFFF5722, 0xFFF44336, 0xFFE91E63, 0xFF9C27B0,
    0xFF607D8B, 0xFF424242, 0xFFD4AF37,
  ).map { Color(it) }

  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backStack = LocalBackStack.current
    val prefs = koinInject<ThemeEditorPreferences>()
    val scope = rememberCoroutineScope()

    val enabled by prefs.enabled.collectAsState()
    val primary by prefs.primaryColor.collectAsState()
    val secondary by prefs.secondaryColor.collectAsState()
    val tertiary by prefs.tertiaryColor.collectAsState()

    val exportLauncher =
      rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
      ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
          prefs.exportTo(uri).fold(
            onSuccess = {
              Toast.makeText(context, R.string.pref_theme_editor_exported, Toast.LENGTH_SHORT).show()
            },
            onFailure = {
              Toast.makeText(context, "Export failed: ${it.message}", Toast.LENGTH_LONG).show()
            },
          )
        }
      }

    val importLauncher =
      rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
      ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
          prefs.importFrom(uri).fold(
            onSuccess = {
              Toast.makeText(context, R.string.pref_theme_editor_imported, Toast.LENGTH_SHORT).show()
            },
            onFailure = {
              Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_LONG).show()
            },
          )
        }
      }

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = stringResource(R.string.pref_theme_editor_title),
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.ExtraBold,
              color = MaterialTheme.colorScheme.primary,
            )
          },
          navigationIcon = {
            IconButton(onClick = backStack::removeLastOrNull) {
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
      ProvidePreferenceLocals {
        LazyColumn(
          modifier =
            Modifier
              .fillMaxSize()
              .padding(padding),
        ) {
          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_theme_editor_category))
          }

          item {
            PreferenceCard {
              SwitchPreference(
                value = enabled,
                onValueChange = { prefs.enabled.set(it) },
                title = { Text(stringResource(R.string.pref_theme_editor_enabled_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_theme_editor_enabled_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
              )
            }
          }

          item {
            PreferenceCard {
              ColorRow(
                label = stringResource(R.string.pref_theme_editor_primary),
                selected = primary,
                enabled = enabled,
                onSelected = { prefs.primaryColor.set(it) },
              )
              PreferenceDivider()
              ColorRow(
                label = stringResource(R.string.pref_theme_editor_secondary),
                selected = secondary,
                enabled = enabled,
                onSelected = { prefs.secondaryColor.set(it) },
              )
              PreferenceDivider()
              ColorRow(
                label = stringResource(R.string.pref_theme_editor_tertiary),
                selected = tertiary,
                enabled = enabled,
                onSelected = { prefs.tertiaryColor.set(it) },
              )
              PreferenceDivider()
              // Live preview swatch
              Row(
                modifier =
                  Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  stringResource(R.string.pref_theme_editor_preview),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                listOf(primary, secondary, tertiary).forEach { color ->
                  Box(
                    modifier =
                      Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(color.toULong())),
                  )
                }
              }
            }
          }

          item {
            PreferenceSectionHeader(title = stringResource(R.string.pref_theme_editor_manage_category))
          }

          item {
            PreferenceCard {
              Preference(
                title = { Text(stringResource(R.string.pref_theme_editor_export_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_theme_editor_export_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                icon = {
                  Icon(
                    Icons.Outlined.FileUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                  )
                },
                onClick = { exportLauncher.launch("tplayer-theme.json") },
              )

              PreferenceDivider()

              Preference(
                title = { Text(stringResource(R.string.pref_theme_editor_import_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_theme_editor_import_summary),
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
                onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
              )

              PreferenceDivider()

              Preference(
                title = { Text(stringResource(R.string.pref_theme_editor_reset_title)) },
                summary = {
                  Text(
                    stringResource(R.string.pref_theme_editor_reset_summary),
                    color = MaterialTheme.colorScheme.outline,
                  )
                },
                icon = {
                  Icon(
                    Icons.Outlined.Restore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                  )
                },
                onClick = { prefs.resetToDefaults() },
              )
            }
          }
        }
      }
    }
  }

  @Composable
  private fun ColorRow(
    label: String,
    selected: Long,
    enabled: Boolean,
    onSelected: (Long) -> Unit,
  ) {
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        Box(
          modifier =
            Modifier
              .size(28.dp)
              .clip(CircleShape)
              .background(Color(selected.toULong()))
              .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
        )
      }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        presetColors.take(9).forEach { color ->
          val value = color.toArgb().toLong() and 0xFFFFFFFFL
          Box(
            modifier =
              Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(color)
                .border(
                  width = if (selected == value) 3.dp else 1.dp,
                  color =
                    if (selected == value) {
                      MaterialTheme.colorScheme.onSurface
                    } else {
                      MaterialTheme.colorScheme.outlineVariant
                    },
                  shape = CircleShape,
                )
                .clickable(enabled = enabled) { onSelected(value) },
          )
        }
      }
    }
  }
}

private fun Color.toArgb(): Int {
  val a = (alpha * 255).toInt() shl 24
  val r = (red * 255).toInt() shl 16
  val g = (green * 255).toInt() shl 8
  val b = (blue * 255).toInt()
  return a or r or g or b
}

private fun Long.toHexColor(): String = "#%08X".format(this)
