package com.example.lrcvideo

import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.effect.BitmapOverlay

data class Line(val t: Double, val text: String)

fun parseLrc(src: String): List<Line> {
    val tag = Regex("\\[(\\d+):(\\d+(?:\\.\\d+)?)\\]")
    val out = ArrayList<Line>()
    for (raw in src.lines()) {
        val tags = tag.findAll(raw).toList()
        if (tags.isEmpty()) continue
        val text = raw.substring(tags.last().range.last + 1).trim()
        if (text.isEmpty()) continue
        tags.forEach { out += Line(it.groupValues[1].toInt() * 60 + it.groupValues[2].toDouble(), text) }
    }
    return out.sortedBy { it.t }
}

/** Кадр 1280x720: справа обложка, слева закруглённое окно; строки выезжают снизу вверх. */
class LyricsRenderer(
    cover: Bitmap,
    private val lines: List<Line>,
    background: Bitmap? = null
) : BitmapOverlay() {
    private val W = 1280; private val H = 720
    private val panel = RectF(50f, 60f, 700f, 660f)
    private val coverRect = RectF(790f, 140f, 1230f, 580f)
    private val coverBmp: Bitmap
    private val bg: Bitmap
    private val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; typeface = Typeface.DEFAULT_BOLD; color = Color.WHITE }
    private val layouts: List<StaticLayout>
    private val gap = 34f
    private val anchor = 540f   // низ окна: активная строка встаёт сюда, старые уезжают вверх

    init {
        val s = minOf(cover.width, cover.height)
        val sq = Bitmap.createBitmap(cover, (cover.width - s) / 2, (cover.height - s) / 2, s, s)
        coverBmp = Bitmap.createScaledBitmap(sq, 440, 440, true)
        bg = if (background != null) {
            cropToFill(background, W, H).also { Canvas(it).drawColor(Color.argb(110, 0, 0, 0)) }
        } else {
            val small = Bitmap.createScaledBitmap(sq, 24, 24, true)
            Bitmap.createScaledBitmap(small, W, H, true).also { Canvas(it).drawColor(Color.argb(120, 0, 0, 0)) }
        }
        layouts = lines.map {
            StaticLayout.Builder.obtain(it.text, 0, it.text.length, tp, 560)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        }
    }

    private fun cropToFill(src: Bitmap, w: Int, h: Int): Bitmap {
        val scale = maxOf(w.toFloat() / src.width, h.toFloat() / src.height)
        val sw = (w / scale).toInt().coerceIn(1, src.width)
        val sh = (h / scale).toInt().coerceIn(1, src.height)
        val crop = Bitmap.createBitmap(src, (src.width - sw) / 2, (src.height - sh) / 2, sw, sh)
        return Bitmap.createScaledBitmap(crop, w, h, true)
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap = frame(presentationTimeUs / 1e6)

    private fun ease(x: Double): Float { val c = x.coerceIn(0.0, 1.0); return (1 - Math.pow(1 - c, 3.0)).toFloat() }
    private fun alphaAt(a: Int) = if (a < 0) 0f else (1f - 0.22f * a).coerceAtLeast(0f)

    private fun frame(t: Double): Bitmap {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawBitmap(bg, 0f, 0f, null)

        // обложка с закруглёнными краями и тенью
        val sh = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; setShadowLayer(40f, 0f, 16f, Color.argb(160, 0, 0, 0)) }
        c.drawRoundRect(coverRect, 48f, 48f, sh)
        c.save(); c.clipPath(Path().apply { addRoundRect(coverRect, 48f, 48f, Path.Direction.CW) })
        c.drawBitmap(coverBmp, coverRect.left, coverRect.top, null); c.restore()

        // простое закруглённое окно
        val rr = Path().apply { addRoundRect(panel, 40f, 40f, Path.Direction.CW) }
        c.save(); c.clipPath(rr)
        c.drawRoundRect(panel, 40f, 40f, Paint().apply { color = Color.argb(170, 12, 12, 16) })

        // текст: новая строка появляется снизу и поднимается, старые уезжают вверх
        var active = -1
        for (i in lines.indices) if (lines[i].t <= t) active = i else break
        if (active >= 0) {
            val e = ease((t - lines[active].t) / 0.6)
            val p = Paint(tp)
            for (k in maxOf(0, active - 5)..active) {
                val a = active - k
                fun top(age: Int): Float {
                    if (age < 0) return anchor + 70f   // ещё не появилась: ниже окна, обрезана
                    var y = anchor - layouts[active].height
                    for (j in 1..age) y -= layouts[active - j].height + gap
                    return y
                }
                val y = top(a - 1) + (top(a) - top(a - 1)) * e
                val al = alphaAt(a - 1) + (alphaAt(a) - alphaAt(a - 1)) * e
                if (al <= 0.01f) continue
                p.alpha = (255 * al).toInt()
                c.save(); c.translate(panel.left + 45f, panel.top + y)
                layouts[k].paint.alpha = p.alpha; layouts[k].draw(c); c.restore()
            }
        }
        c.restore()
        return bmp
    }
}
