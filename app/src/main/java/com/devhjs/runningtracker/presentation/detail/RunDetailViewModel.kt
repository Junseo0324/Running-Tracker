package com.devhjs.runningtracker.presentation.detail

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devhjs.runningtracker.core.defaultCoupangLink
import com.devhjs.runningtracker.domain.affiliate.CoupangRecommender
import com.devhjs.runningtracker.domain.region.CountryProvider
import com.devhjs.runningtracker.domain.repository.MainRepository
import com.devhjs.runningtracker.presentation.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RunDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val mainRepository: MainRepository,
    private val countryProvider: CountryProvider
) : ViewModel() {

    private val runId: Int = checkNotNull(savedStateHandle[Screen.RunDetailScreen.ARG_RUN_ID])

    private val _state = MutableStateFlow(RunDetailState())
    val state = _state.asStateFlow()

    private val _event = MutableSharedFlow<RunDetailEvent>()
    val event = _event.asSharedFlow()

    init {
        load()
    }

    private fun load() {
        _state.update { it.copy(loadFailed = false, pathFailed = false) }
        viewModelScope.launch {
            val run = try {
                mainRepository.getRunById(runId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                _state.update { it.copy(loadFailed = true) }
                return@launch
            }
            // 경로 한 건이 손상돼도 통계와 저장된 이미지에는 접근할 수 있다.
            val path = try {
                if (run != null) mainRepository.getRunPath(runId) else emptyList()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            _state.update {
                it.copy(
                    run = run,
                    pathPoints = path.orEmpty(),
                    pathFailed = path == null,
                    isLoaded = true,
                    coupangRecommendation = run?.let { r ->
                        CoupangRecommender.forRun(
                            r.distanceInMeters.toFloat(), countryProvider.currentCountryCode(), ::defaultCoupangLink
                        )
                    }
                )
            }
        }
    }

    fun onAction(action: RunDetailAction) {
        when (action) {
            RunDetailAction.OnRetryLoad -> if (state.value.loadFailed || state.value.pathFailed) load()
            RunDetailAction.OnBackClick -> {
                viewModelScope.launch { _event.emit(RunDetailEvent.NavigateUp) }
            }
            RunDetailAction.OnDeleteClick -> {
                if (state.value.run != null && !state.value.deleting) {
                    _state.update { it.copy(showDeleteDialog = true, deleteFailed = false) }
                }
            }
            RunDetailAction.OnDeleteDismiss -> {
                _state.update { it.copy(showDeleteDialog = false) }
            }
            RunDetailAction.OnDeleteConfirm -> {
                val current = state.value
                val run = current.run ?: return
                if (!current.showDeleteDialog || current.deleting) return
                _state.update { it.copy(showDeleteDialog = false, deleting = true) }
                viewModelScope.launch {
                    try {
                        mainRepository.deleteRun(run)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        _state.update { it.copy(deleting = false, deleteFailed = true) }
                        return@launch
                    }
                    _event.emit(RunDetailEvent.NavigateUp)
                }
            }
            is RunDetailAction.OnCoupangClick -> {
                viewModelScope.launch { _event.emit(RunDetailEvent.OpenUrl(action.url)) }
            }
        }
    }
}
