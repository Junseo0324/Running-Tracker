package com.devhjs.runningtracker.service

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.Constants
import timber.log.Timber

enum class TrackingCommand(val action: String) {
    START_OR_RESUME(Constants.ACTION_START_OR_RESUME_SERVICE),
    PAUSE(Constants.ACTION_PAUSE_SERVICE),
    FINISH(Constants.ACTION_FINISH_SERVICE),
    STOP(Constants.ACTION_STOP_SERVICE);

    fun send(context: Context) {
        val intent = Intent(context, TrackingService::class.java).setAction(action)
        try {
            if (this == START_OR_RESUME) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        } catch (error: IllegalStateException) {
            reportFailure(context, error)
        } catch (error: SecurityException) {
            reportFailure(context, error)
        }
    }

    private fun reportFailure(context: Context, error: Exception) {
        Timber.e(error, "운동 서비스 명령 전달 실패: %s", name)
        Toast.makeText(context, R.string.tracking_command_error, Toast.LENGTH_LONG).show()
    }

    companion object {
        fun fromAction(action: String?) = entries.firstOrNull { it.action == action }
    }
}
