package com.viceren.tplayer.ui.preferences

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.zhanghai.compose.preference.ProvidePreferenceLocals
import me.zhanghai.compose.preference.ProvidePreferenceTheme
import me.zhanghai.compose.preference.preferenceTheme

/**
 * Applies a compact, flat preference theme matching the NeoPlayer settings style:
 * no cards, tighter row padding and smaller typography.
 */
@Composable
fun ProvideFlatPreferenceTheme(content: @Composable () -> Unit) {
  ProvidePreferenceLocals {
    ProvidePreferenceTheme(
      theme = preferenceTheme(
        categoryPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        categoryColor = MaterialTheme.colorScheme.primary,
        categoryTextStyle = MaterialTheme.typography.titleSmall,
        padding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        horizontalSpacing = 16.dp,
        verticalSpacing = 2.dp,
        disabledOpacity = 0.38f,
        iconContainerMinWidth = 40.dp,
        iconColor = MaterialTheme.colorScheme.secondary,
        titleColor = MaterialTheme.colorScheme.onSurface,
        titleTextStyle = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        summaryColor = MaterialTheme.colorScheme.onSurfaceVariant,
        summaryTextStyle = MaterialTheme.typography.bodySmall,
        dividerHeight = 1.dp,
      ),
    ) {
      content()
    }
  }
}

/**
 * A flat container for grouping related preferences, matching the NeoPlayer settings style.
 */
@Composable
fun PreferenceCard(
  modifier: Modifier = Modifier,
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(
    modifier = modifier.fillMaxWidth(),
  ) {
    content()
  }
}

/**
 * A divider to separate preferences within a section.
 */
@Composable
fun PreferenceDivider(
  modifier: Modifier = Modifier,
) {
  HorizontalDivider(
    modifier = modifier.padding(horizontal = 20.dp),
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
  )
}

/**
 * A section header for preferences, displayed between flat lists.
 */
@Composable
fun PreferenceSectionHeader(
  title: String,
  modifier: Modifier = Modifier,
) {
  Text(
    text = title,
    style = MaterialTheme.typography.titleSmall,
    fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.primary,
    modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp),
  )
}
