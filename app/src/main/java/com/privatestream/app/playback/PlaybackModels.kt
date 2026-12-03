package com.privatestream.app.playback

data class QualityOption(val height: Int, val label: String)

data class QualityState(
    val options: List<QualityOption>,
    val selectedHeight: Int
) {
    companion object {
        val EMPTY = QualityState(emptyList(), 0)
    }
}

/** Everything the UI needs to render player chrome, mini-player and quality/speed menus. */
data class PlaybackSnapshot(
    val hasMedia: Boolean = false,
    /** Canonical watch URL of the loaded video (the MediaItem id). */
    val videoUrl: String? = null,
    val title: String? = null,
    val channelName: String? = null,
    val thumbnailUrl: String? = null,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val isBuffering: Boolean = false,
    val isEnded: Boolean = false,
    val isLive: Boolean = false,
    val speed: Float = 1f,
    val quality: QualityState = QualityState.EMPTY,
    val error: String? = null
)

/** Polled by the scrubber; kept out of [PlaybackSnapshot] so it doesn't recompose everything. */
data class PlaybackPosition(
    val positionMs: Long,
    val durationMs: Long,
    val bufferedMs: Long
)
