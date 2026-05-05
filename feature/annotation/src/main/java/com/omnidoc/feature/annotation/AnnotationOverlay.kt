package com.omnidoc.feature.annotation

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import java.util.UUID

@Composable
fun AnnotationOverlay(
    modifier: Modifier = Modifier,
    strokes: List<InkStroke> = emptyList(),
    style: AnnotationStyle = AnnotationStyle(colorArgb = 0xFFFFD54F, strokeWidth = 3f),
    onStrokeCommitted: (InkStroke) -> Unit = {}
) {
    val activePoints = remember { mutableStateOf<List<Offset>>(emptyList()) }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start -> activePoints.value = listOf(start) },
                    onDrag = { change, _ ->
                        activePoints.value = activePoints.value + change.position
                    },
                    onDragEnd = {
                        val points = activePoints.value
                        if (points.size > 1) {
                            onStrokeCommitted(
                                InkStroke(
                                id = UUID.randomUUID().toString(),
                                points = points,
                                style = style
                            )
                            )
                        }
                        activePoints.value = emptyList()
                    }
                )
            }
    ) {
        fun drawStroke(points: List<Offset>, s: AnnotationStyle) {
            if (points.size < 2) return
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(
                path = path,
                color = Color(s.colorArgb.toULong()),
                style = Stroke(width = s.strokeWidth)
            )
        }

        strokes.forEach { drawStroke(it.points, it.style) }
        drawStroke(activePoints.value, style)
    }
}
