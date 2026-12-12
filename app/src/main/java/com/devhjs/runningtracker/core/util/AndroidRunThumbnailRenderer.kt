package com.devhjs.runningtracker.core.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import androidx.core.graphics.createBitmap
import com.devhjs.runningtracker.domain.model.RunPath
import com.devhjs.runningtracker.domain.usecase.RunThumbnailRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class AndroidRunThumbnailRenderer @Inject constructor() : RunThumbnailRenderer {
    override suspend fun render(path: RunPath): ByteArray = withContext(Dispatchers.Default) {
        val bitmap = createBitmap(SIZE, SIZE)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.BLACK)
            drawSegments(canvas, path)
            ImageUtils.bitmapToBytes(bitmap).also { check(it.isNotEmpty()) }
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawSegments(canvas: Canvas, path: RunPath) {
        val points = path.flatten()
        if (points.isEmpty()) return
        val left = points.minOf { it.longitude }
        val bottom = points.minOf { it.latitude }
        val width = points.maxOf { it.longitude } - left
        val height = points.maxOf { it.latitude } - bottom
        // 정지 상태나 한 점만 측정한 경우에도 유한한 좌표를 사용한다.
        val span = maxOf(width, height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GREEN
            strokeWidth = 10f
            style = Paint.Style.STROKE
        }
        if (span == 0.0) {
            canvas.drawPoint(SIZE / 2f, SIZE / 2f, paint)
            return
        }
        val scale = (SIZE - 2 * PADDING) / span
        val offsetX = (SIZE - width * scale) / 2
        val offsetY = (SIZE - height * scale) / 2
        for (segment in path) {
            if (segment.isEmpty()) continue
            val line = Path()
            segment.forEachIndexed { index, point ->
                val x = ((point.longitude - left) * scale + offsetX).toFloat()
                val y = (SIZE - ((point.latitude - bottom) * scale + offsetY)).toFloat()
                if (index == 0) line.moveTo(x, y) else line.lineTo(x, y)
                if (segment.size == 1) canvas.drawPoint(x, y, paint)
            }
            canvas.drawPath(line, paint)
        }
    }

    private companion object {
        const val SIZE = 400
        const val PADDING = 50
    }
}
