package com.devhjs.runningtracker.presentation.components


import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.devhjs.runningtracker.R
import com.devhjs.runningtracker.core.util.ImageUtils
import com.devhjs.runningtracker.core.util.TimeUtils
import com.devhjs.runningtracker.domain.model.Run
import com.devhjs.runningtracker.presentation.designsystem.RunningGreen
import com.devhjs.runningtracker.presentation.designsystem.TextGrey
import com.devhjs.runningtracker.presentation.designsystem.TextWhite
import com.devhjs.runningtracker.presentation.util.formatDistanceKm
import com.devhjs.runningtracker.presentation.util.formatRunDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

private val THUMBNAIL_SIZE = 100.dp

@Composable
fun RunItemCard(
    run: Run,
    loadThumbnail: suspend (Int) -> ByteArray?,
    onClick: () -> Unit = {}
) {
    val locale = LocalConfiguration.current.locales[0]
    val dateString = remember(run.timestamp, locale) { formatRunDate(run.timestamp, locale, withYear = false) }

    // 카드가 목록에서 사라지면 조회를 취소하고 원본 바이트를 화면 상태에 보관하지 않는다.
    val thumbnailSizePx = with(LocalDensity.current) { THUMBNAIL_SIZE.roundToPx() }
    val thumbnail by produceState<ImageBitmap?>(null, run.id, thumbnailSizePx) {
        value = null
        val id = run.id ?: return@produceState
        value = try {
            val bytes = loadThumbnail(id) ?: return@produceState
            withContext(Dispatchers.Default) {
                ImageUtils.decodeSampledBitmap(bytes, thumbnailSizePx, thumbnailSizePx)?.asImageBitmap()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.w(error, "운동 썸네일을 읽지 못했습니다")
            null
        }
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
        shape = RoundedCornerShape(16.dp),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Stats
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = dateString,
                    color = TextGrey,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = formatDistanceKm(run.distanceInMeters.toFloat(), fractionDigits = 1),
                        color = TextWhite,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "km",
                        color = RunningGreen,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column {
                        Text(text = stringResource(R.string.time), color = TextGrey, fontSize = 12.sp)
                        Text(
                            text = TimeUtils.getFormattedStopWatchTime(run.timeInMillis),
                            color = TextWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Column {
                        Text(text = stringResource(R.string.calories), color = TextGrey, fontSize = 12.sp)
                        Text(
                            text = "${run.caloriesBurned}",
                            color = TextWhite,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            
            // Right: Image
            Box(
                modifier = Modifier
                    .size(THUMBNAIL_SIZE)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
            ) {
                thumbnail?.let {
                    Image(
                        bitmap = it,
                        contentDescription = stringResource(R.string.cd_run_path),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}
