package com.budgetwidget.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import com.budgetwidget.app.data.PacingStatus
import kotlin.math.roundToInt

object PacingBarBitmapRenderer {

    private const val COLOR_GREEN_START = 0xFF16A34A.toInt()
    private const val COLOR_GREEN_END = 0xFF22C55E.toInt()
    private const val COLOR_AMBER_START = 0xFFD97706.toInt()
    private const val COLOR_AMBER_END = 0xFFF59E0B.toInt()
    private const val COLOR_RED_START = 0xFFDC2626.toInt()
    private const val COLOR_RED_END = 0xFFEF4444.toInt()

    /**
     * Renders a crisp, density-aware pacing bar with a vertical white pace marker tick
     * indicating where today sits within the payday cycle.
     */
    fun renderPacingBar(
        context: Context,
        spendFraction: Float,
        paceFraction: Float,
        status: PacingStatus,
        widthDp: Int = 320,
        heightDp: Int = 18
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val widthPx = (widthDp * density).roundToInt().coerceAtLeast(120)
        val heightPx = (heightDp * density).roundToInt().coerceAtLeast(18)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val barHeight = heightPx * 0.52f
        val barTop = (heightPx - barHeight) / 2f
        val barBottom = barTop + barHeight
        val radius = barHeight / 2f
        val horizontalPad = 3f * density
        val trackLeft = horizontalPad
        val trackRight = widthPx - horizontalPad
        val trackWidth = (trackRight - trackLeft).coerceAtLeast(1f)

        // Track background
        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x26FFFFFF
            style = Paint.Style.FILL
        }
        val trackRect = RectF(trackLeft, barTop, trackRight, barBottom)
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)

        // Fill bar
        val clampedSpend = spendFraction.coerceIn(0f, 1f)
        if (clampedSpend > 0.005f) {
            val fillRight = (trackLeft + trackWidth * clampedSpend).coerceAtLeast(trackLeft + barHeight)
            val (startColor, endColor) = when (status) {
                PacingStatus.ON_TRACK -> COLOR_GREEN_START to COLOR_GREEN_END
                PacingStatus.CAUTION -> COLOR_AMBER_START to COLOR_AMBER_END
                PacingStatus.DANGER -> COLOR_RED_START to COLOR_RED_END
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                shader = LinearGradient(
                    trackLeft,
                    0f,
                    fillRight,
                    0f,
                    startColor,
                    endColor,
                    Shader.TileMode.CLAMP
                )
            }
            val fillRect = RectF(trackLeft, barTop, fillRight.coerceAtMost(trackRight), barBottom)
            canvas.drawRoundRect(fillRect, radius, radius, fillPaint)
        }

        // Crisp vertical pace marker tick
        val clampedPace = paceFraction.coerceIn(0.02f, 0.98f)
        val tickX = trackLeft + trackWidth * clampedPace
        val tickWidth = 2.4f * density
        val tickHaloWidth = 4.5f * density

        val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x990D0E12.toInt()
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(
            RectF(
                tickX - tickHaloWidth / 2f,
                1f * density,
                tickX + tickHaloWidth / 2f,
                heightPx - 1f * density
            ),
            tickHaloWidth / 2f,
            tickHaloWidth / 2f,
            haloPaint
        )

        val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(
            RectF(
                tickX - tickWidth / 2f,
                1.5f * density,
                tickX + tickWidth / 2f,
                heightPx - 1.5f * density
            ),
            tickWidth / 2f,
            tickWidth / 2f,
            tickPaint
        )

        return bitmap
    }

    /**
     * Renders the semi-transparent dark glass background bitmap with configurable opacity
     * and subtle 1dp #33FFFFFF border stroke.
     */
    fun renderGlassBackground(
        context: Context,
        opacity: Float,
        widthDp: Int = 340,
        heightDp: Int = 320
    ): Bitmap {
        val density = context.resources.displayMetrics.density
        val widthPx = (widthDp * density).roundToInt().coerceAtLeast(240)
        val heightPx = (heightDp * density).roundToInt().coerceAtLeast(220)

        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val alphaInt = (opacity.coerceIn(0.35f, 1.0f) * 255f).roundToInt()
        val fillColor = Color.argb(alphaInt, 0x14, 0x14, 0x1A)
        val cornerRadius = 24f * density
        val strokeWidth = 1f * density
        val halfStroke = strokeWidth / 2f

        val rect = RectF(halfStroke, halfStroke, widthPx - halfStroke, heightPx - halfStroke)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x33FFFFFF
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)

        return bitmap
    }
}
