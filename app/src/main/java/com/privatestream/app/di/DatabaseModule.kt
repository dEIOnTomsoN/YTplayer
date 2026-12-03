package com.privatestream.app.di

import android.content.Context
import androidx.room.Room
import com.privatestream.app.data.local.AppDatabase
import com.privatestream.app.data.local.dao.SavedVideoDao
import com.privatestream.app.data.local.dao.SubscriptionDao
import com.privatestream.app.data.local.dao.WatchHistoryDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.DB_NAME).build()

    @Provides fun provideSubscriptionDao(db: AppDatabase): SubscriptionDao = db.subscriptionDao()
    @Provides fun provideWatchHistoryDao(db: AppDatabase): WatchHistoryDao = db.watchHistoryDao()
    @Provides fun provideSavedVideoDao(db: AppDatabase): SavedVideoDao = db.savedVideoDao()
}
