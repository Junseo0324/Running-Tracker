package com.devhjs.runningtracker.fake

import com.devhjs.runningtracker.data.manager.RunningManagerImpl
import com.devhjs.runningtracker.data.repository.RunCheckpointRepositoryImpl
import com.devhjs.runningtracker.domain.datasource.TempRunDataSource
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import com.devhjs.runningtracker.domain.tracking.RunCalculator
import com.devhjs.runningtracker.domain.usecase.RestoreRunSessionUseCase

fun testRunningManager(
    repository: RunSessionRepository,
    tempRunDataSource: TempRunDataSource,
    calculator: RunCalculator
): RunningManagerImpl {
    val checkpoints = RunCheckpointRepositoryImpl(repository, tempRunDataSource)
    return RunningManagerImpl(
        repository, checkpoints, calculator, RestoreRunSessionUseCase(repository, checkpoints, calculator) { false }
    )
}
