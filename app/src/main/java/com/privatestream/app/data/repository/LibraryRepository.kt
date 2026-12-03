package com.privatestream.app.data.repository

import android.net.Uri
import com.privatestream.app.data.importer.SubscriptionImportException
import com.privatestream.app.data.importer.SubscriptionImporter
import com.privatestream.app.data.local.dao.SavedVideoDao
import com.privatestream.app.data.local.dao.SubscriptionDao
import com.privatestream.app.data.local.dao.WatchHistoryDao
import com.privatestream.app.data.local.entity.SavedListType
import com.privatestream.app.data.local.entity.SavedVideoEntity
import com.privatestream.app.data.local.entity.SubscribedChannelEntity
import com.privatestream.app.data.local.entity.WatchHistoryEntity
import com.privatestream.app.domain.model.VideoItem
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException

/** Everything local-only: subscriptions, watch history, Watch Later / Favorites, Takeout import. */
@Singleton
class LibraryRepository @Inject constructor(
    private val subscriptionDao: SubscriptionDao,
    private val historyDao: WatchHistoryDao,
    private val savedDao: SavedVideoDao,
    private val importer: SubscriptionImporter
) {
    // Subscriptions
    fun observeSubscriptions(): Flow<List<SubscribedChannelEntity>> = subscriptionDao.observeAll()
    fun observeIsSubscribed(channelUrl: String): Flow<Boolean> = subscriptionDao.observeIsSubscribed(channelUrl)

    suspend fun subscribe(channelUrl: String, name: String, avatarUrl: String?) =
        subscriptionDao.upsert(SubscribedChannelEntity(channelUrl, name, avatarUrl))

    suspend fun unsubscribe(channelUrl: String) = subscriptionDao.delete(channelUrl)

    suspend fun updateChannelAvatar(channelUrl: String, avatarUrl: String?) =
        subscriptionDao.updateAvatar(channelUrl, avatarUrl)

    /** Returns a user-presentable message (success summary or the failure reason). */
    suspend fun importSubscriptions(uri: Uri): String = try {
        val s = importer.importFromUri(uri)
        buildString {
            append("Imported ${s.imported} subscription${if (s.imported == 1) "" else "s"}")
            if (s.alreadySubscribed > 0) append(" (${s.alreadySubscribed} already subscribed)")
            if (s.invalidRows > 0) append(", ${s.invalidRows} rows skipped")
        }
    } catch (e: SubscriptionImportException) {
        e.message ?: "Import failed."
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        "Import failed."
    }

    // History
    fun observeHistory(limit: Int): Flow<List<WatchHistoryEntity>> = historyDao.observeRecent(limit)
    suspend fun clearHistory() = historyDao.clearAll()
    suspend fun removeFromHistory(videoUrl: String) = historyDao.delete(videoUrl)

    // Watch Later / Favorites
    fun observeSaved(type: SavedListType): Flow<List<SavedVideoEntity>> = savedDao.observeList(type)
    fun observeIsSaved(videoUrl: String, type: SavedListType): Flow<Boolean> = savedDao.observeIsSaved(videoUrl, type)

    suspend fun setSaved(video: VideoItem, type: SavedListType, saved: Boolean) {
        if (saved) {
            savedDao.upsert(
                SavedVideoEntity(
                    videoUrl = video.url,
                    listType = type,
                    title = video.title,
                    thumbnailUrl = video.thumbnailUrl,
                    channelName = video.channelName,
                    durationMs = video.durationSeconds * 1000L
                )
            )
        } else {
            savedDao.delete(video.url, type)
        }
    }
}
