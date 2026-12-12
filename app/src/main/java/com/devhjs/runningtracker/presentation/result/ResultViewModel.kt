package com.devhjs.runningtracker.presentation.result

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devhjs.runningtracker.core.defaultCoupangLink
import com.devhjs.runningtracker.domain.affiliate.CoupangRecommender
import com.devhjs.runningtracker.domain.region.CountryProvider
import com.devhjs.runningtracker.domain.repository.RunSessionRepository
import com.devhjs.runningtracker.domain.usecase.DiscardRunUseCase
import com.devhjs.runningtracker.domain.usecase.RunResultOutcome
import com.devhjs.runningtracker.domain.usecase.SaveRunUseCase
import com.devhjs.runningtracker.presentation.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class ResultViewModel @Inject constructor(
    sessions: RunSessionRepository,
    private val saveRun: SaveRunUseCase,
    private val discardRun: DiscardRunUseCase,
    countryProvider: CountryProvider
) : ViewModel() {
    private val sessionId = sessions.sessionState.value.sessionId
    private val countryCode = countryProvider.currentCountryCode()
    private val _state = MutableStateFlow(ResultState())
    val state = _state.asStateFlow()
    private val events = Channel<ResultEvent>(Channel.BUFFERED)
    val event = events.receiveAsFlow()

    init {
        viewModelScope.launch {
            sessions.sessionState.takeWhile { sessionId != null && it.sessionId == sessionId }.collect { session ->
                val stats = session.stats
                _state.update {
                    it.copy(
                        pathPoints = session.pathPoints,
                        timeInMillis = session.durationInMillis,
                        distanceInMeters = stats.distanceInMeters,
                        avgSpeed = stats.avgSpeedInKmh,
                        caloriesBurned = stats.caloriesBurned,
                        phase = session.resultPhase,
                        coupangRecommendation = CoupangRecommender.forRun(
                            stats.distanceInMeters, countryCode, ::defaultCoupangLink
                        )
                    )
                }
            }
            events.send(ResultEvent.Navigate(Screen.HomeScreen.route))
        }
    }

    fun onAction(action: ResultAction) {
        val id = sessionId ?: return
        if (state.value.busy) return
        when (action) {
            is ResultAction.OnCoupangClick -> events.trySend(ResultEvent.OpenUrl(action.url))
            ResultAction.OnDiscardClick -> {
                if (!state.value.cleanupPending) _state.update { it.copy(showDiscardDialog = true) }
            }
            ResultAction.OnDiscardDismiss -> _state.update { it.copy(showDiscardDialog = false) }
            ResultAction.OnDiscardConfirm -> {
                if (state.value.showDiscardDialog) submit { discardRun(id) }
            }
            ResultAction.OnSaveClick -> {
                if (!state.value.showDiscardDialog) submit { saveRun(id) }
            }
        }
    }

    private fun submit(operation: suspend () -> RunResultOutcome) {
        _state.update { it.copy(showDiscardDialog = false, error = null) }
        viewModelScope.launch {
            val outcome = operation()
            if (outcome == RunResultOutcome.SAVE_FAILED || outcome == RunResultOutcome.CLEANUP_FAILED) {
                _state.update { it.copy(error = outcome) }
            }
        }
    }
}
