package com.privatestream.app.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privatestream.app.data.local.entity.SavedListType
import com.privatestream.app.data.local.entity.SavedVideoEntity
import com.privatestream.app.data.local.entity.WatchHistoryEntity
import com.privatestream.app.data.repository.LibraryRepository
import com.privatestream.app.domain.model.VideoItem
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A library row: the video plus watch progress (history only). */
data class LibraryEntry(val video: VideoItem, val progress: Float? = null)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val library: LibraryRepository
) : ViewModel() {

    val history: StateFlow<List<LibraryEntry>> = library.observeHistory(50)
        .map { list -> list.map { it.toEntry() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val watchLater: StateFlow<List<LibraryEntry>> = library.observeSaved(SavedListType.WATCH_LATER)
        .map { list -> list.map { LibraryEntry(it.toVideoItem()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val favorites: StateFlow<List<LibraryEntry>> = library.observeSaved(SavedListType.FAVORITE)
        .map { list -> list.map { LibraryEntry(it.toVideoItem()) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    fun clearHistory() { viewModelScope.launch { library.clearHistory() } }

    fun import(uri: Uri) {
        viewModelScope.launch {
            val result = library.importSubscriptions(uri)
            _message.value = result
        }
    }

    fun clearMessage() = _message.update { null }
}

private fun WatchHistoryEntity.toEntry() = LibraryEntry(
    video = VideoItem(
        url = videoUrl,
        title = title,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationMs / 1000L,
        channelName = channelName,
        channelUrl = null,
        channelAvatarUrl = null,
        viewCount = -1L,
        uploadedText = null,
        isLive = false,
        isShort = false
    ),
    progress = if (durationMs > 0) (lastPositionMs.toFloat() / durationMs).coerceIn(0f, 1f) else null
)

private fun SavedVideoEntity.toVideoItem() = VideoItem(
    url = videoUrl,
    title = title,
    thumbnailUrl = thumbnailUrl,
    durationSeconds = durationMs / 1000L,
    channelName = channelName,
    channelUrl = null,
    channelAvatarUrl = null,
    viewCount = -1L,
    uploadedText = null,
    isLive = false,
    isShort = false
)
