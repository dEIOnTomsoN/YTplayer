package com.privatestream.app.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.privatestream.app.data.local.entity.SavedListType
import com.privatestream.app.data.local.entity.SavedVideoEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedVideoDao {

    @Query("SELECT * FROM saved_videos WHERE listType = :listType ORDER BY savedAt DESC")
    fun observeList(listType: SavedListType): Flow<List<SavedVideoEntity>>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM saved_videos " +
            "WHERE videoUrl = :videoUrl AND listType = :listType)"
    )
    fun observeIsSaved(videoUrl: String, listType: SavedListType): Flow<Boolean>

    @Upsert
    suspend fun upsert(video: SavedVideoEntity)

    @Query("DELETE FROM saved_videos WHERE videoUrl = :videoUrl AND listType = :listType")
    suspend fun delete(videoUrl: String, listType: SavedListType)

    @Query("DELETE FROM saved_videos WHERE listType = :listType")
    suspend fun clearList(listType: SavedListType)
}
