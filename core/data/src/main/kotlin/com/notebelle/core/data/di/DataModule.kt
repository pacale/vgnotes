package com.notebelle.core.data.di

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.notebelle.core.data.db.BookmarkDao
import com.notebelle.core.data.db.FavoriteDao
import com.notebelle.core.data.db.LinkDao
import com.notebelle.core.data.db.NoteBelleDatabase
import com.notebelle.core.data.db.OrganizationDao
import com.notebelle.core.data.db.SearchDao
import com.notebelle.core.data.db.TagDao
import com.notebelle.core.data.db.VersionDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NoteBelleDatabase =
        Room.databaseBuilder(context, NoteBelleDatabase::class.java, "notebelle.db")
            // SQLite bundled: il framework di alcuni OEM (es. HyperOS) non include FTS5.
            .setDriver(BundledSQLiteDriver())
            .addCallback(NoteBelleDatabase.CALLBACK)
            .addMigrations(
                NoteBelleDatabase.MIGRATION_1_2,
                NoteBelleDatabase.MIGRATION_2_3,
                NoteBelleDatabase.MIGRATION_3_4,
                NoteBelleDatabase.MIGRATION_4_5,
                NoteBelleDatabase.MIGRATION_5_6,
                NoteBelleDatabase.MIGRATION_6_7,
            )
            .build()

    @Provides
    fun provideOrganizationDao(db: NoteBelleDatabase): OrganizationDao = db.organizationDao()

    @Provides
    fun provideTagDao(db: NoteBelleDatabase): TagDao = db.tagDao()

    @Provides
    fun provideFavoriteDao(db: NoteBelleDatabase): FavoriteDao = db.favoriteDao()

    @Provides
    fun provideVersionDao(db: NoteBelleDatabase): VersionDao = db.versionDao()

    @Provides
    fun provideSearchDao(db: NoteBelleDatabase): SearchDao = db.searchDao()

    @Provides
    fun provideLinkDao(db: NoteBelleDatabase): LinkDao = db.linkDao()

    @Provides
    fun provideBookmarkDao(db: NoteBelleDatabase): BookmarkDao = db.bookmarkDao()
}
