package com.omnidoc.core.data.di

import com.omnidoc.core.data.InMemoryDocumentRepository
import com.omnidoc.core.data.RoomAnnotationRepository
import com.omnidoc.core.domain.AnnotationRepository
import com.omnidoc.core.domain.DocumentRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {
    @Binds
    @Singleton
    abstract fun bindRepository(impl: InMemoryDocumentRepository): DocumentRepository

    @Binds
    @Singleton
    abstract fun bindAnnotationRepository(impl: RoomAnnotationRepository): AnnotationRepository
}
