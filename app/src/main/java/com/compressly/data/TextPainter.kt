package com.compressly.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import com.compressly.R
import com.compressly.domain.TextItem
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Draws a caption to a bitmap. The preview and the export share it, so they always match. */
object TextPainter {

    private val INK = Color.rgb(0x2A, 0x16, 0x40)
    private val CREAM = Color.rgb(0xFF, 0xFD, 0xF6)

    fun draw(context: Context, item: TextItem, pictureWidth: Int, pictureHeight: Int): Bitmap {
        val letter = (item.size * min(pictureWidth, pictureHeight)).coerceAtLeast(4f)
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, R.font.fredoka)
            fontVariationSettings = "'wght' 650"
            textSize = letter
        }
        val padX = (letter * 0.42f).roundToInt()
        val padY = (letter * 0.2f).roundToInt()
        val maxWidth = (pictureWidth * 0.92f).roundToInt() - 2 * padX

        fun layout(width: Int) = StaticLayout.Builder
            .obtain(item.text, 0, item.text.length, paint, max(1, width))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 0.95f)
            .build()

        val wide = layout(maxWidth)
        val textWidth = ceil((0 until wide.lineCount).maxOf { wide.getLineWidth(it) }).toInt()
        val body = layout(min(maxWidth, textWidth + 1))

        val bitmap = Bitmap.createBitmap(
            body.width + 2 * padX,
            body.height + 2 * padY,
            Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap)
        val light = luminance(item.color) > 0.5
        if (item.boxed) {
            val round = min(letter * 0.5f, bitmap.height / 2f)
            val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = item.color }
            canvas.drawRoundRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), round, round, box)
        }
        canvas.translate(padX.toFloat(), padY.toFloat())
        if (!item.boxed) {
            // An outline keeps bare letters readable on any footage.
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = letter * 0.16f
            paint.strokeJoin = Paint.Join.ROUND
            paint.color = if (light) INK else CREAM
            body.draw(canvas)
            paint.style = Paint.Style.FILL
        }
        paint.color = when {
            !item.boxed -> item.color
            light -> INK
            else -> CREAM
        }
        body.draw(canvas)
        return bitmap
    }

    private fun luminance(color: Int): Double =
        (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) / 255.0
}
