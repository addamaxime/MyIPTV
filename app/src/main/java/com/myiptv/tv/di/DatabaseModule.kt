package com.myiptv.tv.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.myiptv.tv.data.db.AccountDao
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.CategoryDao
import com.myiptv.tv.data.db.CategoryPrefDao
import com.myiptv.tv.data.db.EpgProgramDao
import com.myiptv.tv.data.db.FavoriteDao
import com.myiptv.tv.data.db.HideRuleDao
import com.myiptv.tv.data.db.PlaybackPositionDao
import com.myiptv.tv.data.db.RecentDao
import com.myiptv.tv.data.db.StreamDao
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
        Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME)
            // WAL : l'interface lit l'ancienne génération pendant que l'import écrit la nouvelle.
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .fallbackToDestructiveMigration()
            .build()

    @Provides fun accountDao(db: AppDatabase): AccountDao = db.accountDao()
    @Provides fun categoryDao(db: AppDatabase): CategoryDao = db.categoryDao()
    @Provides fun streamDao(db: AppDatabase): StreamDao = db.streamDao()
    @Provides fun categoryPrefDao(db: AppDatabase): CategoryPrefDao = db.categoryPrefDao()
    @Provides fun hideRuleDao(db: AppDatabase): HideRuleDao = db.hideRuleDao()
    @Provides fun favoriteDao(db: AppDatabase): FavoriteDao = db.favoriteDao()
    @Provides fun recentDao(db: AppDatabase): RecentDao = db.recentDao()
    @Provides fun playbackPositionDao(db: AppDatabase): PlaybackPositionDao = db.playbackPositionDao()
    @Provides fun epgProgramDao(db: AppDatabase): EpgProgramDao = db.epgProgramDao()
}
