package com.privatestream.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "watch_history",
    indices = [Index(value = ["watchedAt"])]
)
data class WatchHistoryEntity(
    @PrimaryKey val videoUrl: String,
    val title: String,
    val thumbnailUrl: String?,
    val channelName: String,
    val lastPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val watchedAt: Long = System.currentTimeMillis()
)
