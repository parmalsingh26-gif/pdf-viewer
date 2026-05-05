package com.omnidoc.core.data.di

import android.content.Context
import androidx.room.Room
import com.omnidoc.core.data.local.InkStrokeDao
import com.omnidoc.core.data.local.OmniDocDatabase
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
    fun provideDatabase(@ApplicationContext context: Context): OmniDocDatabase =
        Room.databaseBuilder(context, OmniDocDatabase::class.java, "omnidoc.db").build()

    @Provides
    fun provideInkStrokeDao(db: OmniDocDatabase): InkStrokeDao = db.inkStrokeDao()
}
