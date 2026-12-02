package com.example.lrcvideo

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.*
import com.google.common.collect.ImmutableList
import java.io.File

class RenderService : Service() {
    companion object {
        const val CHANNEL_ID = "render_channel"
        const val NOTIFICATION_ID = 1
        const val EXTRA_AUDIO = "audio"
        const val EXTRA_LRC = "lrc"
        const val EXTRA_COVER = "cover"
        const val EXTRA_BG = "bg"
        const val EXTRA_VIDEO = "video"
        const val EXTRA_VIDEO_AUDIO = "video_audio"
    }

    private var transformer: Transformer? = null
    private var startTime = 0L
    private var lastProgress = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Рендер видео",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Прогресс рендера видео"
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(channel)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        val audio = intent.getParcelableExtra<Uri>(EXTRA_AUDIO)!!
        val lrc = intent.getParcelableExtra<Uri>(EXTRA_LRC)!!
        val cover = intent.getParcelableExtra<Uri>(EXTRA_COVER)!!
        val bg = intent.getParcelableExtra<Uri>(EXTRA_BG)
        val video = intent.getParcelableExtra<Uri>(EXTRA_VIDEO)
        val videoAudio = intent.getBooleanExtra(EXTRA_VIDEO_AUDIO, false)

        val notification = buildNotification(0, "Подготовка…")
        startForeground(NOTIFICATION_ID, notification)

        Thread {
            try {
                render(audio, lrc, cover, bg, video, videoAudio)
            } catch (e: Exception) {
                Log.e("RenderService", "Ошибка рендера", e)
                updateNotification(-1, "Ошибка: ${e.message}")
            }
            stopSelf()
        }.start()

        return START_NOT_STICKY
    }

    private fun render(
        audio: Uri, lrc: Uri, cover: Uri, bg: Uri?, video: Uri?, videoAudio: Boolean
    ) {
        val lines = parseLrc(contentResolver.openInputStream(lrc)!!.bufferedReader().readText())
        if (lines.isEmpty()) {
            updateNotification(-1, "В .lrc нет строк с временем")
            return
        }

        val coverBmp = contentResolver.openInputStream(cover)!!.use { BitmapFactory.decodeStream(it) }
        val bgBmp = bg?.let { contentResolver.openInputStream(it)!!.use { BitmapFactory.decodeStream(it) } }

        val mmr = android.media.MediaMetadataRetriever().apply { setDataSource(this, audio) }
        val durMs = mmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
        mmr.release()

        val overlay = OverlayEffect(ImmutableList.of(LyricsRenderer(coverBmp, lines, bgBmp, video != null)))
        val effects = Effects(java.util.Collections.emptyList(), listOf<Effect>(overlay))

        val videoSeq: EditedMediaItemSequence
        if (video != null) {
            val vmmr = android.media.MediaMetadataRetriever().apply { setDataSource(this, video) }
            val bgDur = (vmmr.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L).coerceAtLeast(1L)
            vmmr.release()
            val items = ArrayList<EditedMediaItem>()
            var left = durMs
            while (left > 0) {
                val end = minOf(bgDur, left)
                val clip = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(0)
                    .setEndPositionUs(end * 1000)
                    .build()
                val mi = MediaItem.fromUri(video).buildUpon()
                    .setClippingConfiguration(clip)
                    .build()
                items += EditedMediaItem.Builder(mi)
                    .setRemoveAudio(!videoAudio)
                    .setEffects(effects)
                    .build()
                left -= end
            }
            videoSeq = EditedMediaItemSequence(items)
        } else {
            val black = File(cacheDir, "black.png").also {
                Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.BLACK) }
                    .compress(Bitmap.CompressFormat.PNG, 100, it.outputStream())
            }
            val videoItem = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(black)))
                .setFrameRate(30)
                .setEffects(effects).build()
            videoSeq = EditedMediaItemSequence(listOf(videoItem))
        }

        val sound = EditedMediaItem.Builder(MediaItem.fromUri(audio)).setRemoveVideo(true).build()
        val comp = Composition.Builder(listOf(videoSeq, EditedMediaItemSequence(listOf(sound)))).build()

        val out = File(cacheDir, "out.mp4").also { it.delete() }
        startTime = System.currentTimeMillis()

        transformer = Transformer.Builder(this).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, r: ExportResult) {
                save(out)
                updateNotification(100, "Готово! Видео в Movies/LrcVideo")
            }

            override fun onError(composition: Composition, r: ExportResult, e: ExportException) {
                updateNotification(-1, "Ошибка: ${e.message}")
            }
        }).build()

        transformer!!.start(comp, out.absolutePath)
        val ph = ProgressHolder()

        while (true) {
            val state = transformer!!.getProgress(ph)
            if (state == Transformer.PROGRESS_STATE_NOT_STARTED) {
                Thread.sleep(500)
                continue
            }
            if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                val progress = ph.progress.coerceIn(0, 100)
                val eta = calculateETA(progress)
                updateNotification(progress, eta)
                if (progress == 100) break
            }
            if (state == Transformer.PROGRESS_STATE_UNAVAILABLE) {
                updateNotification(0, "Рендер…")
            }
            Thread.sleep(500)
        }
    }

    private fun calculateETA(progress: Int): String {
        if (progress <= 0) return "Осталось: вычисление…"
        val elapsed = System.currentTimeMillis() - startTime
        val speed = progress.toDouble() / elapsed
        val remaining = (100 - progress) / speed
        val minutes = (remaining / 60000).toInt()
        val seconds = ((remaining % 60000) / 1000).toInt()
        return "Осталось: ${minutes}м ${seconds}с"
    }

    private fun updateNotification(progress: Int, message: String) {
        val notification = if (progress >= 0 && progress < 100) {
            buildNotification(progress, message)
        } else {
            buildNotification(0, message)
        }
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(progress: Int, message: String): NotificationCompat.Builder {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Рендер видео")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(pi)
            .setOngoing(true)
            .apply {
                if (progress > 0 && progress < 100) {
                    setProgress(100, progress, false)
                }
            }
    }

    private fun save(f: File) {
        val v = android.content.ContentValues().apply {
            put(android.provider.MediaStore.Video.Media.DISPLAY_NAME, "lyrics_${System.currentTimeMillis()}.mp4")
            put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(android.provider.MediaStore.Video.Media.RELATIVE_PATH, "Movies/LrcVideo")
        }
        val u = contentResolver.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
        contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
    }

    override fun onDestroy() {
        transformer?.cancel()
        super.onDestroy()
    }
}
