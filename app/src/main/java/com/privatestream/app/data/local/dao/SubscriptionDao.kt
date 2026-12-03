package com.privatestream.app.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.privatestream.app.data.local.entity.SubscribedChannelEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {

    @Query("SELECT * FROM subscribed_channels ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SubscribedChannelEntity>>

    @Query("SELECT * FROM subscribed_channels ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<SubscribedChannelEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM subscribed_channels WHERE channelUrl = :channelUrl)")
    fun observeIsSubscribed(channelUrl: String): Flow<Boolean>

    @Query("SELECT COUNT(*) FROM subscribed_channels")
    suspend fun count(): Int

    @Upsert
    suspend fun upsert(channel: SubscribedChannelEntity)

    /** Returns the row id per item, or -1 where the channel already existed (ignored). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoringExisting(channels: List<SubscribedChannelEntity>): List<Long>

    @Query("UPDATE subscribed_channels SET avatarUrl = :avatarUrl WHERE channelUrl = :channelUrl")
    suspend fun updateAvatar(channelUrl: String, avatarUrl: String?)

    @Query("DELETE FROM subscribed_channels WHERE channelUrl = :channelUrl")
    suspend fun delete(channelUrl: String)

    @Query("DELETE FROM subscribed_channels")
    suspend fun clearAll()
}
