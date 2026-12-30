package com.tomatofocus.hyper.core.data.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.tomatofocus.hyper.core.data.db.SessionDao
import com.tomatofocus.hyper.core.data.db.StatsDao
import com.tomatofocus.hyper.core.data.db.TagDao
import com.tomatofocus.hyper.core.data.db.TagEntity
import com.tomatofocus.hyper.core.data.db.TomatoDatabase
import com.tomatofocus.hyper.core.data.db.UsageDao
import com.tomatofocus.hyper.core.data.db.WhitelistDao
import com.tomatofocus.hyper.core.data.db.WhitelistProfileEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Provider
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        dbProvider: Provider<TomatoDatabase>,
        @ApplicationScope appScope: CoroutineScope,
    ): TomatoDatabase {
        return Room.databaseBuilder(
            context,
            TomatoDatabase::class.java,
            "tomato_focus.db"
        )
            .addCallback(object : RoomDatabase.Callback() {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    super.onCreate(db)
                    appScope.launch(Dispatchers.IO) {
                        seedDefaults(dbProvider.get())
                    }
                }
            })
            .build()
    }

    suspend fun seedDefaults(db: TomatoDatabase) {
        val tagDao = db.tagDao()
        if (tagDao.count() == 0) {
            tagDao.insertAll(
                listOf(
                    TagEntity(name = "语文", colorArgb = 0xFFF23C3C.toInt(), sortOrder = 0),
                    TagEntity(name = "数学", colorArgb = 0xFF3482FF.toInt(), sortOrder = 1),
                    TagEntity(name = "英语", colorArgb = 0xFF2BC06A.toInt(), sortOrder = 2),
                    TagEntity(name = "专业课", colorArgb = 0xFF8B5CF6.toInt(), sortOrder = 3),
                    TagEntity(name = "阅读", colorArgb = 0xFFFF8A00.toInt(), sortOrder = 4),
                    TagEntity(name = "编程", colorArgb = 0xFF14B8C4.toInt(), sortOrder = 5),
                )
            )
        }
        val whitelistDao = db.whitelistDao()
        if (whitelistDao.countProfiles() == 0) {
            whitelistDao.insertProfile(
                WhitelistProfileEntity(id = 1L, name = "默认方案", isDefault = true)
            )
        }
    }

    @Provides
    fun provideSessionDao(db: TomatoDatabase): SessionDao = db.sessionDao()

    @Provides
    fun provideUsageDao(db: TomatoDatabase): UsageDao = db.usageDao()

    @Provides
    fun provideTagDao(db: TomatoDatabase): TagDao = db.tagDao()

    @Provides
    fun provideWhitelistDao(db: TomatoDatabase): WhitelistDao = db.whitelistDao()

    @Provides
    fun provideStatsDao(db: TomatoDatabase): StatsDao = db.statsDao()
}
