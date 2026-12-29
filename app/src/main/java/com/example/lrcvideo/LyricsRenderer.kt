package com.example.lrcvideo

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.effect.BitmapOverlay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class Line(
    val t: Double,
    val text: String
)

fun parseLrc(src: String): List<Line> {
    val tag = Regex("""\[(\d+):(\d+(?:\.\d+)?)\]""")
    val result = mutableListOf<Line>()

    for (raw in src.lines()) {
        val matches = tag.findAll(raw).toList()
        if (matches.isEmpty()) continue

        val lyric = raw.substring(
            matches.last().range.last + 1
        ).trim()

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
    private val cfg: RenderConfig,
    private val progressThumbnails: List<Bitmap> = emptyList()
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

    private val textPaint = TextPaint(
        Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG
    ).apply {
        color = Color.WHITE
        textSize = if (
            cfg.layout == LayoutPreset.VERTICAL
        ) 48f else 42f

        if (cfg.layout == LayoutPreset.PERSPECTIVE) {
            textSize = 40f
        }

        typeface = Typeface.create(
            "sans-serif-medium",
            Typeface.BOLD
        )

        setShadowLayer(
            3f,
            0f,
            2f,
            Color.BLACK
        )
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
            LayoutPreset.PERSPECTIVE -> 280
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
                Canvas(it).drawColor(
                    Color.rgb(0, 255, 0)
                )
            }

            background != null -> cropToFill(
                background,
                width,
                height
            )

            else -> Bitmap.createScaledBitmap(
                square,
                width,
                height,
                true
            )
        }

        when (cfg.layout) {
            LayoutPreset.PERSPECTIVE -> {
                coverRect = RectF(
                    58f, 215f, 338f, 495f
                )

                panelRect = RectF(
                    315f, 350f, 685f, 1018f
                )

                titleRect = RectF(
                    45f, 1050f, 675f, 1120f
                )

                progressRect = RectF(
                    45f, 1168f, 675f, 1192f
                )
            }

            LayoutPreset.VERTICAL -> {
                coverRect = RectF(
                    80f, 70f, 640f, 630f
                )

                panelRect = RectF(
                    40f, 680f, 680f, 1230f
                )

                titleRect = RectF(
                    40f, 630f, 680f, 675f
                )

                progressRect = RectF(
                    40f, 1200f, 680f, 1220f
                )
            }

            LayoutPreset.SPLIT -> {
                coverRect = RectF(
                    40f, 60f, 260f, 280f
                )

                panelRect = RectF(
                    300f, 40f, 1240f, 680f
                )

                titleRect = RectF(
                    40f, 320f, 280f, 420f
                )

                progressRect = RectF(
                    40f, 460f, 280f, 490f
                )
            }

            else -> {
                coverRect = RectF(
                    60f, 120f, 540f, 600f
                )

                panelRect = RectF(
                    600f, 60f, 1240f, 660f
                )

                titleRect = RectF(
                    60f, 35f, 540f, 105f
                )

                progressRect = RectF(
                    60f, 620f, 540f, 650f
                )
            }
        }

        val textWidth = (
            panelRect.width() - 80f
        ).toInt().coerceAtLeast(1)

        layouts = lines.map {
            StaticLayout.Builder.obtain(
                it.text,
                0,
                it.text.length,
                textPaint,
                textWidth
            )
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .build()
        }
    }

    private fun cropToFill(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap {
        val scale = max(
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

    override fun getBitmap(
        presentationTimeUs: Long
    ): Bitmap {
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
            drawProgress(
                canvas,
                time,
                duration
            )
        }

        if (cfg.layout == LayoutPreset.PERSPECTIVE) {
            drawPerspectiveDetails(canvas)
        }

        drawLyrics(canvas, time)

        return bitmap
    }

    private fun drawPerspectiveDetails(canvas: Canvas) {
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(
                38,
                255,
                80,
                80
            )
        }

        val vanishingX = width * 0.42f
        val horizonY = height * 0.34f

        for (i in -10..10) {
            val bottomX = width * (
                0.5f + i * 0.095f
            )

            canvas.drawLine(
                vanishingX,
                horizonY,
                bottomX,
                height.toFloat(),
                gridPaint
            )
        }

        for (i in 1..12) {
            val ratio = i.toFloat() / 12f
            val curvedRatio = ratio * ratio
            val y = horizonY +
                (height - horizonY) * curvedRatio

            canvas.drawLine(
                0f,
                y,
                width.toFloat(),
                y,
                gridPaint
            )
        }

        val panelFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 5f
            color = Color.rgb(
                255,
                46,
                46
            )
            setShadowLayer(
                12f,
                0f,
                3f,
                Color.argb(
                    180,
                    255,
                    20,
                    20
                )
            )
        }

        canvas.drawRoundRect(
            panelRect,
            18f,
            18f,
            panelFrame
        )

        val coverFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
            color = Color.argb(
                210,
                255,
                255,
                255
            )
        }

        canvas.drawRoundRect(
            coverRect,
            24f,
            24f,
            coverFrame
        )
    }

    private fun drawCover(canvas: Canvas) {
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            setShadowLayer(
                32f,
                0f,
                12f,
                Color.BLACK
            )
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
            Paint(
                Paint.ANTI_ALIAS_FLAG or
                    Paint.FILTER_BITMAP_FLAG
            )
        )

        canvas.restore()

        if (cfg.showFrame) {
            val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 7f
                color = Color.argb(
                    230,
                    255,
                    255,
                    255
                )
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
            setShadowLayer(
                4f,
                0f,
                2f,
                Color.BLACK
            )
        }

        val titleX: Float
        val titleY: Float

        if (cfg.layout == LayoutPreset.PERSPECTIVE) {
            paint.color = Color.rgb(
                255,
                62,
                62
            )
            paint.textSize = 34f
            paint.textAlign = Paint.Align.LEFT
            titleX = titleRect.left
            titleY = titleRect.centerY() + 12f
        } else {
            titleX = titleRect.centerX()
            titleY = titleRect.centerY() + 10f
        }

        canvas.drawText(
            cfg.title.orEmpty(),
            titleX,
            titleY,
            paint
        )
    }

    private fun drawProgress(
        canvas: Canvas,
        time: Double,
        duration: Double
    ) {
        if (duration <= 0.0) return

        val progress = (
            time / duration
        ).toFloat().coerceIn(0f, 1f)

        when (cfg.progressStyle) {
            ProgressStyle.THUMBNAILS -> {
                drawThumbnailProgress(
                    canvas,
                    progress
                )
            }

            ProgressStyle.WAVE -> {
                drawWaveProgress(
                    canvas,
                    progress
                )
            }

            ProgressStyle.MUSIC -> {
                drawMusicProgress(
                    canvas,
                    progress
                )
            }

            ProgressStyle.PIXEL -> {
                drawPixelProgress(
                    canvas,
                    progress,
                    duration
                )
            }
        }
    }

    private fun drawProgressBackground(
        canvas: Canvas
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                110,
                0,
                0,
                0
            )
        }

        canvas.drawRoundRect(
            progressRect,
            12f,
            12f,
            paint
        )
    }

    // РЕЖИМ 1: миниатюры кадров видео.

    private fun drawThumbnailProgress(
        canvas: Canvas,
        progress: Float
    ) {
        drawProgressBackground(canvas)

        val clip = Path().apply {
            addRoundRect(
                progressRect,
                10f,
                10f,
                Path.Direction.CW
            )
        }

        canvas.save()
        canvas.clipPath(clip)

        val thumbnails = progressThumbnails

        if (thumbnails.isNotEmpty()) {
            val count = thumbnails.size
            val cellWidth = progressRect.width() / count

            thumbnails.forEachIndexed { index, bitmap ->
                val left = progressRect.left +
                    index * cellWidth

                val target = RectF(
                    left,
                    progressRect.top,
                    left + cellWidth + 1f,
                    progressRect.bottom
                )

                canvas.drawBitmap(
                    bitmap,
                    null,
                    target,
                    Paint(
                        Paint.ANTI_ALIAS_FLAG or
                            Paint.FILTER_BITMAP_FLAG
                    )
                )
            }
        } else {
            // Для изображения вместо видео используем
            // повторяющиеся фрагменты обложки.
            val count = 12
            val cellWidth = progressRect.width() / count

            for (i in 0 until count) {
                val left = progressRect.left +
                    i * cellWidth

                canvas.drawBitmap(
                    coverBitmap,
                    null,
                    RectF(
                        left,
                        progressRect.top,
                        left + cellWidth + 1f,
                        progressRect.bottom
                    ),
                    Paint(
                        Paint.ANTI_ALIAS_FLAG or
                            Paint.FILTER_BITMAP_FLAG
                    )
                )
            }
        }

        val filled = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                65,
                255,
                255,
                255
            )
        }

        canvas.drawRect(
            progressRect.left,
            progressRect.top,
            progressRect.left +
                progressRect.width() * progress,
            progressRect.bottom,
            filled
        )

        canvas.restore()

        drawProgressMarker(
            canvas,
            progress
        )
    }

    // РЕЖИМ 2: плавная волнообразная полоса.

    private fun drawWaveProgress(
        canvas: Canvas,
        progress: Float
    ) {
        drawProgressBackground(canvas)

        val count = 110
        val step = progressRect.width() / count

        val centerY = progressRect.centerY()
        val maxHeight = progressRect.height() * 0.44f

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeWidth = max(
                1.5f,
                step * 0.62f
            )
        }

        for (i in 0 until count) {
            val normalized = i.toFloat() / (count - 1)

            val x = progressRect.left +
                normalized * progressRect.width()

            val wave = (
                sin(i * 0.18f) * 0.5f +
                    sin(i * 0.075f + 1.2f) * 0.3f +
                    sin(i * 0.31f + 2.1f) * 0.2f
                )

            val amplitude = (
                0.35f + abs(wave) * 0.65f
            )

            val h = maxHeight * amplitude

            paint.color = if (normalized <= progress) {
                Color.WHITE
            } else {
                Color.argb(
                    105,
                    255,
                    255,
                    255
                )
            }

            canvas.drawLine(
                x,
                centerY - h,
                x,
                centerY + h,
                paint
            )
        }

        drawProgressMarker(
            canvas,
            progress
        )
    }

    // РЕЖИМ 3: визуализация реальной громкости аудио.

    private fun drawMusicProgress(
        canvas: Canvas,
        progress: Float
    ) {
        drawProgressBackground(canvas)

        val levels = cfg.audioLevels
        val count = 120

        val step = progressRect.width() / count
        val centerY = progressRect.centerY()

        val maxHeight = progressRect.height() * 0.46f

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            strokeWidth = max(
                2f,
                step * 0.65f
            )
        }

        for (i in 0 until count) {
            val normalized = i.toFloat() / count

            val index = if (levels.isEmpty()) {
                0
            } else {
                (
                    normalized * levels.size
                    ).toInt().coerceIn(
                    0,
                    levels.lastIndex
                )
            }

            val amplitude = if (levels.isEmpty()) {
                0f
            } else {
                levels[index].coerceIn(0f, 1f)
            }

            val x = progressRect.left +
                i * step + step / 2f

            val h = max(
                2f,
                amplitude * maxHeight
            )

            paint.color = if (normalized <= progress) {
                Color.WHITE
            } else {
                Color.argb(
                    95,
                    255,
                    255,
                    255
                )
            }

            canvas.drawLine(
                x,
                centerY - h,
                x,
                centerY + h,
                paint
            )
        }

        drawProgressMarker(
            canvas,
            progress
        )
    }

    private fun drawPixelProgress(
        canvas: Canvas,
        progress: Float,
        duration: Double
    ) {
        val railHeight = 8f
        val railY = progressRect.centerY()

        val rail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                125,
                255,
                255,
                255
            )
        }

        canvas.drawRoundRect(
            progressRect.left,
            railY - railHeight / 2f,
            progressRect.right,
            railY + railHeight / 2f,
            railHeight / 2f,
            railHeight / 2f,
            rail
        )

        val filledEnd = progressRect.left +
            progressRect.width() * progress

        val filled = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
        }

        canvas.drawRoundRect(
            progressRect.left,
            railY - railHeight / 2f,
            filledEnd,
            railY + railHeight / 2f,
            railHeight / 2f,
            railHeight / 2f,
            filled
        )

        val thumb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(
                8f,
                0f,
                2f,
                Color.argb(
                    120,
                    0,
                    0,
                    0
                )
            )
        }

        canvas.drawCircle(
            filledEnd,
            railY,
            11f,
            thumb
        )

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                220,
                255,
                255,
                255
            )
            textSize = 20f
            typeface = Typeface.DEFAULT
            setShadowLayer(
                3f,
                0f,
                1f,
                Color.BLACK
            )
        }

        val elapsedSeconds = (duration * progress).toInt()
        val remainingSeconds = (
            duration - elapsedSeconds
        ).toInt().coerceAtLeast(0)

        canvas.drawText(
            formatTime(elapsedSeconds),
            progressRect.left,
            progressRect.top - 10f,
            textPaint
        )

        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(
            "-${formatTime(remainingSeconds)}",
            progressRect.right,
            progressRect.top - 10f,
            textPaint
        )
    }

    private fun formatTime(seconds: Int): String {
        val minutes = seconds / 60
        val remainder = seconds % 60

        return "%d:%02d".format(minutes, remainder)
    }

    private fun drawProgressMarker(
        canvas: Canvas,
        progress: Float
    ) {
        val x = progressRect.left +
            progressRect.width() * progress

        val marker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            setShadowLayer(
                5f,
                0f,
                0f,
                Color.BLACK
            )
        }

        canvas.drawCircle(
            x,
            progressRect.centerY(),
            5f,
            marker
        )
    }

    private fun drawLyrics(
        canvas: Canvas,
        time: Double
    ) {
        val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(
                14,
                255,
                255,
                255
            )
        }

        canvas.drawRoundRect(
            panelRect,
            40f,
            40f,
            panelPaint
        )

        val active = lines.indexOfLast {
            it.t <= time
        }

        if (active < 0) return

        val gap = if (
            cfg.layout == LayoutPreset.PERSPECTIVE
        ) 58f else 58f
        val range = 4
        val centerY = panelRect.centerY()

        val direction = if (
            cfg.textDirection == TextDirection.BOTTOM
        ) {
            -1f
        } else {
            1f
        }

        val clip = Path().apply {
            addRoundRect(
                panelRect,
                40f,
                40f,
                Path.Direction.CW
            )
        }

        canvas.save()
        canvas.clipPath(clip)

        val activeLine = if (active in lines.indices) lines[active] else null
        val transitionProgress = if (activeLine != null) {
            val elapsed = time - activeLine.t
            if (elapsed in 0.0..0.6) {
                elapsed / 0.6
            } else {
                1.0
            }
        } else {
            1.0
        }

        val ease = (
            1.0 - (1.0 - transitionProgress) *
                (1.0 - transitionProgress)
        ).toFloat()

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

            val y = centerY +
                offset * direction *
                (textPaint.textSize + gap) -
                layout.height / 2f

            val transitionShift = if (
                cfg.layout == LayoutPreset.PERSPECTIVE &&
                transitionProgress < 1.0
            ) {
                direction * (
                    textPaint.textSize + gap
                ) * (1f - ease)
            } else {
                0f
            }

            canvas.save()

            canvas.translate(
                panelRect.centerX() -
                    layout.width / 2f,
                y + transitionShift
            )

            val originalAlpha = textPaint.alpha
            textPaint.alpha = alpha

            if (cfg.layout == LayoutPreset.PERSPECTIVE) {
                val paint = layout.paint
                paint.color = if (distance == 0) {
                    Color.rgb(255, 46, 46)
                } else {
                    Color.rgb(130, 130, 130)
                }

                paint.setShadowLayer(
                    if (distance == 0) 8f else 3f,
                    0f,
                    2f,
                    if (distance == 0) {
                        Color.argb(220, 255, 20, 20)
                    } else {
                        Color.BLACK
                    }
                )
            }

            layout.draw(canvas)

            textPaint.alpha = originalAlpha

            canvas.restore()
        }

        canvas.restore()
    }
}