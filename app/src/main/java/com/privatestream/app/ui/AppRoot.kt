package com.privatestream.app.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.ui.home.HomeScreen
import com.privatestream.app.ui.library.LibraryScreen
import com.privatestream.app.ui.player.MiniPlayerHeight
import com.privatestream.app.ui.player.PlayerViewModel
import com.privatestream.app.ui.player.VideoPlayerSheet
import com.privatestream.app.ui.search.SearchScreen
import com.privatestream.app.ui.subscriptions.SubscriptionsScreen
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val SUBSCRIPTIONS = "subscriptions"
    const val LIBRARY = "library"
    const val SEARCH = "search"
}

private data class TabItem(val route: String, val label: String, val icon: ImageVector)

private val Tabs = listOf(
    TabItem(Routes.HOME, "Home", Icons.Default.Home),
    TabItem(Routes.SUBSCRIPTIONS, "Subscriptions", Icons.Default.Subscriptions),
    TabItem(Routes.LIBRARY, "Library", Icons.Default.VideoLibrary)
)

@Composable
fun AppRoot(playerViewModel: PlayerViewModel = hiltViewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val playerVisible = playerState.video != null

    // 1f = full-screen player, 0f = mini-player above the nav bar. Hoisted so opening a video
    // from any screen animates the same value the drag gestures drive.
    val expansion = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }

    val openVideo: (VideoItem) -> Unit = { video ->
        playerViewModel.open(video)
        scope.launch {
            expansion.animateTo(1f, spring(stiffness = Spring.StiffnessMediumLow))
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                NavigationBar(modifier = Modifier.onSizeChanged { bottomBarHeightPx = it.height }) {
                    Tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                // Keep the last list item clear of the docked mini-player.
                modifier = Modifier
                    .padding(padding)
                    .padding(bottom = if (playerVisible) MiniPlayerHeight else 0.dp),
                enterTransition = { fadeIn(tween(150)) },
                exitTransition = { fadeOut(tween(100)) },
                popEnterTransition = { fadeIn(tween(150)) },
                popExitTransition = { fadeOut(tween(100)) }
            ) {
                composable(Routes.HOME) {
                    HomeScreen(
                        onOpenVideo = openVideo,
                        onSearchClick = { navController.navigate(Routes.SEARCH) }
                    )
                }
                composable(Routes.SUBSCRIPTIONS) { SubscriptionsScreen(onOpenVideo = openVideo) }
                composable(Routes.LIBRARY) { LibraryScreen(onOpenVideo = openVideo) }
                composable(
                    route = Routes.SEARCH,
                    // The search icon "expands" into the search bar.
                    enterTransition = {
                        fadeIn(tween(180)) + expandVertically(tween(220), expandFrom = Alignment.Top)
                    },
                    exitTransition = { fadeOut(tween(120)) },
                    popEnterTransition = { fadeIn(tween(120)) },
                    popExitTransition = {
                        fadeOut(tween(150)) + shrinkVertically(tween(200), shrinkTowards = Alignment.Top)
                    }
                ) {
                    SearchScreen(
                        onBack = { navController.popBackStack() },
                        onOpenVideo = openVideo
                    )
                }
            }
        }

        if (playerVisible) {
            VideoPlayerSheet(
                expansion = expansion,
                bottomBarHeightPx = bottomBarHeightPx,
                state = playerState,
                playback = playerViewModel.playback,
                onClose = {
                    playerViewModel.close()
                    scope.launch { expansion.snapTo(0f) }
                },
                onOpenRelated = openVideo,
                onToggleSubscribe = playerViewModel::toggleSubscribe,
                onToggleWatchLater = playerViewModel::toggleWatchLater,
                onToggleFavorite = playerViewModel::toggleFavorite,
                onRetry = playerViewModel::retry
            )
        }
    }
}
