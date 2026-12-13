package com.devhjs.runningtracker.presentation.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdSdkGateTest {
    @Test
    fun delayedCallbackKeepsAdsDisabledWithoutBlockingCaller() = runTest {
        val gate = AdSdkGate(StandardTestDispatcher(testScheduler))
        lateinit var complete: () -> Unit
        val job = launch { gate.initialize({ complete = it }, { throw it }) }
        testScheduler.runCurrent()
        assertFalse(gate.ready.value)
        complete()
        job.join()
        assertTrue(gate.ready.value)
    }

    @Test
    fun inlineCallbackCannotEnableAdsBeforeInitializeReturns() = runTest {
        val gate = AdSdkGate(StandardTestDispatcher(testScheduler))
        gate.initialize({ complete ->
            complete()
            assertFalse(gate.ready.value)
        }, { throw it })
        assertTrue(gate.ready.value)
    }

    @Test
    fun exceptionAfterCallbackKeepsAdsDisabled() = runTest {
        val gate = AdSdkGate(StandardTestDispatcher(testScheduler))
        val failure = IllegalStateException("SDK failed")
        var reported: Exception? = null
        gate.initialize({ complete ->
            complete()
            throw failure
        }, { reported = it })
        assertTrue(reported is IllegalStateException)
        assertEquals(failure.message, reported?.message)
        assertFalse(gate.ready.value)
    }

    @Test
    fun cancellationIsPropagatedAndLateCallbackIsIgnored() = runTest {
        val gate = AdSdkGate(StandardTestDispatcher(testScheduler))
        lateinit var complete: () -> Unit
        val job = launch { gate.initialize({ complete = it }, { throw AssertionError(it) }) }
        testScheduler.runCurrent()
        job.cancel(CancellationException("cancel initialization"))
        job.join()
        complete()
        assertTrue(job.isCancelled)
        assertFalse(gate.ready.value)
    }
}
