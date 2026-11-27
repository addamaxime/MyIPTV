package com.myiptv.tv.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        AccountEntity::class,
        CategoryEntity::class,
        StreamEntity::class,
        StreamFtsEntity::class,
        CategoryPrefEntity::class,
        HideRuleEntity::class,
        FavoriteChannelEntity::class,
        RecentEntity::class,
        PlaybackPositionEntity::class,
        EpgProgramEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun accountDao(): AccountDao
    abstract fun categoryDao(): CategoryDao
    abstract fun streamDao(): StreamDao
    abstract fun categoryPrefDao(): CategoryPrefDao
    abstract fun hideRuleDao(): HideRuleDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun recentDao(): RecentDao
    abstract fun playbackPositionDao(): PlaybackPositionDao
    abstract fun epgProgramDao(): EpgProgramDao

    companion object {
        const val NAME = "myiptv.db"
    }
}
