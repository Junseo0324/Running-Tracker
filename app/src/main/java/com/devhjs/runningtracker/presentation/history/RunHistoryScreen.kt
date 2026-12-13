package com.devhjs.runningtracker.presentation.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.presentation.components.AdMobBanner
import com.devhjs.runningtracker.presentation.components.CoupangPartnersRow
import com.devhjs.runningtracker.presentation.components.RunItemCard
import com.devhjs.runningtracker.presentation.designsystem.RunningBlack
import com.devhjs.runningtracker.presentation.designsystem.TextWhite


@Composable
fun RunHistoryScreen(
    loadThumbnail: suspend (Int) -> ByteArray? = { null },
    state: RunHistoryState = RunHistoryState(),
    onAction: (RunHistoryAction) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RunningBlack)
            .systemBarsPadding()
            .padding(16.dp)
    ) {
        // App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                onAction(RunHistoryAction.OnBackClick)
            }) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.cd_back),
                    tint = TextWhite
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.run_history),
                color = TextWhite,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.loadFailed) {
                item {
                    Text(stringResource(R.string.history_load_error), color = TextWhite)
                    TextButton(onClick = { onAction(RunHistoryAction.OnRetryLoad) }) {
                        Text(stringResource(R.string.retry_load), color = TextWhite)
                    }
                }
            }
            if (state.coupangRecommendations.isNotEmpty()) {
                item {
                    CoupangPartnersRow(
                        recommendations = state.coupangRecommendations,
                        onClick = { onAction(RunHistoryAction.OnCoupangClick(it.url)) }
                    )
                }
            }
            items(state.runs, key = { requireNotNull(it.id) }) { run ->
                RunItemCard(
                    run = run,
                    loadThumbnail = loadThumbnail,
                    onClick = { run.id?.let { onAction(RunHistoryAction.OnRunClick(it)) } }
                )
            }
        }

        AdMobBanner()
    }
}

@Preview
@Composable
private fun RunHistoryScreenPreview() {
    RunHistoryScreen()
}