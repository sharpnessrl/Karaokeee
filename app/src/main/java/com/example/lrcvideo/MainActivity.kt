package com.example.lrcvideo

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.transformer.AudioProcessor
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.*
import com.google.common.collect.ImmutableList
import java.io.File

class MainActivity : ComponentActivity() {
    private var audio: Uri? = null; private var lrc: Uri? = null; private var cover: Uri? = null
    private var bg: Uri? = null; private var bgVideo: Uri? = null
    private lateinit var status: TextView
    private lateinit var go: Button
    private lateinit var videoAudio: CheckBox
    private val ui = Handler(Looper.getMainLooper())

    private fun picker(label: String, mime: Array<String>, onPick: (Uri) -> Unit, root: LinearLayout) {
        val btn = Button(this).apply { text = label }
        val launcher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
            if (u != null) { onPick(u); btn.text = "✓ $label" }
        }
        btn.setOnClickListener { launcher.launch(mime) }
        root.addView(btn)
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48); gravity = Gravity.CENTER_HORIZONTAL }
        picker("Аудио (mp3 / wav / ogg)", arrayOf("audio/*", "application/ogg"), { audio = it }, root)
        picker("Файл .lrc", arrayOf("*/*"), { lrc = it }, root)
        picker("Обложка (картинка)", arrayOf("image/*"), { cover = it }, root)
        picker("Фон (картинка, необязательно)", arrayOf("image/*"), { bg = it }, root)
        picker("Видеофон (необязательно)", arrayOf("video/*"), { bgVideo = it }, root)
        videoAudio = CheckBox(this).apply { text = "Звук тоже из видеофона"; setPadding(0, 24, 0, 0) }
        root.addView(videoAudio)
        go = Button(this).apply { text = "Создать видео"; setOnClickListener { render() } }
        status = TextView(this).apply { setPadding(0, 48, 0, 0); textSize = 16f; setTextColor(Color.DKGRAY) }
        root.addView(go); root.addView(status); setContentView(root)
    }

    private fun render() {
        val a = audio; val l = lrc; val c = cover; val b = bg; val v = bgVideo
        if (a == null || l == null || c == null) { status.text = "Выберите аудио, .lrc и обложку"; return }
        go.isEnabled = false; status.text = "Подготовка…"
        val lines = parseLrc(contentResolver.openInputStream(l)!!.bufferedReader().readText())
        if (lines.isEmpty()) { status.text = "В .lrc нет строк с временем"; go.isEnabled = true; return }
        val coverBmp = contentResolver.openInputStream(c)!!.use { BitmapFactory.decodeStream(it) }
        val bgBmp = if (b != null) contentResolver.openInputStream(b)!!.use { BitmapFactory.decodeStream(it) } else null
        val mmr = MediaMetadataRetriever().apply { setDataSource(this@MainActivity, a) }
        val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong(); mmr.release()

        val overlay = OverlayEffect(ImmutableList.of(LyricsRenderer(coverBmp, lines, bgBmp, v != null)))
        val effects = Effects(java.util.Collections.emptyList(), listOf<Effect>(overlay))

        val videoSeq: EditedMediaItemSequence
        if (v != null) {
            // Зацикливаем видеофон до длины трека
            val vmmr = MediaMetadataRetriever().apply { setDataSource(this@MainActivity, v) }
            val bgDur = (vmmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L).coerceAtLeast(1L)
            vmmr.release()
            val items = ArrayList<EditedMediaItem>()
            var left = durMs
            while (left > 0) {
                val end = minOf(bgDur, left)
                val clip = MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionUs(0)
                    .setEndPositionUs(end * 1000)
                    .build()
                val mi = MediaItem.fromUri(v).buildUpon()
                    .setClippingConfiguration(clip)
                    .build()
                items += EditedMediaItem.Builder(mi)
                    .setRemoveAudio(!videoAudio.isChecked)
                    .setEffects(effects)
                    .build()
                left -= end
            }
            videoSeq = EditedMediaItemSequence(items)
        } else {
            val black = File(cacheDir, "black.png").also {
                Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
                    .compress(Bitmap.CompressFormat.PNG, 100, it.outputStream())
            }
            val video = EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(black)))
                .setFrameRate(30)
                .setEffects(effects).build()
            videoSeq = EditedMediaItemSequence(listOf(video))
        }

        val sound = EditedMediaItem.Builder(MediaItem.fromUri(a)).setRemoveVideo(true).build()
        val comp = Composition.Builder(listOf(videoSeq, EditedMediaItemSequence(listOf(sound)))).build()

        val out = File(cacheDir, "out.mp4").also { it.delete() }
        val tr = Transformer.Builder(this).addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, r: ExportResult) { save(out); go.isEnabled = true }
            override fun onError(composition: Composition, r: ExportResult, e: ExportException) {
                status.text = "Ошибка: ${e.message}"; go.isEnabled = true
            }
        }).build()
        tr.start(comp, out.absolutePath)
        val ph = ProgressHolder()
        ui.post(object : Runnable { override fun run() {
            if (tr.getProgress(ph) != Transformer.PROGRESS_STATE_NOT_STARTED) status.text = "Рендер: ${ph.progress}%"
            if (go.isEnabled) return
            ui.postDelayed(this, 500)
        } })
    }

    private fun save(f: File) {
        val v = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "lyrics_${System.currentTimeMillis()}.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/LrcVideo")
        }
        val u = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v)!!
        contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }
        status.text = "Готово! Видео в Movies/LrcVideo"
    }
}
