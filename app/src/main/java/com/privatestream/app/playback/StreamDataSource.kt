package com.privatestream.app.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource

/**
 * googlevideo URLs carry the client that minted them in the `c` query parameter, and YouTube is
 * more likely to answer 403 when the request's User-Agent doesn't match that client. This adds
 * a matching User-Agent per request, defaulting to a desktop browser UA.
 *
 * NOTE: the app UAs below are best-effort and can go stale as YouTube bumps client versions;
 * if you see 403s for a specific `c=` value, update them to match the extractor's clients.
 * (The User-Agent is deliberately NOT set on the factory: DefaultHttpDataSource would apply
 * the factory value after per-request headers and override this resolver.)
 */
internal object ClientUserAgents {
    const val BROWSER =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    const val ANDROID = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip"
    const val ANDROID_VR =
        "com.google.android.apps.youtube.vr.oculus/1.62.27 " +
            "(Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
    const val IOS = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

    fun forUri(uri: Uri): String = when (uri.getQueryParameter("c")) {
        "ANDROID" -> ANDROID
        "ANDROID_VR" -> ANDROID_VR
        "IOS" -> IOS
        else -> BROWSER
    }
}

@OptIn(UnstableApi::class)
internal fun createStreamDataSourceFactory(): DataSource.Factory {
    val http = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(15_000)
        .setReadTimeoutMs(20_000)

    return ResolvingDataSource.Factory(http) { dataSpec ->
        dataSpec.withAdditionalHeaders(mapOf("User-Agent" to ClientUserAgents.forUri(dataSpec.uri)))
    }
}
