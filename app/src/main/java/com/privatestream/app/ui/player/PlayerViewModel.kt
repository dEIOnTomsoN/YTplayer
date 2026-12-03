package com.privatestream.app.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.privatestream.app.core.Result
import com.privatestream.app.data.local.entity.SavedListType
import com.privatestream.app.data.repository.LibraryRepository
import com.privatestream.app.domain.model.StreamDetails
import com.privatestream.app.domain.model.VideoItem
import com.privatestream.app.domain.repository.StreamRepository
import com.privatestream.app.playback.PlaybackConnection
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

data class PlayerUiState(
    /** The video the sheet is about. Carries list metadata until [details] arrives. */
    val video: VideoItem? = null,
    val details: StreamDetails? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val isSubscribed: Boolean = false,
    val isWatchLater: Boolean = false,
    val isFavorite: Boolean = false
)

/**
 * Activity-scoped: owns "which video is open" and loads its streams. Actual playback state lives
 * in the service and is observed through [playback].
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val repository: StreamRepository,
    private val library: LibraryRepository,
    val playback: PlaybackConnection
) : ViewModel() {

    private data class Core(
        val video: VideoItem? = null,
        val details: StreamDetails? = null,
        val isLoading: Boolean = false,
        val error: String? = null
    )

    private val core = MutableStateFlow(Core())
    private var loadJob: Job? = null

    val uiState: StateFlow<PlayerUiState> = core
        .flatMapLatest { c ->
            val videoUrl = c.details?.url ?: c.video?.url
            val channelUrl = c.details?.channelUrl ?: c.video?.channelUrl
            combine(
                if (channelUrl == null) flowOf(false) else library.observeIsSubscribed(channelUrl),
                if (videoUrl == null) flowOf(false) else library.observeIsSaved(videoUrl, SavedListType.WATCH_LATER),
                if (videoUrl == null) flowOf(false) else library.observeIsSaved(videoUrl, SavedListType.FAVORITE)
            ) { subscribed, later, favorite ->
                PlayerUiState(c.video, c.details, c.isLoading, c.error, subscribed, later, favorite)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PlayerUiState())

    /** Re-opening the video that's already loaded does nothing here; the UI just expands the sheet. */
    fun open(video: VideoItem) {
        val current = core.value
        if (current.video?.url == video.url && current.details != null && current.error == null) return

        loadJob?.cancel()
        core.value = Core(video = video, isLoading = true)
        loadJob = viewModelScope.launch {
            when (val result = repository.getStreamDetails(video.url)) {
                is Result.Success -> {
                    val started = try {
                        playback.play(result.data)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                    core.update {
                        if (it.video?.url != video.url) it
                        else it.copy(
                            details = result.data,
                            isLoading = false,
                            error = if (started) null else "Couldn't start playback."
                        )
                    }
                }
                is Result.Failure -> core.update {
                    if (it.video?.url != video.url) it
                    else it.copy(isLoading = false, error = result.error.message)
                }
            }
        }
    }

    fun retry() {
        val video = core.value.video ?: return
        core.value = Core()
        open(video)
    }

    /** Mini-player X: stop playback, clear the notification, forget the video. */
    fun close() {
        loadJob?.cancel()
        playback.stop()
        core.value = Core()
    }

    fun toggleSubscribe() {
        val s = uiState.value
        val channelUrl = s.details?.channelUrl ?: s.video?.channelUrl ?: return
        val name = s.details?.channelName ?: s.video?.channelName.orEmpty()
        val avatar = s.details?.channelAvatarUrl ?: s.video?.channelAvatarUrl
        viewModelScope.launch {
            if (s.isSubscribed) library.unsubscribe(channelUrl) else library.subscribe(channelUrl, name, avatar)
        }
    }

    fun toggleWatchLater() = toggleSaved(SavedListType.WATCH_LATER, uiState.value.isWatchLater)
    fun toggleFavorite() = toggleSaved(SavedListType.FAVORITE, uiState.value.isFavorite)

    private fun toggleSaved(type: SavedListType, currentlySaved: Boolean) {
        val s = uiState.value
        val item = s.details?.asVideoItem() ?: s.video ?: return
        viewModelScope.launch { library.setSaved(item, type, !currentlySaved) }
    }

    private fun StreamDetails.asVideoItem() = VideoItem(
        url = url,
        title = title,
        thumbnailUrl = thumbnailUrl,
        durationSeconds = durationSeconds,
        channelName = channelName,
        channelUrl = channelUrl,
        channelAvatarUrl = channelAvatarUrl,
        viewCount = viewCount,
        uploadedText = uploadedText,
        isLive = isLive,
        isShort = false
    )
}
