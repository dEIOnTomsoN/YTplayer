package com.privatestream.app.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.ui.components.AvatarImage
import com.privatestream.app.ui.components.LoadingBox
import com.privatestream.app.ui.components.VideoCard
import com.privatestream.app.ui.util.formatViews

/** Scrollable area under the video in the expanded sheet: title, actions, description, related. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerDetails(
    state: PlayerUiState,
    onToggleSubscribe: () -> Unit,
    onToggleWatchLater: () -> Unit,
    onToggleFavorite: () -> Unit,
    onOpenRelated: (VideoItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val details = state.details
    val video = state.video
    val title = details?.title ?: video?.title.orEmpty()
    val channelName = details?.channelName ?: video?.channelName.orEmpty()
    val channelAvatar = details?.channelAvatarUrl ?: video?.channelAvatarUrl
    val views = formatViews(details?.viewCount ?: video?.viewCount ?: -1L)
    val uploaded = details?.uploadedText ?: video?.uploadedText

    LazyColumn(
        modifier = modifier,
        contentPadding = WindowInsets.navigationBars.asPaddingValues()
    ) {
        item(key = "title") {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
            )
            Text(
                text = listOfNotNull(views, uploaded).joinToString(" \u00B7 "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        }

        item(key = "channel") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                AvatarImage(channelAvatar, channelName, 40.dp)
                Text(
                    text = channelName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.isSubscribed) {
                    FilledTonalButton(onClick = onToggleSubscribe) { Text("Subscribed") }
                } else {
                    Button(onClick = onToggleSubscribe) { Text("Subscribe") }
                }
            }
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = state.isWatchLater,
                    onClick = onToggleWatchLater,
                    label = { Text("Watch later") },
                    leadingIcon = { Icon(Icons.Default.WatchLater, contentDescription = null) }
                )
                FilterChip(
                    selected = state.isFavorite,
                    onClick = onToggleFavorite,
                    label = { Text("Favorite") },
                    leadingIcon = {
                        Icon(
                            if (state.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = null
                        )
                    }
                )
            }
        }

        val description = details?.description.orEmpty()
        if (description.isNotBlank()) {
            item(key = "description") {
                var expanded by remember(details?.url) { mutableStateOf(false) }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .clickable { expanded = !expanded }
                ) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        if (state.isLoading) item(key = "loading") { LoadingBox(Modifier.padding(32.dp)) }

        val related = details?.related.orEmpty().filterNot { it.isShort }.distinctBy { it.url }
        if (related.isNotEmpty()) {
            item(key = "upnext") {
                Text(
                    "Up next",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp)
                )
            }
            items(related, key = { "r:" + it.url }) { item ->
                VideoCard(video = item, onClick = { onOpenRelated(item) })
            }
        }
    }
}
