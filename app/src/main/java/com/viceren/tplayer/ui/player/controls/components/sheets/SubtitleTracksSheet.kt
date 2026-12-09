package com.viceren.tplayer.ui.player.controls.components.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.R
import com.viceren.tplayer.preferences.SubtitlesPreferences
import com.viceren.tplayer.preferences.preference.collectAsState
import com.viceren.tplayer.ui.player.TrackNode
import org.koin.compose.koinInject
import com.viceren.tplayer.ui.theme.spacing
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

sealed class SubtitleItem {
  data class Track(val node: TrackNode) : SubtitleItem()
  data class Header(val title: String) : SubtitleItem()
  object Divider : SubtitleItem()
}

@Composable
fun SubtitlesSheet(
  modifier: Modifier = Modifier,
  tracks: ImmutableList<TrackNode>,
  onToggleSubtitle: (Int) -> Unit,
  isSubtitleSelected: (Int) -> Boolean,
  onAddSubtitle: () -> Unit,
  onOpenSubtitleSettings: () -> Unit,
  onOpenSubtitleDelay: () -> Unit,
  onRemoveSubtitle: (Int) -> Unit,
  onOpenOnlineSearch: () -> Unit,
  onOpenAiSubtitle: () -> Unit = {},
  onOpenTranslation: () -> Unit = {},
  onToggleBilingual: () -> Unit = {},
  onToggleRealtime: () -> Unit = {},
  // 实时字幕当前是否在运行（用于胶囊高亮）
  isRealtimeRunning: Boolean = false,
  onDismissRequest: () -> Unit,
) {
  val items = remember(tracks) {
    val list = mutableListOf<SubtitleItem>()
    
    // Internal/Local tracks section
    val internal = tracks.filter { it.external != true }
    val external = tracks.filter { it.external == true }
    
    if (internal.isNotEmpty() || external.isNotEmpty()) {
        list.add(SubtitleItem.Header(if (internal.isNotEmpty()) "内嵌字幕" else "本地字幕"))
        list.addAll(internal.map { SubtitleItem.Track(it) })
        if (internal.isNotEmpty() && external.isNotEmpty()) {
          list.add(SubtitleItem.Header("外挂字幕"))
        }
        list.addAll(external.map { SubtitleItem.Track(it) })
    }

    list.toImmutableList()
  }

  GenericTracksSheet(
    tracks = items,
    onDismissRequest = onDismissRequest,
    header = {
      SubtitleSheetHeader(
        trackCount = tracks.size,
        onAddSubtitle = onAddSubtitle,
        onOpenOnlineSearch = onOpenOnlineSearch,
        onOpenAiSubtitle = onOpenAiSubtitle,
        onOpenTranslation = onOpenTranslation,
        onToggleBilingual = onToggleBilingual,
        onToggleRealtime = onToggleRealtime,
        isRealtimeRunning = isRealtimeRunning,
        onOpenSubtitleSettings = onOpenSubtitleSettings,
        onOpenSubtitleDelay = onOpenSubtitleDelay,
        onDismissRequest = onDismissRequest,
      )
    },
    track = { item ->
      when (item) {
        is SubtitleItem.Track -> {
          val track = item.node
          SubtitleTrackRow(
            title = getTrackTitle(track),
            isSelected = isSubtitleSelected(track.id),
            isExternal = track.external == true,
            onToggle = { onToggleSubtitle(track.id) },
            onRemove = { onRemoveSubtitle(track.id) },
          )
        }
        is SubtitleItem.Header -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.extraSmall),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        SubtitleItem.Divider -> {
            HorizontalDivider(
              modifier = Modifier.padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )
        }
      }
    },
    footer = {
      if (tracks.isEmpty()) {
        EmptySubtitlesState()
      } else {
        Spacer(modifier = Modifier.height(MaterialTheme.spacing.medium))
      }
    },
    modifier = modifier,
  )
}

/**
 * 字幕面板头部：标题栏 + 胶囊操作行，对齐 NeoPlayer 的字幕面板。
 */
@Composable
private fun SubtitleSheetHeader(
  trackCount: Int,
  onAddSubtitle: () -> Unit,
  onOpenOnlineSearch: () -> Unit,
  onOpenAiSubtitle: () -> Unit,
  onOpenTranslation: () -> Unit,
  onToggleBilingual: () -> Unit,
  onToggleRealtime: () -> Unit,
  isRealtimeRunning: Boolean = false,
  onOpenSubtitleSettings: () -> Unit,
  onOpenSubtitleDelay: () -> Unit,
  onDismissRequest: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.small),
  ) {
    // 标题栏
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = MaterialTheme.spacing.medium)
        .padding(top = MaterialTheme.spacing.extraSmall),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        Icons.Default.Subtitles,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(26.dp),
      )
      Spacer(Modifier.width(MaterialTheme.spacing.smaller))
      Text(
        text = stringResource(R.string.player_sheets_subtitles_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(Modifier.width(MaterialTheme.spacing.smaller))
      // 数量胶囊
      Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
      ) {
        Text(
          text = pluralStringResource(R.plurals.player_sheets_subtitles_count, trackCount, trackCount),
          style = MaterialTheme.typography.labelMedium,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
      Spacer(Modifier.weight(1f))
      IconButton(onClick = onOpenSubtitleSettings) {
        Icon(Icons.Default.Palette, contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      IconButton(onClick = onOpenSubtitleDelay) {
        Icon(Icons.Default.MoreTime, contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      IconButton(onClick = onDismissRequest) {
        Icon(Icons.Default.Close, contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurface)
      }
    }

    // 胶囊操作行
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = MaterialTheme.spacing.medium),
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      SubtitleChip(Icons.Default.Add, stringResource(R.string.player_sheets_add_ext_sub), onAddSubtitle)
      SubtitleChip(Icons.Default.Search, stringResource(R.string.player_sheets_online_subtitles), onOpenOnlineSearch)
      SubtitleChip(Icons.Default.AutoAwesome, stringResource(R.string.player_sheets_ai_subtitles), onOpenAiSubtitle)
      SubtitleChip(Icons.Default.GTranslate, stringResource(R.string.player_sheets_translate_subtitles), onOpenTranslation)
      val preferences = koinInject<SubtitlesPreferences>()
      val bilingualEnabled by preferences.bilingualSubtitlesEnabled.collectAsState()
      // 面板打开期间重组的次数有限，实时状态在每次重组时读一次即可
      var realtimeRunning by remember { mutableStateOf(false) }
      LaunchedEffect(isRealtimeRunning) {
        realtimeRunning = isRealtimeRunning
      }
      SubtitleChip(
        Icons.Default.Translate,
        stringResource(R.string.bilingual_toggle),
        onToggleBilingual,
        selected = bilingualEnabled,
      )
      SubtitleChip(
        Icons.Default.RecordVoiceOver,
        stringResource(R.string.realtime_toggle),
        onToggleRealtime,
        selected = realtimeRunning,
      )
      Spacer(Modifier.width(MaterialTheme.spacing.extraSmall))
    }

    Spacer(Modifier.height(MaterialTheme.spacing.extraSmall))
  }
}

@Composable
private fun SubtitleChip(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  selected: Boolean = false,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(50),
    color = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                   else MaterialTheme.colorScheme.onSurface,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
    ) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun EmptySubtitlesState() {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = MaterialTheme.spacing.larger),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
  ) {
    Icon(
      Icons.Default.SubtitlesOff,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
      modifier = Modifier.size(56.dp),
    )
    Text(
      text = stringResource(R.string.player_sheets_no_subtitles),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = stringResource(R.string.player_sheets_no_subtitles_hint),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
fun SubtitleTrackRow(
  title: String,
  isSelected: Boolean,
  isExternal: Boolean,
  onToggle: () -> Unit,
  onRemove: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onToggle)
      .heightIn(min = 52.dp)
      .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.extraSmall),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
  ) {
    Icon(
      Icons.Default.Subtitles,
      contentDescription = null,
      tint = if (isSelected) MaterialTheme.colorScheme.primary
      else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(22.dp),
    )
    Text(
      title,
      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
      color = if (isSelected) MaterialTheme.colorScheme.primary
      else MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (isExternal) {
      IconButton(onClick = onRemove) {
        Icon(
          Icons.Default.Delete,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    SelectionCircle(isSelected)
  }
}

/** 右侧圆形勾选指示（NeoPlayer 样式） */
@Composable
private fun SelectionCircle(selected: Boolean) {
  Box(
    modifier = Modifier
      .size(28.dp)
      .clip(CircleShape)
      .then(
        if (selected) {
          Modifier.background(MaterialTheme.colorScheme.primary)
        } else {
          Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)
        },
      ),
    contentAlignment = Alignment.Center,
  ) {
    if (selected) {
      Icon(
        Icons.Default.Check,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.size(18.dp),
      )
    }
  }
}
