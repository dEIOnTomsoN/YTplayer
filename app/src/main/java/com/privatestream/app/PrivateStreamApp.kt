package com.privatestream.app

import android.app.Application
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.privatestream.app.data.remote.OkHttpDownloader
import dagger.hilt.android.HiltAndroidApp
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import javax.inject.Inject

@HiltAndroidApp
class PrivateStreamApp : Application(), ImageLoaderFactory {

    // Field injection is populated inside super.onCreate() (generated Hilt base class).
    @Inject lateinit var downloader: OkHttpDownloader
    @Inject lateinit var okHttpClient: OkHttpClient

    override fun onCreate() {
        super.onCreate()
        initNewPipe()
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient(okHttpClient)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.25)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(100L * 1024 * 1024)
                .build()
        }
        .crossfade(true)
        .build()

    /** Cheap (no network); must run before any extractor call. */
    private fun initNewPipe() {
        val locale = Locale.getDefault()
        try {
            NewPipe.init(
                downloader,
                Localization.fromLocale(locale),
                ContentCountry(locale.country.ifBlank { "US" })
            )
        } catch (e: Exception) {
            Log.w("PrivateStreamApp", "Localized NewPipe init failed, using defaults", e)
            NewPipe.init(downloader)
        }
    }
}
