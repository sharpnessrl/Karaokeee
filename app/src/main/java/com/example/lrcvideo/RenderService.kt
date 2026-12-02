package com.example.lrcvideo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.content.ContentValues
import androidx.core.app.NotificationCompat
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.*
import com.google.common.collect.ImmutableList
import java.io.File

class RenderService : Service() {

    companion object {
        const val CH = "render"
        const val NOTIF = 1
        const val ACTION_PROGRESS = "com.example.lrcvideo.PROGRESS"
        const val ACTION_DONE = "com.example.lrcvideo.DONE"
    }

    private val ui = Handler(Looper.getMainLooper())
    private var tr: Transformer? = null
    private var renderStart = 0L
    private var finished = false
    private val ph = ProgressHolder()
    private lateinit var out: File
    private var totalFrames = 0

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannel()
        val notif = build("Подготовка файлов", "", 0, true)
        startForeground(NOTIF, notif)

        val a = Uri.parse(intent!!.getStringExtra("audio")!!)
        val l = Uri.parse(intent.getStringExtra("lrc")!!)
        val c = Uri.parse(intent.getStringExtra("cover")!!)
        val bg = intent.getStringExtra("bg")?.let { Uri.parse(it) }
        val v  = intent.getStringExtra("bgVideo")?.let { Uri.parse(it) }
        val audioFromVideo = intent.getBooleanExtra("audioFromVideo", false)

        sendStage("Чтение файлов", 0)
        val lines = parseLrc(contentResolver.openInputStream(l)!!.bufferedReader().readText())
        val coverBmp = contentResolver.openInputStream(c)!!.use { BitmapFactory.decodeStream(it) }
        val bgBmp = if (bg != null) contentResolver.openInputStream(bg)!!.use { BitmapFactory.decodeStream(it) } else null

        sendStage("Анализ аудио", 5)
        val mmr = MediaMetadataRetriever().apply { setDataSource(this@RenderService, a) }
        val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        totalFrames = (durMs / 1000.0 * 30).toInt()
        mmr.release()

        sendStage("Инициализация рендера", 10)
        val overlay = OverlayEffect(ImmutableList.of(LyricsRenderer(coverBmp, lines, bgBmp, v != null)))
        val effects = Effects(java.util.Collections.emptyList(), listOf<Effect>(overlay))

        val videoSeq: EditedMediaItemSequence
        if (v != null) {
            sendStage("Подготовка видеофона", 15)
            val vmmr = MediaMetadataRetriever().apply { setDataSource(this@RenderService, v) }
            val bgDur = (vmmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L).coerceAtLeast(1L)
            vmmr.release()
            val items = ArrayList<EditedMediaItem>()
            var left = durMs
            while (left > 0) {
                val end = minOf(bgDur, left)
                val clip = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(0).setEndPositionUs(end * 1000).build()
                val mi = MediaItem.fromUri(v).buildUpon().setClippingConfiguration(clip).build()
                items += EditedMediaItem.Builder(mi).setRemoveAudio(!audioFromVideo).setEffects(effects).build()
                left -= end
            }
            videoSeq = EditedMediaItemSequence(items)
        } else {
            val black = File(cacheDir, "black.png").also {
                Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
                    .compress(Bitmap.CompressFormat.PNG, 100, it.outputStream())
            }
            val video = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(black)))
                .setFrameRate(30).setEffects(effects).build()
            videoSeq = EditedMediaItemSequence(listOf(video))
        }

        sendStage("Создание композиции", 20)
        val sound = EditedMediaItem.Builder(MediaItem.fromUri(a)).setRemoveVideo(true).build()
        val comp = Composition.Builder(listOf(videoSeq, EditedMediaItemSequence(listOf(sound)))).build()

        out = File(cacheDir, "out.mp4").also { it.delete() }
        sendStage("Запуск рендера", 25)
        tr = Transformer.Builder(this).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, r: ExportResult) { finish(true, "Готово! Видео в Movies/LrcVideo") }
            override fun onError(composition: Composition, r: ExportResult, e: ExportException) { finish(false, "Ошибка: ${e.message}") }
        }).build()
        renderStart = System.currentTimeMillis()
        tr!!.start(comp, out.absolutePath)
        tick()
        return START_NOT_STICKY
    }

    private fun tick() {
        if (finished) return
        val state = tr!!.getProgress(ph)
        if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
            val p = ph.progress
            val currentFrame = (p / 100.0 * totalFrames).toInt()
            val elapsed = System.currentTimeMillis() - renderStart
            val rem = if (p > 0) (elapsed * 100.0 / p - elapsed).toLong() else -1L
            val fps = if (elapsed > 0) currentFrame / (elapsed / 1000.0) else 0.0
            
            val stage = if (p < 30) "Кодирование начала"
                       else if (p < 70) "Рендер середины"
                       else if (p < 95) "Завершение"
                       else "Финализация"
            
            val txt = if (rem >= 0) "Кадр $currentFrame/$totalFrames • ~${fmt(rem)}" 
                     else "Кадр $currentFrame/$totalFrames • ${String.format("%.1f", fps)} к/с"
            
            nm().notify(NOTIF, build("$stage: $p%", txt, p, true))
            sendBroadcast(Intent(ACTION_PROGRESS).setPackage(packageName)
                .putExtra("p", p).putExtra("rem", rem)
                .putExtra("frame", currentFrame).putExtra("total", totalFrames)
                .putExtra("fps", fps).putExtra("stage", stage))
        }
        ui.postDelayed({ tick() }, 500)
    }

    private fun sendStage(stage: String, progress: Int) {
        nm().notify(NOTIF, build(stage, "", progress, true))
        sendBroadcast(Intent(ACTION_PROGRESS).setPackage(packageName)
            .putExtra("p", progress).putExtra("rem", -1L)
            .putExtra("frame", 0).putExtra("total", totalFrames)
            .putExtra("fps", 0.0).putExtra("stage", stage))
    }

    private fun finish(ok: Boolean, msg: String) {
        finished = true
        nm().notify(NOTIF, build(if (ok) "Рендер завершён" else "Ошибка рендера", msg, if (ok) 100 else 0, false))
        if (ok) save()
        sendBroadcast(Intent(ACTION_DONE).setPackage(packageName).putExtra("ok", ok).putExtra("msg", msg))
        stopForeground(true)
        stopSelf()
    }

    private fun save() {
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "lyrics_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LrcVideo")
        }
        val u = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)!!
        contentResolver.openOutputStream(u)!!.use { o -> out.inputStream().use { it.copyTo(o) } }
    }

    private fun build(title: String, text: String, p: Int, ongoing: Boolean): Notification =
        NotificationCompat.Builder(this, CH)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText(text)
            .setProgress(100, p, false).setOngoing(ongoing)
            .setOnlyAlertOnce(true).build()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26)
            nm().createNotificationChannel(NotificationChannel(CH, "Рендер", NotificationManager.IMPORTANCE_LOW))
    }

    private fun nm() = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
    private fun fmt(s: Long) = "${s / 60}:${"%02d".format(s % 60)}"
}
