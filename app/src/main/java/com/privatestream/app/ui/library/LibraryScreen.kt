package com.privatestream.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.ui.components.CompactVideoRow
import com.privatestream.app.ui.components.rememberSubscriptionFilePicker

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    onOpenVideo: (VideoItem) -> Unit,
    viewModel: LibraryViewModel = hiltViewModel()
) {
    val history by viewModel.history.collectAsStateWithLifecycle()
    val watchLater by viewModel.watchLater.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val pickFile = rememberSubscriptionFilePicker { viewModel.import(it) }
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = { TopAppBar(title = { Text("Library") }) },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(modifier = Modifier.padding(padding)) {
            item(key = "import") {
                ListItem(
                    headlineContent = { Text("Import subscriptions") },
                    supportingContent = { Text("Google Takeout subscriptions.csv / .json, or a NewPipe export. Processed offline.") },
                    trailingContent = { OutlinedButton(onClick = pickFile) { Text("Choose file") } }
                )
                HorizontalDivider()
            }

            section(
                title = "History",
                entries = history,
                emptyText = "Videos you watch appear here.",
                onOpenVideo = onOpenVideo,
                action = { TextButton(onClick = viewModel::clearHistory) { Text("Clear") } }
            )
            section("Watch later", watchLater, "Save videos from the player.", onOpenVideo)
            section("Favorites", favorites, "Videos you favorite appear here.", onOpenVideo)
        }
    }
}

private fun LazyListScope.section(
    title: String,
    entries: List<LibraryEntry>,
    emptyText: String,
    onOpenVideo: (VideoItem) -> Unit,
    action: (@Composable () -> Unit)? = null
) {
    item(key = "h:$title") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (action != null && entries.isNotEmpty()) action()
        }
    }
    if (entries.isEmpty()) {
        item(key = "e:$title") {
            Text(
                emptyText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    } else {
        items(entries, key = { "$title:${it.video.url}" }) { entry ->
            CompactVideoRow(
                video = entry.video,
                progress = entry.progress,
                onClick = { onOpenVideo(entry.video) }
            )
        }
    }
}
