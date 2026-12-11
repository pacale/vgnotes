package com.notebelle.app.di

import android.content.Context
import com.notebelle.engine.document.DocumentStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDocumentStore(@ApplicationContext context: Context): DocumentStore =
        DocumentStore(File(context.filesDir, "store"))
}
