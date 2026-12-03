package com.privatestream.app

import android.app.Application
import android.util.Log
import com.privatestream.app.data.remote.OkHttpDownloader
import dagger.hilt.android.HiltAndroidApp
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale
import javax.inject.Inject

@HiltAndroidApp
class PrivateStreamApp : Application() {

    // Field injection is populated inside super.onCreate() (generated Hilt base class).
    @Inject lateinit var downloader: OkHttpDownloader

    override fun onCreate() {
        super.onCreate()
        initNewPipe()
    }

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
