package com.viceren.tplayer.ui.browser

import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.viceren.tplayer.presentation.Screen
import com.viceren.tplayer.ui.browser.folderlist.FolderListScreen
import com.viceren.tplayer.ui.browser.networkstreaming.NetworkStreamingScreen
import com.viceren.tplayer.ui.browser.playlist.PlaylistScreen
import com.viceren.tplayer.ui.browser.recentlyplayed.RecentlyPlayedScreen
import com.viceren.tplayer.ui.browser.selection.SelectionManager
import com.viceren.tplayer.ui.preferences.PreferencesScreen
import com.viceren.tplayer.ui.utils.LocalBackStack
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable

/** Width breakpoint (dp) at which the navigation switches from bottom bar to rail. */
private const val WIDE_LAYOUT_BREAKPOINT_DP = 600

private data class MainTab(
  val label: String,
  val icon: ImageVector,
)

private val mainTabs = listOf(
  MainTab("视频", Icons.Filled.Home),
  MainTab("最近", Icons.Filled.History),
  MainTab("播放列表", Icons.AutoMirrored.Filled.PlaylistPlay),
  MainTab("网络", Icons.Filled.Language),
  MainTab("我的", Icons.Filled.AccountCircle),
)

@Serializable
object MainScreen : Screen {
  // Use a companion object to store state more persistently
  private var persistentSelectedTab: Int = 0

  // Shared state that can be updated by FileSystemBrowserScreen
  @Volatile
  private var isInSelectionModeShared: Boolean = false  // Controls FAB visibility

  @Volatile
  private var shouldHideNavigationBar: Boolean = false  // Controls navigation bar visibility

  @Volatile
  private var isBrowserBottomBarVisible: Boolean = false  // Tracks browser bottom bar visibility

  @Volatile
  private var sharedVideoSelectionManager: Any? = null

  // Check if the selection contains only videos and update navigation bar visibility accordingly
  @Volatile
  private var onlyVideosSelected: Boolean = false

  // Track when permission denied screen is showing to hide FAB
  @Volatile
  private var isPermissionDenied: Boolean = false

  /**
   * Update selection state and navigation bar visibility
   * This method should be called whenever selection changes
   */
  fun updateSelectionState(
    isInSelectionMode: Boolean,
    isOnlyVideosSelected: Boolean,
    selectionManager: Any?
  ) {
    this.isInSelectionModeShared = isInSelectionMode
    this.onlyVideosSelected = isOnlyVideosSelected
    this.sharedVideoSelectionManager = selectionManager

    // Only hide navigation bar when videos are selected AND in selection mode
    // This fixes the issue where bottom bar disappears when only videos are selected
    this.shouldHideNavigationBar = isInSelectionMode && isOnlyVideosSelected
  }

  /**
   * Update permission state to control FAB visibility
   */
  fun updatePermissionState(isDenied: Boolean) {
    this.isPermissionDenied = isDenied
  }

  /**
   * Get current permission denied state
   */
  fun getPermissionDeniedState(): Boolean = isPermissionDenied

  /**
   * Update bottom navigation bar visibility based on floating bottom bar state
   */
  fun updateBottomBarVisibility(shouldShow: Boolean) {
    // Hide bottom navigation when floating bottom bar is visible
    this.shouldHideNavigationBar = !shouldShow
  }

  @Composable
  @SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
  override fun Content() {
    var selectedTab by remember {
      mutableIntStateOf(persistentSelectedTab)
    }

    val density = LocalDensity.current
    val backstack = LocalBackStack.current

    // Adaptive layout: compact devices use a floating bottom bar,
    // medium/expanded devices (tablets, unfolded foldables, landscape) use a navigation rail.
    val configuration = LocalConfiguration.current
    val isWideLayout = configuration.screenWidthDp >= WIDE_LAYOUT_BREAKPOINT_DP

    // Shared state (across the app)
    val isInSelectionMode = remember { mutableStateOf(isInSelectionModeShared) }
    val hideNavigationBar = remember { mutableStateOf(shouldHideNavigationBar) }
    val videoSelectionManager = remember { mutableStateOf<SelectionManager<*, *>?>(sharedVideoSelectionManager as? SelectionManager<*, *>) }

    // Check for state changes to ensure UI updates
    LaunchedEffect(Unit) {
      while (true) {
        // Update FAB visibility state
        if (isInSelectionMode.value != isInSelectionModeShared) {
          isInSelectionMode.value = isInSelectionModeShared
          android.util.Log.d("MainScreen", "Selection mode changed to: $isInSelectionModeShared")
        }

        // Update navigation bar visibility state - now considers if only videos are selected
        if (hideNavigationBar.value != shouldHideNavigationBar) {
          hideNavigationBar.value = shouldHideNavigationBar
          android.util.Log.d("MainScreen", "Navigation bar visibility changed to: ${!shouldHideNavigationBar}, onlyVideosSelected: $onlyVideosSelected")
        }

        // Update selection manager
        val currentManager = sharedVideoSelectionManager as? SelectionManager<*, *>
        if (videoSelectionManager.value != currentManager) {
          videoSelectionManager.value = currentManager
        }

        // Minimal delay for polling
        delay(16) // Roughly matches a frame at 60fps for responsive updates
      }
    }

    // Update persistent state whenever tab changes
    LaunchedEffect(selectedTab) {
      android.util.Log.d("MainScreen", "selectedTab changed to: $selectedTab (was ${persistentSelectedTab})")
      persistentSelectedTab = selectedTab
    }

    val onTabSelected: (Int) -> Unit = { index ->
      if (index == 4) {
        // "我的" opens settings, keeping the current tab as the return target
        backstack.add(PreferencesScreen)
      } else {
        selectedTab = index
      }
    }

    val contentBottomPadding = if (isWideLayout) 24.dp else 120.dp

    val tabContent: @Composable (Int) -> Unit = { targetTab ->
      CompositionLocalProvider(
        LocalNavigationBarHeight provides contentBottomPadding
      ) {
        when (targetTab) {
          0 -> FolderListScreen.Content()
          1 -> RecentlyPlayedScreen.Content()
          2 -> PlaylistScreen.Content()
          3 -> NetworkStreamingScreen.Content()
        }
      }
    }

    if (isWideLayout) {
      Row(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(
          visible = !hideNavigationBar.value,
          enter = slideInHorizontally(
            animationSpec = tween(durationMillis = 300),
            initialOffsetX = { fullWidth -> -fullWidth }
          ),
          exit = slideOutHorizontally(
            animationSpec = tween(durationMillis = 300),
            targetOffsetX = { fullWidth -> -fullWidth }
          )
        ) {
          NeoNavigationRail(
            selectedTab = selectedTab,
            onTabSelected = onTabSelected,
          )
        }

        Box(
          modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
        ) {
          AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
              val slideDistance = with(density) { 48.dp.roundToPx() }
              val animationDuration = 250

              if (targetState > initialState) {
                (slideInHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  initialOffsetX = { slideDistance }
                ) + fadeIn(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing)
                )) togetherWith (slideOutHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  targetOffsetX = { -slideDistance }
                ) + fadeOut(
                  animationSpec = tween(animationDuration / 2, easing = FastOutSlowInEasing)
                ))
              } else {
                (slideInHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  initialOffsetX = { -slideDistance }
                ) + fadeIn(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing)
                )) togetherWith (slideOutHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  targetOffsetX = { slideDistance }
                ) + fadeOut(
                  animationSpec = tween(animationDuration / 2, easing = FastOutSlowInEasing)
                ))
              }
            },
            label = "tab_animation"
          ) { targetTab ->
            tabContent(targetTab)
          }
        }
      }
    } else {
      Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
          AnimatedVisibility(
            visible = !hideNavigationBar.value,
            enter = slideInVertically(
              animationSpec = tween(durationMillis = 300),
              initialOffsetY = { fullHeight -> fullHeight }
            ),
            exit = slideOutVertically(
              animationSpec = tween(durationMillis = 300),
              targetOffsetY = { fullHeight -> fullHeight }
            )
          ) {
            NeoFloatingNavigationBar(
              selectedTab = selectedTab,
              onTabSelected = onTabSelected,
            )
          }
        }
      ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {
          AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
              val slideDistance = with(density) { 48.dp.roundToPx() }
              val animationDuration = 250

              if (targetState > initialState) {
                (slideInHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  initialOffsetX = { slideDistance }
                ) + fadeIn(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing)
                )) togetherWith (slideOutHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  targetOffsetX = { -slideDistance }
                ) + fadeOut(
                  animationSpec = tween(animationDuration / 2, easing = FastOutSlowInEasing)
                ))
              } else {
                (slideInHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  initialOffsetX = { -slideDistance }
                ) + fadeIn(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing)
                )) togetherWith (slideOutHorizontally(
                  animationSpec = tween(animationDuration, easing = FastOutSlowInEasing),
                  targetOffsetX = { slideDistance }
                ) + fadeOut(
                  animationSpec = tween(animationDuration / 2, easing = FastOutSlowInEasing)
                ))
              }
            },
            label = "tab_animation"
          ) { targetTab ->
            tabContent(targetTab)
          }
        }
      }
    }
  }
}

/**
 * NeoPlayer-style floating pill navigation bar used on compact screens.
 */
@Composable
private fun NeoFloatingNavigationBar(
  selectedTab: Int,
  onTabSelected: (Int) -> Unit,
) {
  Box(
    modifier = Modifier
      .fillMaxWidth()
      .navigationBarsPadding()
      .padding(horizontal = 16.dp, vertical = 10.dp)
  ) {
    Surface(
      modifier = Modifier.fillMaxWidth(),
      shape = CircleShape,
      color = MaterialTheme.colorScheme.surfaceContainerHigh,
      tonalElevation = 3.dp,
      shadowElevation = 8.dp,
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .height(72.dp)
          .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        mainTabs.forEachIndexed { index, tab ->
          val selected = index == selectedTab
          Column(
            modifier = Modifier
              .weight(1f)
              .clip(CircleShape)
              .selectable(selected = selected, role = Role.Tab, onClick = { onTabSelected(index) })
              .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(
              modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(
                  if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                ),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = tab.icon,
                contentDescription = tab.label,
                modifier = Modifier.size(22.dp),
                tint = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = tab.label,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
              color = if (selected) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
            )
          }
        }
      }
    }
  }
}

/**
 * NeoPlayer-style navigation rail used on medium/expanded screens.
 */
@Composable
private fun NeoNavigationRail(
  selectedTab: Int,
  onTabSelected: (Int) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxHeight()
      .width(88.dp)
      .statusBarsPadding()
      .navigationBarsPadding()
      .padding(vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
      modifier = Modifier
        .size(44.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.primaryContainer),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Filled.PlayArrow,
        contentDescription = null,
        modifier = Modifier.size(26.dp),
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
      )
    }

    // Push the navigation items to the bottom-left for easier one-handed reach
    Spacer(modifier = Modifier.weight(1f))
    Spacer(modifier = Modifier.height(16.dp))

    mainTabs.forEachIndexed { index, tab ->
      val selected = index == selectedTab
      Box(
        modifier = Modifier
          .size(48.dp)
          .clip(CircleShape)
          .background(
            if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
          )
          .selectable(selected = selected, role = Role.Tab, onClick = { onTabSelected(index) }),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = tab.icon,
          contentDescription = tab.label,
          modifier = Modifier.size(24.dp),
          tint = if (selected) MaterialTheme.colorScheme.onPrimary
          else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
    }
  }
}

// CompositionLocal for navigation bar height
val LocalNavigationBarHeight = compositionLocalOf { 0.dp }
