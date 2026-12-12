package com.devhjs.runningtracker.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackingCommandTest {
    @Test
    fun preservesExistingIntentActionsAndRoundTripsEachCommand() {
        val actions = mapOf(
            TrackingCommand.START_OR_RESUME to "ACTION_START_OR_RESUME_SERVICE",
            TrackingCommand.PAUSE to "ACTION_PAUSE_SERVICE",
            TrackingCommand.FINISH to "ACTION_FINISH_SERVICE",
            TrackingCommand.STOP to "ACTION_STOP_SERVICE"
        )
        assertEquals(actions.keys, TrackingCommand.entries.toSet())
        actions.forEach { (command, action) ->
            assertEquals(action, command.action)
            assertEquals(command, TrackingCommand.fromAction(action))
        }
    }

    @Test
    fun missingOrUnknownActionNeverStartsOrClearsASession() {
        assertNull(TrackingCommand.fromAction(null))
        assertNull(TrackingCommand.fromAction(""))
        assertNull(TrackingCommand.fromAction("UNKNOWN"))
    }
}
