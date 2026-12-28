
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
    val out = ArrayList<Line>()

    for (raw in src.lines()) {
        val tags = tag.findAll(raw).toList()
        if (tags.isEmpty()) continue

        val text = raw.substring(tags.last().range.last + 1).trim()
        if (text.isEmpty()) continue

        tags.forEach {
            out += Line(
                it.groupValues[1].toInt() * 60 +
                    it.groupValues[2].toDouble(),
                text
            )
        }
    }

    return out.sortedBy { it.t }
}

class LyricsRenderer(
    cover: Bitmap,
    private val lines: List<Line>,
    background: Bitmap?,
    private val cfg: RenderConfig
) : BitmapOverlay() {

    private val W = cfg.width
    private val H = cfg.height

    private val coverBmp: Bitmap
    private val bg: Bitmap

    /**
     * Фон для основного видеослоя Media3.
     * Он не рисуется внутри BitmapOverlay.
     */
    val backgroundBitmap: Bitmap
        get() = bg

    /**
     * Координаты стеклянной панели.
     * Используются LiquidGlassEffect.
     */
    val glassPanelRect: RectF
        get() = RectF(panelRect)

    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = if (cfg.layout == LayoutPreset.VERTICAL) 52f else 44f
        typeface = Typeface.DEFAULT_BOLD
        color = Color.WHITE
    }

    private val layouts: List<StaticLayout>
    private val coverRect: RectF
    private val panelRect: RectF
    private val titleRect: RectF?
    private val progressRect: RectF?

    init {
        val s = minOf(cover.width, cover.height)

        val sq = Bitmap.createBitmap(
            cover,
            (cover.width - s) / 2,
            (cover.height - s) / 2,
            s,
            s
        )

        coverBmp = when (cfg.layout) {
            LayoutPreset.VERTICAL ->
                Bitmap.createScaledBitmap(sq, 560, 560, true)

            LayoutPreset.SPLIT ->
                Bitmap.createScaledBitmap(sq, 200, 200, true)

            else ->
                Bitmap.createScaledBitmap(sq, 480, 480, true)
        }

        bg = when {
            cfg.useGreenscreen -> {
                Bitmap.createBitmap(
                    W,
                    H,
                    Bitmap.Config.ARGB_8888
                ).also {
                    Canvas(it).drawColor(Color.rgb(0, 255, 0))
                }
            }

            background != null -> {
                cropToFill(background, W, H).also {
                    Canvas(it).drawColor(
                        Color.argb(110, 0, 0, 0)
                    )
                }
            }

            else -> {
                val small = Bitmap.createScaledBitmap(
                    sq,
                    24,
                    24,
                    true
                )

                Bitmap.createScaledBitmap(
                    small,
                    W,
                    H,
                    true
                ).also {
                    Canvas(it).drawColor(
                        Color.argb(120, 0, 0, 0)
                    )
                }
            }
        }

        when (cfg.layout) {
            LayoutPreset.VERTICAL -> {
                coverRect = RectF(80f, 80f, 640f, 640f)
                panelRect = RectF(40f, 700f, 680f, 1240f)
                titleRect = null
                progressRect = null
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
                titleRect = RectF(60f, 40f, 540f, 110f)
                progressRect = RectF(60f, 620f, 540f, 650f)
            }
        }

        val panelWidth =
            (panelRect.right - panelRect.left - 80).toInt()

        layouts = lines.map {
            StaticLayout.Builder.obtain(
                it.text,
                0,
                it.text.length,
                tp,
                panelWidth
            )
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()
        }
    }

    private fun cropToFill(
        src: Bitmap,
        w: Int,
        h: Int
    ): Bitmap {
        val scale = maxOf(
            w.toFloat() / src.width,
            h.toFloat() / src.height
        )

        val sw = (w / scale).toInt().coerceIn(1, src.width)
        val sh = (h / scale).toInt().coerceIn(1, src.height)

        val crop = Bitmap.createBitmap(
            src,
            (src.width - sw) / 2,
            (src.height - sh) / 2,
            sw,
            sh
        )

        return Bitmap.createScaledBitmap(
            crop,
            w,
            h,
            true
        )
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap =
        frame(
            presentationTimeUs / 1e6,
            cfg.durationMs / 1000.0
        )

    private fun ease(x: Double): Float {
        val c = x.coerceIn(0.0, 1.0)
        return (1 - (1 - c).pow(3.0)).toFloat()
    }

    private fun alphaAt(a: Int): Float =
        if (a < 0) 0f else (1f - 0.22f * a).coerceAtLeast(0f)

    private fun frame(
        t: Double,
        totalSec: Double
    ): Bitmap {

        // Прозрачный кадр: фон находится на отдельном видеослое.
        val bmp = Bitmap.createBitmap(
            W,
            H,
            Bitmap.Config.ARGB_8888
        )

        val c = Canvas(bmp)

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            setShadowLayer(
                40f,
                0f,
                16f,
                Color.argb(160, 0, 0, 0)
            )
        }

        c.drawRoundRect(
            coverRect,
            48f,
            48f,
            shadow
        )

        c.save()
        c.clipPath(
            Path().apply {
                addRoundRect(
                    coverRect,
                    48f,
                    48f,
                    Path.Direction.CW
                )
            }
        )

        c.drawBitmap(
            coverBmp,
            coverRect.left,
            coverRect.top,
            null
        )

        c.restore()

        if (
            cfg.showTitle &&
            cfg.title != null &&
            titleRect != null
        ) {
            val titlePaint = TextPaint(
                Paint.ANTI_ALIAS_FLAG
            ).apply {
                textSize = 28f
                typeface = Typeface.DEFAULT_BOLD
                color = Color.WHITE
                textAlign = Paint.Align.CENTER
            }

            c.drawText(
                cfg.title!!,
                (titleRect.left + titleRect.right) / 2,
                titleRect.top + 40,
                titlePaint
            )
        }

        if (
            cfg.showProgressBar &&
            progressRect != null &&
            totalSec > 0
        ) {
            val progress = (
                t / totalSec
            ).coerceIn(0.0, 1.0).toFloat()

            c.drawRoundRect(
                progressRect,
                8f,
                8f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(80, 255, 255, 255)
                }
            )

            c.drawRoundRect(
                RectF(
                    progressRect.left,
                    progressRect.top,
                    progressRect.left +
                        progress * progressRect.width(),
                    progressRect.bottom
                ),
                8f,
                8f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                }
            )
        }

        val rr = Path().apply {
            addRoundRect(
                panelRect,
                40f,
                40f,
                Path.Direction.CW
            )
        }

        c.save()
        c.clipPath(rr)

        // Только лёгкая прозрачная заливка.
        // Рефракцию фона выполняет LiquidGlassEffect на GPU.
        c.drawRoundRect(
            panelRect,
            40f,
            40f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(10, 255, 255, 255)
            }
        )

        var active = -1

        for (i in lines.indices) {
            if (lines[i].t <= t) {
                active = i
            } else {
                break
            }
        }

        if (active >= 0) {
            val e = ease(
                (t - lines[active].t) / 0.6
            )

            val gap =
                if (cfg.layout == LayoutPreset.VERTICAL) 40f
                else 34f

            val range =
                if (cfg.layout == LayoutPreset.VERTICAL) 5
                else 4

            for (
                k in maxOf(0, active - range)..active
            ) {
                val a = active - k

                val y = when (cfg.textDirection) {
                    TextDirection.BOTTOM -> {
                        val anchor = panelRect.bottom - 80f

                        fun pos(age: Int): Float {
                            if (age < 0) return anchor + 70f

                            var yy =
                                anchor - layouts[active].height

                            for (j in 1..age) {
                                yy -= layouts[active - j].height + gap
                            }

                            return yy
                        }

                        pos(a - 1) +
                            (pos(a) - pos(a - 1)) * e
                    }

                    TextDirection.TOP -> {
                        val anchor = panelRect.top + 80f

                        fun pos(age: Int): Float {
                            if (age < 0) {
                                return anchor - 70f -
                                    layouts[0].height
                            }

                            var yy = anchor

                            for (j in 1..age) {
                                yy += layouts[active - j + 1].height + gap
                            }

                            return yy
                        }

                        pos(a - 1) +
                            (pos(a) - pos(a - 1)) * e
                    }
                }

                val al = alphaAt(a - 1) +
                    (alphaAt(a) - alphaAt(a - 1)) * e

                if (al <= 0.01f) continue

                val layout = layouts[k]
                layout.paint.alpha = (255 * al).toInt()

                val cx =
                    (panelRect.left + panelRect.right) / 2 -
                        layout.width / 2

                c.save()
                c.translate(cx, panelRect.top + y)
                layout.draw(c)
                c.restore()
            }
        }

        c.restore()

        return bmp
    }
}
