package com.nmd.assistantkit.ui

import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A soft, coloured glow **around** a circle.
 *
 * **Why it exists.** A glow cannot be drawn in Compose with on-board means: `Modifier.shadow` can
 * only do the grey material shadow, and stacked stroked rings yield rings, not a glow. Here the
 * canvas's shadow layer is used (`setShadowLayer`) - a real blur of the graphics unit, in any
 * colour.
 *
 * **Why the middle is punched out.** A cast shadow is a blurred copy of the shape, *including* its
 * area. Without the punch-out a fully coloured disc would sit behind the icon and a white ground
 * would come out milky green. So the glow is drawn into a layer of its own and the inner circle is
 * erased in it; what stays is the seam alone.
 *
 * **From Android 9 onwards** a shadow layer takes effect on areas with hardware acceleration
 * (API 28); the module starts at 29.
 *
 * **Sparingly.** One intermediate layer per frame. For the assistant's single welcome mark that is
 * nothing; for a list it would be too much.
 *
 * @param color Colour of the glow; its opacity is its strength.
 * @param radius How far it fades out.
 * @param spread How far the glowing shape reaches beyond the circle before it fades.
 */
fun Modifier.assistantCircleGlow(
    color: Color,
    radius: Dp = 24.dp,
    spread: Dp = 0.dp
): Modifier = this.drawWithCache {
    val isVisible = color.alpha > 0f && radius.value > 0f

    val shadowPaint = Paint().apply {
        isAntiAlias = true
        this.color = Color.Transparent.toArgb()
        if (isVisible) setShadowLayer(radius.toPx(), 0f, 0f, color.toArgb())
    }
    val clearPaint = Paint().apply {
        isAntiAlias = true
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    val grow = spread.toPx()

    onDrawBehind {
        if (!isVisible) return@onDrawBehind

        drawIntoCanvas { canvas ->
            val middleX = size.width / 2f
            val middleY = size.height / 2f
            val inner = size.minDimension / 2f
            val outer = inner + grow
            val reach = outer + radius.toPx()

            val layer = canvas.nativeCanvas.saveLayer(
                RectF(middleX - reach, middleY - reach, middleX + reach, middleY + reach),
                null
            )
            canvas.nativeCanvas.drawCircle(middleX, middleY, outer, shadowPaint)
            canvas.nativeCanvas.drawCircle(middleX, middleY, inner, clearPaint)
            canvas.nativeCanvas.restoreToCount(layer)
        }
    }
}