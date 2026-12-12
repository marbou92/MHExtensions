package eu.kanade.tachiyomi.extension.all.manhuarmtl

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.min

// TextPaint stays in this class so the main source loads without it.
internal object ManhuaTextDraw {

    fun drawBoxText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        imgWidth: Float,
        imgHeight: Float,
        overlayScale: Float,
    ) {
        // ===== Font size calculation (the site's own formula) =====
        // 1. baseFontSize = min(sqrt(w*h)/sqrt(len), w/len, h/2)
        // 2. Clamp to [8, 64]; 3. ×2 (site's 200% sizing); 4. Clamp to [8, 64]
        val textLength = text.length
        val boxArea = w * h
        val areaFactor = Math.sqrt(boxArea.toDouble()) / Math.sqrt(textLength.toDouble())
        val widthFactor = w.toDouble() / textLength
        val heightFactor = h.toDouble() / 2.0
        val rawBase = minOf(areaFactor, widthFactor, heightFactor)
        val clampedBase = rawBase.coerceIn(8.0, 64.0)
        val finalSize = clampedBase * 2.0
        val siteFontSize = finalSize.toFloat().coerceIn(8f, 64f)
        // Optional user scale (default 1.0 = site-exact size)
        val fontSize = (siteFontSize * overlayScale).coerceIn(6f, 120f)

        // Outline width: max(0.75, fontSize * 0.08)
        val outlineWidth = maxOf(0.75f, fontSize * 0.08f)

        // maxWidth = w * 1.4 (text may extend beyond its box), but never
        // wider than the image itself. At 135% scale, edge boxes used to
        // lay their text out past the bitmap border where it got clipped
        // ("text goes out of the screen").
        val maxWidth = min(w * 1.4f, imgWidth).toInt().coerceAtLeast(8)

        // Stroke paint (white outline. 4-corner shadow simulation)
        // Using "casual" font family for a more comic/manga look (closest to Anime Ace)
        val strokePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = fontSize
            typeface = Typeface.create("casual", Typeface.BOLD)
            style = Paint.Style.STROKE
            strokeWidth = outlineWidth * 2
        }

        // Fill paint (black text)
        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = fontSize
            typeface = Typeface.create("casual", Typeface.BOLD)
        }

        // Use StaticLayout for word-wrapping within maxWidth
        // (handles Arabic/RTL shaping and joining automatically)
        // Line spacing multiplier 1.2 to match site's line-height
        @Suppress("DEPRECATION")
        val strokeLayout = StaticLayout(text, strokePaint, maxWidth, Layout.Alignment.ALIGN_CENTER, 1.2f, 0f, false)

        @Suppress("DEPRECATION")
        val fillLayout = StaticLayout(text, fillPaint, maxWidth, Layout.Alignment.ALIGN_CENTER, 1.2f, 0f, false)

        val textHeight = strokeLayout.height.toFloat()
        val boxCenterX = x + w / 2f

        val layoutWidth = maxWidth.toFloat()
        val translateX = (boxCenterX - layoutWidth / 2f).coerceIn(0f, (imgWidth - layoutWidth).coerceAtLeast(0f))
        val translateY = (y + (h - textHeight) / 2f).coerceIn(0f, (imgHeight - textHeight).coerceAtLeast(0f))

        canvas.save()
        canvas.translate(translateX, translateY)
        // Draw stroke (outline) first, then fill on top
        strokeLayout.draw(canvas)
        fillLayout.draw(canvas)
        canvas.restore()
    }
}
