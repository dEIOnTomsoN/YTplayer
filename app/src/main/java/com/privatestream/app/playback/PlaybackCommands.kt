package com.privatestream.app.playback

import android.os.Bundle
import androidx.media3.session.SessionCommand

/**
 * A MergingMediaSource (separate video + audio URLs) can't be expressed as a plain MediaItem,
 * so controllers drive the service through these custom session commands.
 */
object PlaybackCommands {
    const val ACTION_PLAY_STREAM = "com.privatestream.app.PLAY_STREAM"
    const val ACTION_SET_QUALITY = "com.privatestream.app.SET_QUALITY"
    const val KEY_HEIGHT = "height"

    val PLAY_STREAM = SessionCommand(ACTION_PLAY_STREAM, Bundle.EMPTY)
    val SET_QUALITY = SessionCommand(ACTION_SET_QUALITY, Bundle.EMPTY)
}
