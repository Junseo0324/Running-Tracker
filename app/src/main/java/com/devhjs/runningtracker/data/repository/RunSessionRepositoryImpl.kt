package com.devhjs.runningtracker.data.repository

import com.devhjs.runningtracker.domain.location.GpsStatusClient
import com.devhjs.runningtracker.domain.model.RunSessionState
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

class RunSessionRepositoryImpl @Inject constructor(
    gpsStatusClient: GpsStatusClient,
    externalScope: CoroutineScope
) : RunSessionRepository {
    private val state = MutableStateFlow(RunSessionState())
    override val sessionState = state.asStateFlow()

    init {
        externalScope.launch {
            gpsStatusClient.getGpsStatusFlow().collect { enabled ->
                update { it.copy(isGpsEnabled = enabled) }
            }
        }
    }

    override fun compareAndSet(expected: RunSessionState, updated: RunSessionState) =
        state.compareAndSet(expected, updated)

    override fun update(transform: (RunSessionState) -> RunSessionState) {
        state.update(transform)
    }
}
