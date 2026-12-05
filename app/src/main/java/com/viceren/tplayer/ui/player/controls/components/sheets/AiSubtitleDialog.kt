package com.viceren.tplayer.ui.player.controls.components.sheets

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import `is`.xyz.mpv.MPVLib
import kotlinx.coroutines.launch
import com.viceren.tplayer.R
import com.viceren.tplayer.domain.ai.AiSubtitleModelManager
import com.viceren.tplayer.domain.ai.AiSubtitleModels
import com.viceren.tplayer.domain.ai.AiSubtitleService
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.ui.theme.spacing
import org.koin.compose.koinInject


/**
 * AI 语音转字幕对话框：模型选择（含下载进度）、输出格式、开始转写。
 */
@Composable
fun AiSubtitleDialog(
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = koinInject<SubtitlesPreferences>()
    val manager = koinInject<AiSubtitleModelManager>()
    val scope = rememberCoroutineScope()

    val selectedModelId by prefs.aiSubtitleModel.collectAsState()
    var format by remember { mutableStateOf(prefs.aiSubtitleFormat.get()) }
    val serviceState by AiSubtitleService.state.collectAsState()
    // 同步翻译开关：与大模型/在线翻译共用同一个偏好，转写时边出原文边出译文
    val translateDuring by prefs.translateDuringGeneration.collectAsState()
    val targetLang by prefs.translationTargetLanguage.collectAsState()
    var langMenuExpanded by remember { mutableStateOf(false) }
    val editEnabled = !serviceState.running

    var downloadingModelId by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var downloadedFlags by remember { mutableStateOf(mapOf<String, Boolean>()) }

    fun refreshFlags() {
        downloadedFlags = AiSubtitleModels.ALL.associate { it.id to manager.isDownloaded(it) }
    }
    LaunchedEffect(Unit) { refreshFlags() }

    // 服务完成 → 关闭对话框；成品字幕由播放器全局观察加载（对话框关闭也生效）
    LaunchedEffect(serviceState.resultUri) {
        if (serviceState.resultUri != null) onDismissRequest()
    }

    val rawMediaPath = remember { MPVLib.getPropertyString("path") ?: "" }
    val mediaPath = remember(rawMediaPath) {
        when {
            rawMediaPath.isBlank() -> ""
            rawMediaPath.startsWith("content://") ||
                rawMediaPath.startsWith("file://") ||
                rawMediaPath.startsWith("http://") ||
                rawMediaPath.startsWith("https://") ||
                rawMediaPath.startsWith("rtsp://") ||
                rawMediaPath.startsWith("rtmp://") ||
                rawMediaPath.startsWith("smb://") ||
                rawMediaPath.startsWith("ftp://") -> rawMediaPath
            rawMediaPath.startsWith("fd://") -> {
                // content:// 无法解析为真实路径时，播放器会使用 detach 后的 fd；
                // 同一进程内可通过 /proc/self/fd/<fd> 再次读取。
                val fd = rawMediaPath.removePrefix("fd://").substringBefore('/').toIntOrNull()
                if (fd != null) android.net.Uri.fromFile(java.io.File("/proc/self/fd/$fd")).toString() else ""
            }
            rawMediaPath.startsWith("/") -> android.net.Uri.fromFile(java.io.File(rawMediaPath)).toString()
            else -> rawMediaPath
        }
    }
    val mediaTitle = remember { MPVLib.getPropertyString("filename") ?: rawMediaPath }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.85f),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(MaterialTheme.spacing.medium)) {
                Text(
                    text = stringResource(R.string.ai_sub_dialog_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(MaterialTheme.spacing.small))

                // 模型列表
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(AiSubtitleModels.ALL) { model ->
                        val isSelected = model.id == selectedModelId
                        val isDownloaded = downloadedFlags[model.id] == true
                        val isDownloading = downloadingModelId == model.id
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable { prefs.aiSubtitleModel.set(model.id) },
                            shape = MaterialTheme.shapes.medium,
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = model.displayName,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (isDownloaded) {
                                        Text(
                                            text = stringResource(R.string.ai_sub_downloaded),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    } else {
                                        Text(
                                            text = "~${model.approxSizeMB}MB",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                                Text(
                                    text = model.hint,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!isDownloaded) {
                                    if (isDownloading) {
                                        LinearProgressIndicator(
                                            progress = { downloadProgress },
                                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                                        )
                                        Text(
                                            text = stringResource(
                                                R.string.ai_sub_downloading,
                                                model.displayName,
                                                (downloadProgress * 100).toInt()
                                            ),
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    } else {
                                        TextButton(
                                            enabled = downloadingModelId == null,
                                            onClick = {
                                                downloadError = null
                                                downloadingModelId = model.id
                                                downloadProgress = 0f
                                                scope.launch {
                                                    val result = manager.download(
                                                        model,
                                                        onProgress = { p -> downloadProgress = p },
                                                        onFileStart = { }
                                                    )
                                                    result.exceptionOrNull()?.let { e ->
                                                        downloadError = e.message ?: e.javaClass.simpleName
                                                    }
                                                    refreshFlags()
                                                    downloadingModelId = null
                                                }
                                            },
                                            modifier = Modifier.padding(top = 4.dp)
                                        ) {
                                            Icon(Icons.Default.Download, null)
                                            Spacer(Modifier.width(6.dp))
                                            Text(stringResource(R.string.ai_sub_download))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                (downloadError ?: serviceState.error)?.let { message ->
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                // 格式选择
                Text(
                    text = stringResource(R.string.ai_sub_format),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = MaterialTheme.spacing.small)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("srt", "ass", "vtt").forEach { f ->
                        FilterChip(
                            selected = format == f,
                            onClick = {
                                format = f
                                prefs.aiSubtitleFormat.set(f)
                            },
                            label = { Text(f.uppercase()) }
                        )
                    }
                }

                // 同步翻译：转写同时产出译文轨（Muum 式的转写+翻译一体开关）
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.pref_translate_during_generation),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = stringResource(R.string.pref_translate_during_generation_summary),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = translateDuring,
                        enabled = editEnabled,
                        onCheckedChange = { prefs.translateDuringGeneration.set(it) }
                    )
                }

                if (translateDuring) {
                    // 译文目标语言
                    ExposedDropdownMenuBox(
                        expanded = langMenuExpanded && editEnabled,
                        onExpandedChange = { if (editEnabled) langMenuExpanded = it }
                    ) {
                        OutlinedTextField(
                            value = translationLabel(targetLang),
                            onValueChange = {},
                            readOnly = true,
                            enabled = editEnabled,
                            label = { Text(stringResource(R.string.pref_translation_target_language_title)) },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = langMenuExpanded)
                            },
                            modifier = Modifier.fillMaxWidth().menuAnchor()
                        )
                        ExposedDropdownMenu(
                            expanded = langMenuExpanded && editEnabled,
                            onDismissRequest = { langMenuExpanded = false }
                        ) {
                            TRANSLATION_LANGUAGES.forEach { (code, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        prefs.translationTargetLanguage.set(code)
                                        langMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                // 服务状态 / 开始按钮
                if (serviceState.running) {
                    Text(
                        text = "${stringResource(R.string.ai_sub_running)} (${(serviceState.progress * 100).toInt()}%)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = MaterialTheme.spacing.small),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismissRequest) {
                        Text(stringResource(R.string.generic_cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        enabled = !serviceState.running && mediaPath.isNotBlank() &&
                            downloadedFlags[selectedModelId] == true,
                        onClick = {
                            val mediaUri = runCatching { android.net.Uri.parse(mediaPath) }.getOrNull()
                            // 从当前播放位置开始生成，避免“边播边转”时还要从 0 追进度
                            val posMs = ((MPVLib.getPropertyString("time-pos")?.toDoubleOrNull() ?: 0.0) * 1000).toLong()
                            val startMs = (posMs - 1_000L).coerceAtLeast(0L)
                            val intent = Intent(context, AiSubtitleService::class.java).apply {
                                action = AiSubtitleService.ACTION_GENERATE
                                putExtra(AiSubtitleService.EXTRA_VIDEO_URI, mediaPath)
                                putExtra(AiSubtitleService.EXTRA_START_MS, startMs)
                                putExtra(AiSubtitleService.EXTRA_MEDIA_TITLE, mediaTitle)
                                putExtra(AiSubtitleService.EXTRA_MODEL_ID, selectedModelId)
                                putExtra(AiSubtitleService.EXTRA_FORMAT, format)
                                if (mediaUri?.scheme == "content") {
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    data = mediaUri
                                }
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                context.startForegroundService(intent)
                            } else {
                                context.startService(intent)
                            }
                        }
                    ) {
                        Text(stringResource(R.string.ai_sub_start))
                    }
                }
            }
        }
    }
}