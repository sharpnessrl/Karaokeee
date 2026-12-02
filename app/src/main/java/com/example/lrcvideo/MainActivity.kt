package com.example.lrcvideo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    private var audio: Uri? = null; private var lrc: Uri? = null; private var cover: Uri? = null
    private var bg: Uri? = null; private var bgVideo: Uri? = null
    private lateinit var status: TextView
    private lateinit var stage: TextView
    private lateinit var bar: ProgressBar
    private lateinit var info: TextView
    private lateinit var go: Button
    private lateinit var videoAudio: CheckBox

    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, i: Intent?) {
            when (i?.action) {
                RenderService.ACTION_PROGRESS -> {
                    val p = i.getIntExtra("p", 0)
                    val rem = i.getLongExtra("rem", -1L)
                    val frame = i.getIntExtra("frame", 0)
                    val total = i.getIntExtra("total", 0)
                    val fps = i.getDoubleExtra("fps", 0.0)
                    val stageText = i.getStringExtra("stage") ?: ""
                    
                    stage.text = stageText
                    bar.isIndeterminate = false
                    bar.progress = p
                    
                    if (rem >= 0) {
                        info.text = "Кадр $frame/$total • Осталось ~${rem / 60}:${"%02d".format(rem % 60)}"
                    } else if (fps > 0) {
                        info.text = "Кадр $frame/$total • ${String.format("%.1f", fps)} к/с"
                    } else {
                        info.text = "Подготовка..."
                    }
                }
                RenderService.ACTION_DONE -> {
                    bar.visibility = View.GONE
                    stage.text = ""
                    info.text = ""
                    go.isEnabled = true
                    status.text = i.getStringExtra("msg") ?: ""
                }
            }
        }
    }

    private fun picker(label: String, mime: Array<String>, onPick: (Uri) -> Unit, root: LinearLayout) {
        val btn = Button(this).apply { text = label }
        val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val uri = res.data?.data ?: return@registerForActivityResult
            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
            onPick(uri); btn.text = "✓ $label"
        }
        btn.setOnClickListener {
            val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            launcher.launch(i)
        }
        root.addView(btn)
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
            notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)

        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 96, 48, 48); gravity = Gravity.CENTER_HORIZONTAL }
        picker("Аудио (mp3 / wav / ogg)", arrayOf("audio/*", "application/ogg"), { audio = it }, root)
        picker("Файл .lrc", arrayOf("*/*"), { lrc = it }, root)
        picker("Обложка (картинка)", arrayOf("image/*"), { cover = it }, root)
        picker("Фон (картинка, необязательно)", arrayOf("image/*"), { bg = it }, root)
        picker("Видеофон (необязательно)", arrayOf("video/*"), { bgVideo = it }, root)
        videoAudio = CheckBox(this).apply { text = "Звук тоже из видеофона"; setPadding(0, 24, 0, 0) }
        root.addView(videoAudio)
        go = Button(this).apply { text = "Создать видео"; setOnClickListener { start() } }
        status = TextView(this).apply { setPadding(0, 48, 0, 0); textSize = 16f }
        stage = TextView(this).apply { textSize = 18f; setPadding(0, 24, 0, 0) }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; visibility = View.GONE; setPadding(0, 16, 0, 0)
        }
        info = TextView(this).apply { textSize = 14f }
        root.addView(go); root.addView(status); root.addView(stage); root.addView(bar); root.addView(info)
        setContentView(root)

        val f = IntentFilter().apply {
            addAction(RenderService.ACTION_PROGRESS); addAction(RenderService.ACTION_DONE)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(receiver, f, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(receiver, f)
    }

    override fun onDestroy() { super.onDestroy(); try { unregisterReceiver(receiver) } catch (_: Exception) {} }

    private fun start() {
        val a = audio; val l = lrc; val c = cover
        if (a == null || l == null || c == null) { status.text = "Выберите аудио, .lrc и обложку"; return }
        go.isEnabled = false; status.text = "Рендер запущен (можно свернуть)"
        stage.text = "Подготовка..."
        bar.isIndeterminate = true; bar.visibility = View.VISIBLE; info.text = "..."
        val i = Intent(this, RenderService::class.java).apply {
            putExtra("audio", a.toString()); putExtra("lrc", l.toString()); putExtra("cover", c.toString())
            putExtra("bg", bg?.toString()); putExtra("bgVideo", bgVideo?.toString())
            putExtra("audioFromVideo", videoAudio.isChecked)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ContextCompat.startForegroundService(this, i)
    }
}
