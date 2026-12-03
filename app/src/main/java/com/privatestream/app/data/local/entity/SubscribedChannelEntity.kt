package com.privatestream.app.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A locally-stored channel subscription. [channelUrl] is the canonical
 * `https://www.youtube.com/channel/UC...` URL so it matches NewPipeExtractor's output.
 */
@Entity(
    tableName = "subscribed_channels",
    indices = [Index(value = ["name"])]
)
data class SubscribedChannelEntity(
    @PrimaryKey val channelUrl: String,
    val name: String,
    val avatarUrl: String? = null,
    val subscribedAt: Long = System.currentTimeMillis()
)
