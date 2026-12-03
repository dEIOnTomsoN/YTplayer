package com.privatestream.app.di

import com.privatestream.app.data.remote.NewPipeStreamRepository
import com.privatestream.app.domain.repository.StreamRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindStreamRepository(impl: NewPipeStreamRepository): StreamRepository
}
