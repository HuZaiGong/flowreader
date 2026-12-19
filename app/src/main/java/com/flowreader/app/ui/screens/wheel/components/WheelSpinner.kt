package com.flowreader.app.ui.screens.wheel.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.flowreader.app.domain.model.WheelItem
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun WheelSpinner(
    items: List<WheelItem>,
    rotationProvider: () -> Float,
    modifier: Modifier = Modifier,
    size: Dp = 300.dp
) {
    if (items.isEmpty()) return

    val sliceAngle = 360f / items.size
    val itemColors = remember(items) { items.map { Color(it.colorValue) } }
    val textPaint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 28f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }
    }

    // The rotation is read in the graphics-layer lambda (draw phase), so the 60 FPS spin never
    // recomposes WheelScreen or this Canvas. All the unrotated circles are symmetric, so rotating
    // the whole layer equals the old canvas translate/rotate/restore around the slice drawing.
    Canvas(
        modifier = modifier
            .size(size)
            .graphicsLayer { rotationZ = rotationProvider() }
    ) {
        val canvasWidth = this.size.width
        val canvasHeight = this.size.height
        val center = Offset(canvasWidth / 2, canvasHeight / 2)
        val radius = kotlin.math.min(canvasWidth, canvasHeight) / 2
        val arcTopLeft = Offset(center.x - radius, center.y - radius)
        val arcSize = Size(radius * 2, radius * 2)

        items.forEachIndexed { index, item ->
            val startAngle = index * sliceAngle - 90f

            drawArc(
                color = itemColors[index].copy(alpha = 0.8f),
                startAngle = startAngle,
                sweepAngle = sliceAngle,
                useCenter = true,
                topLeft = arcTopLeft,
                size = arcSize
            )

            drawArc(
                color = Color.White.copy(alpha = 0.3f),
                startAngle = startAngle,
                sweepAngle = sliceAngle,
                useCenter = true,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2f)
            )

            val textAngle = startAngle + sliceAngle / 2
            val textRad = Math.toRadians(textAngle.toDouble())
            val textRadius = radius * 0.65f
            val textX = center.x + textRadius * cos(textRad).toFloat()
            val textY = center.y + textRadius * sin(textRad).toFloat()

            drawContext.canvas.nativeCanvas.apply {
                save()
                translate(textX, textY)

                val normalizedAngle = ((textAngle % 360) + 360) % 360
                if (normalizedAngle in 0f..180f) {
                    rotate(textAngle - 90f)
                } else {
                    rotate(textAngle + 90f)
                }

                val displayText = if (item.label.length > 8) {
                    item.label.take(7) + "…"
                } else {
                    item.label
                }
                drawText(displayText, 0f, 0f, textPaint)
                restore()
            }
        }

        drawCircle(color = Color.White, radius = 20f)
        drawCircle(color = Color(0xFF666666), radius = 15f)
        drawCircle(
            color = Color(0xFF333333),
            radius = radius - 2f,
            style = Stroke(width = 4f)
        )
    }
}

/**
 * 转盘指针
 */
@Composable
fun WheelPointer(
    modifier: Modifier = Modifier
) {
    Canvas(
        modifier = modifier.size(40.dp)
    ) {
        val path = Path().apply {
            moveTo(size.width / 2, size.height)
            lineTo(0f, 0f)
            lineTo(size.width, 0f)
            close()
        }

        drawPath(
            path = path,
            color = Color(0xFFFF0000)
        )
        drawPath(
            path = path,
            color = Color(0xFFCC0000),
            style = Stroke(width = 2f)
        )
    }
}
