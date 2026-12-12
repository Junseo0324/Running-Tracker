package com.devhjs.runningtracker.core.di

import com.devhjs.runningtracker.data.repository.MainRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunCheckpointRepositoryImpl
import com.devhjs.runningtracker.data.repository.RunSessionRepositoryImpl
import com.devhjs.runningtracker.domain.repository.MainRepository
import com.devhjs.runningtracker.domain.repository.RunCheckpointRepository
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Singleton
    @Binds
    abstract fun bindMainRepository(
        mainRepositoryImpl: MainRepositoryImpl
    ): MainRepository

    @Singleton
    @Binds
    abstract fun bindRunSessionRepository(
        repository: RunSessionRepositoryImpl
    ): RunSessionRepository

    @Binds
    abstract fun bindRunCheckpointRepository(
        repository: RunCheckpointRepositoryImpl
    ): RunCheckpointRepository
}
