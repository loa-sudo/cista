package com.cista.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Bespoke vector icons for Cista. (replaces generic placeholder icons).
 */
object CistaIcons {

    val CloverFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "CloverFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Top leaf
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 11.4f)
                curveTo(10.0f, 9.1f, 8.2f, 7.2f, 8.5f, 4.9f)
                curveTo(8.7f, 3.2f, 10.6f, 2.5f, 12f, 4.0f)
                curveTo(13.4f, 2.5f, 15.3f, 3.2f, 15.5f, 4.9f)
                curveTo(15.8f, 7.2f, 14.0f, 9.1f, 12f, 11.4f)
                close()
            }
            // Right leaf
            path(fill = SolidColor(Color.Black)) {
                moveTo(12.6f, 12f)
                curveTo(14.9f, 10.0f, 16.8f, 8.2f, 19.1f, 8.5f)
                curveTo(20.8f, 8.7f, 21.5f, 10.6f, 20.0f, 12f)
                curveTo(21.5f, 13.4f, 20.8f, 15.3f, 19.1f, 15.5f)
                curveTo(16.8f, 15.8f, 14.9f, 14.0f, 12.6f, 12f)
                close()
            }
            // Bottom leaf
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 12.6f)
                curveTo(14.0f, 14.9f, 15.8f, 16.8f, 15.5f, 19.1f)
                curveTo(15.3f, 20.8f, 13.4f, 21.5f, 12f, 20.0f)
                curveTo(10.6f, 21.5f, 8.7f, 20.8f, 8.5f, 19.1f)
                curveTo(8.2f, 16.8f, 10.0f, 14.9f, 12f, 12.6f)
                close()
            }
            // Left leaf
            path(fill = SolidColor(Color.Black)) {
                moveTo(11.4f, 12f)
                curveTo(9.1f, 14.0f, 7.2f, 15.8f, 4.9f, 15.5f)
                curveTo(3.2f, 15.3f, 2.5f, 13.4f, 4.0f, 12f)
                curveTo(2.5f, 10.6f, 3.2f, 8.7f, 4.9f, 8.5f)
                curveTo(7.2f, 8.2f, 9.1f, 10.0f, 11.4f, 12f)
                close()
            }
            // Subtle curved stem
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(12f, 12.5f)
                curveTo(12.2f, 16.2f, 13.0f, 19.8f, 14.6f, 22.0f)
            }
        }.build()
    }

    val CloverOutlined: ImageVector by lazy {
        ImageVector.Builder(
            name = "CloverOutlined",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Top
                moveTo(12f, 11.2f)
                curveTo(10.1f, 9.1f, 8.4f, 7.1f, 8.7f, 4.9f)
                curveTo(8.9f, 3.4f, 10.7f, 2.8f, 12f, 4.1f)
                curveTo(13.3f, 2.8f, 15.1f, 3.4f, 15.3f, 4.9f)
                curveTo(15.6f, 7.1f, 13.9f, 9.1f, 12f, 11.2f)
                close()
                // Right
                moveTo(12.8f, 12f)
                curveTo(14.9f, 10.1f, 16.9f, 8.4f, 19.1f, 8.7f)
                curveTo(20.6f, 8.9f, 21.2f, 10.7f, 19.9f, 12f)
                curveTo(21.2f, 13.3f, 20.6f, 15.1f, 19.1f, 15.3f)
                curveTo(16.9f, 15.6f, 14.9f, 13.9f, 12.8f, 12f)
                close()
                // Bottom
                moveTo(12f, 12.8f)
                curveTo(13.9f, 14.9f, 15.6f, 16.9f, 15.3f, 19.1f)
                curveTo(15.1f, 20.6f, 13.3f, 21.2f, 12f, 19.9f)
                curveTo(10.7f, 21.2f, 8.9f, 20.6f, 8.7f, 19.1f)
                curveTo(8.4f, 16.9f, 10.1f, 14.9f, 12f, 12.8f)
                close()
                // Left
                moveTo(11.2f, 12f)
                curveTo(9.1f, 13.9f, 7.1f, 15.6f, 4.9f, 15.3f)
                curveTo(3.4f, 15.1f, 2.8f, 13.3f, 4.1f, 12f)
                curveTo(2.8f, 10.7f, 3.4f, 8.9f, 4.9f, 8.7f)
                curveTo(7.1f, 8.4f, 9.1f, 10.1f, 11.2f, 12f)
                close()
                // Stem
                moveTo(12f, 13.0f)
                curveTo(12.2f, 16.5f, 13.1f, 19.6f, 14.5f, 21.8f)
            }
        }.build()
    }
}

/**
 * Theme-tinted geometric dragonfly mark drawn crisply at any size.
 */
@Composable
fun CistaDragonflyMark(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Canvas(modifier = modifier) {
        val sx = size.width / 64f
        val sy = size.height / 64f
        val strokeWidth = 1.8f * ((sx + sy) / 2f)

        val upperLeft = Path().apply {
            moveTo(30f * sx, 24f * sy)
            cubicTo(24f * sx, 17f * sy, 11f * sx, 11f * sy, 5f * sx, 14f * sy)
            cubicTo(2f * sx, 16f * sy, 5f * sx, 23f * sy, 15f * sx, 25f * sy)
            cubicTo(22f * sx, 26f * sy, 28f * sx, 26f * sy, 30f * sx, 25f * sy)
            close()
        }
        val upperRight = Path().apply {
            moveTo(34f * sx, 24f * sy)
            cubicTo(40f * sx, 17f * sy, 53f * sx, 11f * sy, 59f * sx, 14f * sy)
            cubicTo(62f * sx, 16f * sy, 59f * sx, 23f * sy, 49f * sx, 25f * sy)
            cubicTo(42f * sx, 26f * sy, 36f * sx, 26f * sy, 34f * sx, 25f * sy)
            close()
        }
        val lowerLeft = Path().apply {
            moveTo(30f * sx, 28f * sy)
            cubicTo(23f * sx, 28f * sy, 11f * sx, 30f * sy, 9f * sx, 34f * sy)
            cubicTo(8f * sx, 37f * sy, 14f * sx, 40f * sy, 22f * sx, 37f * sy)
            cubicTo(27f * sx, 35f * sy, 30f * sx, 31f * sy, 30f * sx, 29f * sy)
            close()
        }
        val lowerRight = Path().apply {
            moveTo(34f * sx, 28f * sy)
            cubicTo(41f * sx, 28f * sy, 53f * sx, 30f * sy, 55f * sx, 34f * sy)
            cubicTo(56f * sx, 37f * sy, 50f * sx, 40f * sy, 42f * sx, 37f * sy)
            cubicTo(37f * sx, 35f * sy, 34f * sx, 31f * sy, 34f * sx, 29f * sy)
            close()
        }
        val thorax = Path().apply {
            moveTo(32f * sx, 19f * sy)
            cubicTo(35.2f * sx, 19f * sy, 36.2f * sx, 23f * sy, 35.5f * sx, 27.5f * sy)
            cubicTo(34.8f * sx, 31f * sy, 33.6f * sx, 32.5f * sy, 32f * sx, 32.5f * sy)
            cubicTo(30.4f * sx, 32.5f * sy, 29.2f * sx, 31f * sy, 28.5f * sx, 27.5f * sy)
            cubicTo(27.8f * sx, 23f * sy, 28.8f * sx, 19f * sy, 32f * sx, 19f * sy)
            close()
        }
        val abdomen = Path().apply {
            moveTo(30.4f * sx, 33.5f * sy)
            lineTo(33.6f * sx, 33.5f * sy)
            lineTo(33.0f * sx, 55.5f * sy)
            cubicTo(32.9f * sx, 56.8f * sy, 31.1f * sx, 56.8f * sy, 31.0f * sx, 55.5f * sy)
            close()
        }

        drawPath(upperLeft, color = tint.copy(alpha = 0.24f), style = Fill)
        drawPath(upperRight, color = tint.copy(alpha = 0.24f), style = Fill)
        drawPath(lowerLeft, color = tint.copy(alpha = 0.16f), style = Fill)
        drawPath(lowerRight, color = tint.copy(alpha = 0.16f), style = Fill)

        val wingStroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawPath(upperLeft, color = tint, style = wingStroke)
        drawPath(upperRight, color = tint, style = wingStroke)
        drawPath(lowerLeft, color = tint, style = wingStroke)
        drawPath(lowerRight, color = tint, style = wingStroke)

        drawCircle(color = tint, radius = 3.5f * ((sx + sy) / 2f), center = Offset(32f * sx, 14.5f * sy))
        drawPath(thorax, color = tint, style = Fill)
        drawPath(abdomen, color = tint, style = Fill)
    }
}
