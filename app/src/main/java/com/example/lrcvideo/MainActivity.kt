package com.example.lrcvideo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private var audio: Uri? = null; private var lrc: Uri? = null; private var cover: Uri? = null
    private var bg: Uri? = null; private var bgVideo: Uri? = null
    private lateinit var status: TextView
    private lateinit var go: Button
    private lateinit var videoAudio: CheckBox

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
        requestNotificationPermission()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48); gravity = Gravity.CENTER_HORIZONTAL }
        picker("Аудио (mp3 / wav / ogg)", arrayOf("audio/*", "application/ogg"), { audio = it }, root)
        picker("Файл .lrc", arrayOf("*/*"), { lrc = it }, root)
        picker("Обложка (картинка)", arrayOf("image/*"), { cover = it }, root)
        picker("Фон (картинка, необязательно)", arrayOf("image/*"), { bg = it }, root)
        picker("Видеофон (необязательно)", arrayOf("video/*"), { bgVideo = it }, root)
        videoAudio = CheckBox(this).apply { text = "Звук тоже из видеофона"; setPadding(0, 24, 0, 0) }
        root.addView(videoAudio)
        go = Button(this).apply { text = "Создать видео"; setOnClickListener { render() } }
        status = TextView(this).apply { setPadding(0, 48, 0, 0); textSize = 16f }
        root.addView(go); root.addView(status); setContentView(root)
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
            }
        }
    }

    private fun render() {
        val a = audio; val l = lrc; val c = cover; val b = bg; val v = bgVideo
        if (a == null || l == null || c == null) { status.text = "Выберите аудио, .lrc и обложку"; return }

        val intent = Intent(this, RenderService::class.java).apply {
            putExtra(RenderService.EXTRA_AUDIO, a)
            putExtra(RenderService.EXTRA_LRC, l)
            putExtra(RenderService.EXTRA_COVER, c)
            if (b != null) putExtra(RenderService.EXTRA_BG, b)
            if (v != null) putExtra(RenderService.EXTRA_VIDEO, v)
            putExtra(RenderService.EXTRA_VIDEO_AUDIO, videoAudio.isChecked)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        status.text = "Рендер запущен в фоне. Смотри уведомление."
    }
}
