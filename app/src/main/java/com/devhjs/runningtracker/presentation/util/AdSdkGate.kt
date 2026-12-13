package com.devhjs.runningtracker.presentation.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** Application에서 프로세스당 한 번 시작한다. UI는 초기화를 기다리지 않고 상태만 관찰한다. */
internal class AdSdkGate(private val io: CoroutineDispatcher = Dispatchers.IO) {
    private val _ready = MutableStateFlow(false)
    val ready = _ready.asStateFlow()

    suspend fun initialize(
        start: (onComplete: () -> Unit) -> Unit,
        onFailure: (Exception) -> Unit
    ) {
        try {
            withContext(io) {
                // 콜백이 동기 호출되어도 initialize가 반환해 SDK 잠금을 놓을 때까지 기다린다.
                val completed = CompletableDeferred<Unit>()
                start { completed.complete(Unit) }
                completed.await()
            }
            _ready.value = true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            onFailure(error)
        }
    }
}
