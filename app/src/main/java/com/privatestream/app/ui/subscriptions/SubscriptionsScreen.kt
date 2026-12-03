package com.privatestream.app.ui.subscriptions

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.ui.components.AvatarImage
import com.privatestream.app.ui.components.LoadingBox
import com.privatestream.app.ui.components.VideoCard
import com.privatestream.app.ui.components.rememberSubscriptionFilePicker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubscriptionsScreen(
    onOpenVideo: (VideoItem) -> Unit,
    viewModel: SubscriptionsViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickFile = rememberSubscriptionFilePicker { viewModel.import(it) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Subscriptions") },
                actions = {
                    IconButton(onClick = pickFile) {
                        Icon(Icons.Default.FileUpload, contentDescription = "Import subscriptions")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        if (state.channels.isEmpty()) {
            EmptySubscriptions(onImport = pickFile, modifier = Modifier.padding(padding))
        } else {
            PullToRefreshBox(
                isRefreshing = state.isLoading && state.feed.isNotEmpty(),
                onRefresh = viewModel::refresh,
                modifier = Modifier.padding(padding).fillMaxSize()
            ) {
                LazyColumn(contentPadding = PaddingValues(bottom = 8.dp)) {
                    item(key = "channels") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(state.channels, key = { it.channelUrl }) { channel ->
                                val selected = channel.channelUrl == state.selectedChannelUrl
                                Column(
                                    modifier = Modifier
                                        .width(72.dp)
                                        .clickable { viewModel.selectChannel(channel.channelUrl) },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    AvatarImage(
                                        url = channel.avatarUrl,
                                        name = channel.name,
                                        size = 56.dp,
                                        modifier = if (selected) {
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                        } else Modifier
                                    )
                                    Text(
                                        text = channel.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                }
                            }
                        }
                    }

                    val feed = state.visibleFeed
                    when {
                        state.isLoading && feed.isEmpty() ->
                            item(key = "loading") { LoadingBox(Modifier.padding(48.dp)) }
                        feed.isEmpty() ->
                            item(key = "empty") {
                                Text(
                                    text = state.error ?: "No recent videos.",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth().padding(32.dp)
                                )
                            }
                        else -> items(feed, key = { it.video.url }) { entry ->
                            VideoCard(video = entry.video, onClick = { onOpenVideo(entry.video) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptySubscriptions(onImport: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("No subscriptions yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Subscribe from search results or the player, or import subscriptions.csv / subscriptions.json from Google Takeout. Everything stays on this device.",
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        Button(onClick = onImport) { Text("Import from file") }
    }
}
