package com.devhjs.runningtracker.presentation.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.devhjs.runningtracker.domain.datasource.ArchivedCheckpointException
import com.devhjs.runningtracker.domain.manager.RunningManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class RecoveryStatus { CHECKING, READY, RETRY, ARCHIVED }

/** 화면 회전과 홈 재진입 시 같은 복구 작업을 유지한다. */
@HiltViewModel
class RecoveryViewModel @Inject constructor(
    private val manager: RunningManager
) : ViewModel() {
    private val _status = MutableStateFlow(RecoveryStatus.CHECKING)
    val status = _status.asStateFlow()

    init {
        restore()
    }

    fun retry() {
        if (_status.compareAndSet(RecoveryStatus.RETRY, RecoveryStatus.CHECKING)) restore()
    }

    fun acknowledgeArchive() {
        _status.compareAndSet(RecoveryStatus.ARCHIVED, RecoveryStatus.READY)
    }

    private fun restore() {
        viewModelScope.launch {
            _status.value = try {
                manager.restoreState()
                RecoveryStatus.READY
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: ArchivedCheckpointException) {
                RecoveryStatus.ARCHIVED
            } catch (_: Exception) {
                RecoveryStatus.RETRY
            }
        }
    }
}
