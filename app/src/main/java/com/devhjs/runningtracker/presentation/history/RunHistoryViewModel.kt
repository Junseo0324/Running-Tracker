package com.devhjs.runningtracker.presentation.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devhjs.runningtracker.core.defaultCoupangLink
import com.devhjs.runningtracker.domain.affiliate.CoupangRecommender
import com.devhjs.runningtracker.domain.region.CountryProvider
import com.devhjs.runningtracker.domain.repository.MainRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@HiltViewModel
class RunHistoryViewModel @Inject constructor(
    private val mainRepository: MainRepository,
    countryProvider: CountryProvider
) : ViewModel() {

    private val countryCode = countryProvider.currentCountryCode()

    private val _state = MutableStateFlow(RunHistoryState())
    val state = _state.asStateFlow()

    private val _event = MutableSharedFlow<RunHistoryEvent>()
    val event = _event.asSharedFlow()

    init {
        load()
    }

    private fun load() {
        _state.update { it.copy(loadFailed = false) }
        flow { emitAll(mainRepository.getHistorySummaries()) }
            .catch { error ->
                if (error !is Exception || error is CancellationException) throw error
                _state.update { it.copy(loadFailed = true) }
            }.onEach { runs ->
                val totalDistance = runs.sumOf { it.distanceInMeters.toLong() }
                _state.update {
                    it.copy(
                        runs = runs,
                        isLoaded = true,
                        coupangRecommendations = CoupangRecommender.forHistory(
                            totalDistance, countryCode, ::defaultCoupangLink
                        )
                    )
                }
            }.launchIn(viewModelScope)
    }

    suspend fun loadThumbnail(id: Int): ByteArray? = mainRepository.getThumbnail(id)

    fun onAction(action: RunHistoryAction) {
        when (action) {
            RunHistoryAction.OnRetryLoad -> if (state.value.loadFailed) load()
            RunHistoryAction.OnBackClick -> {
                viewModelScope.launch {
                    _event.emit(RunHistoryEvent.NavigateUp)
                }
            }
            is RunHistoryAction.OnCoupangClick -> {
                viewModelScope.launch {
                    _event.emit(RunHistoryEvent.OpenUrl(action.url))
                }
            }
            is RunHistoryAction.OnRunClick -> {
                viewModelScope.launch {
                    _event.emit(RunHistoryEvent.NavigateToDetail(action.runId))
                }
            }
        }
    }
}
