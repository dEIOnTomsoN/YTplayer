package com.privatestream.app.ui.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.privatestream.app.domain.model.SearchResult
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.ui.components.ChannelRow
import com.privatestream.app.ui.components.ErrorState
import com.privatestream.app.ui.components.LoadingBox
import com.privatestream.app.ui.components.VideoCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenVideo: (VideoItem) -> Unit,
    viewModel: SearchViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val suggestions by viewModel.suggestions.collectAsStateWithLifecycle()
    val subscribed by viewModel.subscribedUrls.collectAsStateWithLifecycle()

    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        if (state.submitted == null) focusRequester.requestFocus()
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
        // ---- Instant search bar ----
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            TextField(
                value = state.query,
                onValueChange = viewModel::onQueryChange,
                placeholder = { Text("Search videos and channels") },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                trailingIcon = {
                    if (state.query.isNotEmpty()) {
                        IconButton(onClick = {
                            viewModel.onQueryChange("")
                            focusRequester.requestFocus()
                        }) { Icon(Icons.Default.Close, contentDescription = "Clear") }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    viewModel.submit()
                    keyboard?.hide()
                }),
                modifier = Modifier.weight(1f).focusRequester(focusRequester)
            )
        }

        val showResults = state.submitted != null && !state.isEditing

        when {
            !showResults && state.query.isBlank() -> HistorySection(
                history = history,
                onPick = { viewModel.submit(it); keyboard?.hide() },
                onRemove = viewModel::removeHistory,
                onClear = viewModel::clearHistory
            )
            !showResults -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                item(key = "literal") {
                    SuggestionRow(state.query.trim()) { viewModel.submit(); keyboard?.hide() }
                }
                items(suggestions.filterNot { it.equals(state.query.trim(), true) }, key = { "s:$it" }) { s ->
                    SuggestionRow(s) { viewModel.submit(s); keyboard?.hide() }
                }
            }
            state.isLoading -> LoadingBox()
            state.error != null && state.results.isEmpty() ->
                ErrorState(state.error!!, onRetry = { viewModel.submit(state.submitted.orEmpty()) })
            state.results.isEmpty() ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No results for \"${state.submitted}\"", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            else -> ResultsList(state, subscribed, viewModel, onOpenVideo)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HistorySection(
    history: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit
) {
    if (history.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Search history is empty", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Recent searches", style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = onClear) { Text("Clear all") }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            history.forEach { query ->
                InputChip(
                    selected = false,
                    onClick = { onPick(query) },
                    label = { Text(query) },
                    trailingIcon = {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Remove $query",
                            modifier = Modifier.clickable { onRemove(query) }
                        )
                    }
                )
            }
        }
    }
}

@Composable
private fun SuggestionRow(text: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text) },
        leadingContent = { Icon(Icons.Default.Search, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick)
    )
}

@Composable
private fun ResultsList(
    state: SearchUiState,
    subscribed: Set<String>,
    viewModel: SearchViewModel,
    onOpenVideo: (VideoItem) -> Unit
) {
    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, state.results.size) {
        if (nearEnd) viewModel.loadMore()
    }

    LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
        items(state.results, key = { it.stableKey() }) { result ->
            when (result) {
                is SearchResult.Video ->
                    VideoCard(video = result.video, onClick = { onOpenVideo(result.video) })
                is SearchResult.Channel -> ChannelRow(
                    channel = result.channel,
                    subscribed = result.channel.url in subscribed,
                    onToggleSubscribe = { viewModel.toggleSubscribe(result.channel) }
                )
            }
        }
        if (state.isLoadingMore) {
            item(key = "loading-more") {
                Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}
