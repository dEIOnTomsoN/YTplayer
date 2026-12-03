package com.privatestream.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index

/** Which saved list a video belongs to. Stored as its name; Room maps enums natively. */
enum class SavedListType { WATCH_LATER, FAVORITE }

/** A video can sit in both Watch Later and Favorites, hence the composite key. */
@Entity(
    tableName = "saved_videos",
    primaryKeys = ["videoUrl", "listType"],
    indices = [Index(value = ["listType", "savedAt"])]
)
data class SavedVideoEntity(
    val videoUrl: String,
    val listType: SavedListType,
    val title: String,
    val thumbnailUrl: String?,
    val channelName: String,
    val durationMs: Long = 0L,
    val savedAt: Long = System.currentTimeMillis()
)
