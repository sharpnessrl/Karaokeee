
package com.example.lrcvideo

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.effect.BitmapOverlay
import kotlin.math.*

data class Line(val t: Double, val text: String)

fun parseLrc(src: String): List<Line> {
    val tag = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\]")
    val result = mutableListOf<Line>()

    for (raw in src.lines()) {
        val matches = tag.findAll(raw).toList()
        if (matches.isEmpty()) continue

        val lyric = raw.substring(matches.last().range.last + 1).trim()
        if (lyric.isEmpty()) continue

        matches.forEach {
            result.add(
                Line(
                    it.groupValues[1].toInt() * 60 +
                        it.groupValues[2].toDouble(),
                    lyric
                )
            )
        }
    }

    return result.sortedBy { it.t }
}

class LyricsRenderer(
    cover: Bitmap,
    private val lines: List<Line>,
    background: Bitmap?,
    private val cfg: RenderConfig
) : BitmapOverlay() {

    private val width = cfg.width
    private val height = cfg.height

    private val coverBitmap: Bitmap
    private val backgroundBitmapInternal: Bitmap

    val backgroundBitmap: Bitmap
        get() = backgroundBitmapInternal

    val glassPanelRect: RectF
        get() = RectF(panelRect)

    private val coverRect: RectF
    private val panelRect: RectF
    private val titleRect: RectF
    private val progressRect: RectF

    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = if (cfg.layout == LayoutPreset.VERTICAL) 48f else 42f
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        shadowLayer(3f, 0f, 2f, Color.BLACK)
    }

    private val layouts: List<StaticLayout>

    init {
        val side = minOf(cover.width, cover.height)

        val square = Bitmap.createBitmap(
            cover,
            (cover.width - side) / 2,
            (cover.height - side) / 2,
            side,
            side
        )

        val coverSize = when (cfg.layout) {
            LayoutPreset.VERTICAL -> 560
            LayoutPreset.SPLIT -> 220
            LayoutPreset.HORIZONTAL -> 480
        }

        coverBitmap = Bitmap.createScaledBitmap(
            square,
            coverSize,
            coverSize,
            true
        )

        backgroundBitmapInternal = when {
            cfg.useGreenscreen -> Bitmap.createBitmap(
                width,
                height,
                Bitmap.Config.ARGB_8888
            ).also {
                Canvas(it).drawColor(Color.rgb(0, 255, 0))
            }

            background != null -> cropToFill(background, width, height)

            else -> Bitmap.createScaledBitmap(
                square,
                width,
                height,
                true
            )
        }

        when (cfg.layout) {
            LayoutPreset.VERTICAL -> {
                coverRect = RectF(80f, 70f, 640f, 630f)
                panelRect = RectF(40f, 680f, 680f, 1230f)
                titleRect = RectF(40f, 630f, 680f, 675f)
                progressRect = RectF(40f, 1200f, 680f, 1220f)
            }

            LayoutPreset.SPLIT -> {
                coverRect = RectF(40f, 60f, 260f, 280f)
                panelRect = RectF(300f, 40f, 1240f, 680f)
                titleRect = RectF(40f, 320f, 280f, 420f)
                progressRect = RectF(40f, 460f, 280f, 490f)
            }

            else -> {
                coverRect = RectF(60f, 120f, 540f, 600f)
                panelRect = RectF(600f, 60f, 1240f, 660f)
                titleRect = RectF(60f, 35f, 540f, 105f)
                progressRect = RectF(60f, 620f, 540f, 650f)
            }
        }

        val textWidth = (panelRect.width() - 80f).toInt()

        layouts = lines.map {
            StaticLayout.Builder.obtain(
                it.text,
                0,
                it.text.length,
                textPaint,
                textWidth
            )
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()
        }
    }

    private fun cropToFill(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap {
        val scale = maxOf(
            targetWidth.toFloat() / source.width,
            targetHeight.toFloat() / source.height
        )

        val scaledWidth = (source.width * scale).toInt()
        val scaledHeight = (source.height * scale).toInt()

        val scaled = Bitmap.createScaledBitmap(
            source,
            scaledWidth,
            scaledHeight,
            true
        )

        return Bitmap.createBitmap(
            scaled,
            (scaledWidth - targetWidth) / 2,
            (scaledHeight - targetHeight) / 2,
            targetWidth,
            targetHeight
        )
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val time = presentationTimeUs / 1_000_000.0
        val duration = cfg.durationMs / 1000.0

        return drawFrame(time, duration)
    }

    private fun drawFrame(
        time: Double,
        duration: Double
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(
            width,
            height,
            Bitmap.Config.ARGB_8888
        )

        val canvas = Canvas(bitmap)

        drawCover(canvas)
        drawTitle(canvas)

        if (cfg.showProgressBar) {
            drawProgress(canvas, time, duration)
        }

        drawLyrics(canvas, time)

        return bitmap
    }

    private fun drawCover(canvas: Canvas) {
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            setShadowLayer(32f, 0f, 12f, Color.BLACK)
        }

        canvas.drawRoundRect(
            coverRect,
            42f,
            42f,
            shadow
        )

        canvas.save()

        val path = Path().apply {
            addRoundRect(
                coverRect,
                42f,
                42f,
                Path.Direction.CW
            )
        }

        canvas.clipPath(path)

        canvas.drawBitmap(
            coverBitmap,
            null,
            coverRect,
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        )

        canvas.restore()

        if (cfg.showFrame) {
            val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 7f
                color = Color.argb(230, 255, 255, 255)
            }

            val rect = RectF(coverRect).apply {
                inset(4f, 4f)
            }

            canvas.drawRoundRect(
                rect,
                38f,
                38f,
                frame
            )
        }
    }

    private fun drawTitle(canvas: Canvas) {
        if (!cfg.showTitle) return

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 28f
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setShadowLayer(4f, 0f, 2f, Color.BLACK)
        }

        canvas.drawText(
            cfg.title.orEmpty(),
            titleRect.centerX(),
            titleRect.centerY() + 10f,
            paint
        )
    }

    private fun drawProgress(
        canvas: Canvas,
        time: Double,
        duration: Double
    ) {
        if (duration <= 0) return

        when (cfg.progressStyle) {
            ProgressStyle.THUMBNAILS ->
                drawThumbnailProgress(canvas, time, duration)

            ProgressStyle.WAVE ->
                drawWaveProgress(canvas, time, duration)

            ProgressStyle.MUSIC ->
                drawMusicProgress(canvas, time, duration)
        }
    }

    private fun drawProgressBackground(canvas: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(75, 255, 255, 255)
        }

        canvas.drawRoundRect(
            progressRect,
            12f,
            12f,
            paint
        )
    }

    private fun drawThumbnailProgress(
        canvas: Canvas,
        time: Double,
        duration: Double
    ) {
        drawProgressBackground(canvas)

        val progress = (time / duration).toFloat().coerceIn(0f, 1f)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        }

        val filled = RectF(
            progressRect.left,
            progressRect.top,
            progressRect.left + progressRect.width() * progress,
            progressRect.bottom
        )

        canvas.drawRoundRect(
            filled,
            10f,
            10f,
            fill
        )

        val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }

        val x = progressRect.left + progressRect.width() * progress

        canvas.drawLine(
            x,
            progressRect.top - 5f,
            x,
            progressRect.bottom + 5f,
            marker
        )
    }

    private fun drawWaveProgress(
        canvas: Canvas,
        time: Double,
        duration: Double
    ) {
        drawProgressBackground(canvas)

        val progress = (time / duration).toFloat().coerceIn(0f, 1f)
        val count = 100
        val step = progressRect.width() / count

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = maxOf(2f, step * 0.65f)
            strokeCap = Paint.Cap.ROUND
        }

        for (i in 0 until count) {
            val x = progressRect.left + i * step + step / 2f

            val wave = (
                0.5f +
                    0.5f * sin(i * 0.42f)
                )

            val h = 3f + wave * progressRect.height() * 0.8f

            paint.alpha = if (i.toFloat() / count <= progress) {
                255
            } else {
                100
            }

            canvas.drawLine(
                x,
                progressRect.centerY() - h / 2f,
                x,
                progressRect.centerY() + h / 2f,
                paint
            )
        }
    }

    private fun drawMusicProgress(
        canvas: Canvas,
        time: Double,
        duration: Double
    ) {
        drawProgressBackground(canvas)

        val progress = (time / duration).toFloat().coerceIn(0f, 1f)
        val levels = cfg.audioLevels
        val count = 120
        val step = progressRect.width() / count

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            strokeWidth = maxOf(2f, step * 0.7f)
            strokeCap = Paint.Cap.ROUND
        }

        for (i in 0 until count) {
            val x = progressRect.left + i * step + step / 2f

            val index = if (levels.isEmpty()) 0 else
                (i.toFloat() / count * levels.size)
                    .toInt()
                    .coerceIn(0, levels.lastIndex)

            val amplitude = if (levels.isEmpty()) {
                0.1f
            } else {
                levels[index]
            }

            val h = 4f + amplitude * progressRect.height()

            paint.alpha = if (i.toFloat() / count <= progress) {
                255
            } else {
                90
            }

            canvas.drawLine(
                x,
                progressRect.centerY() - h / 2f,
                x,
                progressRect.centerY() + h / 2f,
                paint
            )
        }

        val x = progressRect.left + progressRect.width() * progress

        canvas.drawCircle(
            x,
            progressRect.centerY(),
            7f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
            }
        )
    }

    private fun drawLyrics(
        canvas: Canvas,
        time: Double
    ) {
        val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(14, 255, 255, 255)
        }

        canvas.drawRoundRect(
            panelRect,
            40f,
            40f,
            panelPaint
        )

        val active = lines.indexOfLast { it.t <= time }
        if (active < 0) return

        val gap = 30f
        val range = 4
        val centerY = panelRect.centerY()

        canvas.save()
        canvas.clipRoundRect(
            panelRect,
            40f,
            40f
        )

        for (offset in -range..range) {
            val index = active + offset
            if (index !in layouts.indices) continue

            val distance = abs(offset)
            val layout = layouts[index]

            val alpha = when (distance) {
                0 -> 255
                1 -> 185
                2 -> 115
                3 -> 70
                else -> 35
            }

            val paint = TextPaint(textPaint).apply {
                this.alpha = alpha
            }

            val y = centerY +
                offset * (textPaint.textSize + gap) -
                layout.height / 2f

            canvas.save()

            canvas.translate(
                panelRect.centerX() - layout.width / 2f,
                y
            )

            layout.draw(canvas)

            canvas.restore()
        }

        canvas.restore()
    }
}
