package com.privatestream.app.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import com.privatestream.app.data.local.dao.SavedVideoDao
import com.privatestream.app.data.local.dao.SubscriptionDao
import com.privatestream.app.data.local.dao.WatchHistoryDao
import com.privatestream.app.data.local.entity.SavedVideoEntity
import com.privatestream.app.data.local.entity.SubscribedChannelEntity
import com.privatestream.app.data.local.entity.WatchHistoryEntity

@Database(
    entities = [
        SubscribedChannelEntity::class,
        WatchHistoryEntity::class,
        SavedVideoEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun subscriptionDao(): SubscriptionDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun savedVideoDao(): SavedVideoDao

    companion object {
        const val DB_NAME = "private_stream.db"
    }
}
