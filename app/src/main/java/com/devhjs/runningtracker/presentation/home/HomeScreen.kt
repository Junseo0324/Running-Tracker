package com.devhjs.runningtracker.presentation.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.util.TimeUtils
import com.devhjs.runningtracker.domain.model.RunStatus
import com.devhjs.runningtracker.presentation.components.AdMobBanner
import com.devhjs.runningtracker.presentation.components.FullScreenMap
import com.devhjs.runningtracker.presentation.components.PrimaryButton
import com.devhjs.runningtracker.presentation.components.StatusBarScrim
import com.devhjs.runningtracker.presentation.designsystem.RunningBlack
import com.devhjs.runningtracker.presentation.designsystem.RunningDarkGrey
import com.devhjs.runningtracker.presentation.designsystem.RunningGreen
import com.devhjs.runningtracker.presentation.designsystem.TextGrey
import com.devhjs.runningtracker.presentation.designsystem.TextWhite
import com.devhjs.runningtracker.presentation.navigation.RecoveryStatus
import com.devhjs.runningtracker.presentation.util.formatDistanceKm


@Composable
fun HomeScreen(
    state: HomeState = HomeState(),
    recovery: RecoveryStatus = RecoveryStatus.READY,
    onAction: (HomeAction) -> Unit = {}
) {
    Box(modifier = Modifier.fillMaxSize()) {
        FullScreenMap(
            isMyLocationEnabled = state.isPermissionGranted,
            isMyLocationButtonEnabled = true,
            currentLocation = state.currentLocation,
            contentPadding = WindowInsets.systemBars.asPaddingValues()
        )
        StatusBarScrim(modifier = Modifier.align(Alignment.TopCenter))

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            if(state.isPermissionGranted) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                if (state.isGpsEnabled) RunningDarkGrey.copy(alpha = 0.8f) else Color.Red.copy(alpha = 0.8f),
                                shape = RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (state.isGpsEnabled) Icons.Default.GpsFixed else Icons.Default.GpsOff,
                                contentDescription = null,
                                tint = if (state.isGpsEnabled) RunningGreen else Color.White,
                                modifier = Modifier
                                    .width(16.dp)
                                    .height(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(if (state.isGpsEnabled) R.string.gps_connected else R.string.gps_disconnected),
                                color = TextWhite,
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = RunningBlack.copy(alpha = 0.9f))
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val checking = recovery == RecoveryStatus.CHECKING || state.status == RunStatus.RESTORING
                    val title = when {
                        checking -> R.string.recovery_checking
                        recovery != RecoveryStatus.READY -> R.string.recovery_unavailable
                        state.cleanupPending -> R.string.workout_result
                        state.recovered -> R.string.recovered_run
                        state.status == RunStatus.RUNNING -> R.string.run_active
                        state.status == RunStatus.PAUSED -> R.string.paused
                        state.status == RunStatus.FINISHED -> R.string.workout_result
                        else -> R.string.home_title
                    }
                    Text(
                        text = stringResource(title),
                        color = TextWhite,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Start).padding(bottom = 8.dp)
                    )
                    val description = when {
                        checking -> null
                        recovery == RecoveryStatus.RETRY -> stringResource(R.string.checkpoint_restore_error)
                        recovery == RecoveryStatus.ARCHIVED -> stringResource(R.string.recovery_archived)
                        state.cleanupPending -> stringResource(R.string.saved_cleanup_failed)
                        state.hasSession -> stringResource(
                            R.string.run_progress_summary,
                            TimeUtils.getFormattedStopWatchTime(state.elapsedSeconds * 1000),
                            formatDistanceKm(state.distanceInMeters, fractionDigits = 2)
                        )
                        else -> stringResource(R.string.home_subtitle)
                    }
                    if (description != null) {
                        Text(
                            text = description,
                            color = TextGrey,
                            fontSize = 14.sp,
                            modifier = Modifier.align(Alignment.Start).padding(bottom = 16.dp)
                        )
                    }
                    val label = when {
                        checking -> R.string.processing_run
                        recovery == RecoveryStatus.RETRY -> R.string.retry_recovery
                        recovery == RecoveryStatus.ARCHIVED -> android.R.string.ok
                        state.cleanupPending || state.status == RunStatus.FINISHED -> R.string.workout_result
                        state.hasSession -> R.string.return_to_run
                        else -> R.string.start_workout
                    }
                    PrimaryButton(
                        text = stringResource(label),
                        enabled = !checking,
                        onClick = { onAction(HomeAction.OnStartClick) }
                    )
                    if (state.recovered && !state.cleanupPending && recovery == RecoveryStatus.READY) {
                        TextButton(
                            onClick = { onAction(HomeAction.OnReviewClick) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.review_recovered_run), color = TextWhite)
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))

                    OutlinedButton(
                        onClick = { onAction(HomeAction.OnHistoryClick) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = RunningGreen
                        ),
                        border = BorderStroke(1.dp, RunningGreen)
                    ) {
                        Text(
                            text = stringResource(R.string.run_history),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            
            AdMobBanner()
            
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    HomeScreen()
}