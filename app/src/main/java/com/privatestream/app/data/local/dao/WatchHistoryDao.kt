package com.privatestream.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.privatestream.app.data.local.entity.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {

    @Query("SELECT * FROM watch_history ORDER BY watchedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<WatchHistoryEntity>>

    /** Used to resume playback where the user left off. */
    @Query("SELECT * FROM watch_history WHERE videoUrl = :videoUrl LIMIT 1")
    suspend fun getByUrl(videoUrl: String): WatchHistoryEntity?

    @Upsert
    suspend fun upsert(entry: WatchHistoryEntity)

    /** Cheap periodic progress save. Returns rows updated (0 if no history row exists yet). */
    @Query(
        "UPDATE watch_history SET lastPositionMs = :positionMs, durationMs = :durationMs, " +
            "watchedAt = :watchedAt WHERE videoUrl = :videoUrl"
    )
    suspend fun updateProgress(
        videoUrl: String,
        positionMs: Long,
        durationMs: Long,
        watchedAt: Long
    ): Int

    @Query("DELETE FROM watch_history WHERE videoUrl = :videoUrl")
    suspend fun delete(videoUrl: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}
