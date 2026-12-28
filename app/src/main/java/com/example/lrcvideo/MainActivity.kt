
package com.example.lrcvideo

import android.content.ClipData
import android.content.ClipboardManager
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
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.*
import java.io.File

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    private var audio: Uri? = null
    private var lrc: Uri? = null
    private var cover: Uri? = null
    private var bg: Uri? = null

    private lateinit var status: TextView
    private lateinit var go: Button
    private lateinit var bar: ProgressBar
    private lateinit var eta: TextView
    private lateinit var copyErrorButton: Button

    private var lastErrorText = ""

    private val ui = Handler(Looper.getMainLooper())

    private lateinit var layoutGroup: RadioGroup
    private lateinit var dirGroup: RadioGroup
    private lateinit var frameCheck: CheckBox
    private lateinit var progressCheck: CheckBox
    private lateinit var greenscreenCheck: CheckBox
    private lateinit var titleInput: EditText

    private fun picker(
        label: String,
        mime: Array<String>,
        onPick: (Uri) -> Unit,
        root: LinearLayout
    ) {
        val btn = Button(this).apply {
            text = label
        }

        val launcher =
            registerForActivityResult(
                ActivityResultContracts.OpenDocument()
            ) { uri ->
                if (uri != null) {
                    onPick(uri)
                    btn.text = "✓ $label"
                }
            }

        btn.setOnClickListener {
            launcher.launch(mime)
        }

        root.addView(btn)
    }

    private fun showError(
        message: String,
        throwable: Throwable? = null
    ) {
        lastErrorText = buildString {
            appendLine(message)

            if (throwable != null) {
                appendLine()
                append(Log.getStackTraceString(throwable))
            }
        }

        status.text = lastErrorText
        copyErrorButton.visibility = View.VISIBLE
        go.isEnabled = true
        bar.visibility = View.GONE
        bar.isIndeterminate = false

        Log.e("LrcVideo", message, throwable)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        picker("Аудио", arrayOf("audio/*", "application/ogg"), {
            audio = it
        }, root)

        picker("Файл .lrc", arrayOf("*/*"), {
            lrc = it
        }, root)

        picker("Обложка", arrayOf("image/*"), {
            cover = it
        }, root)

        picker("Фон (необязательно)", arrayOf("image/*"), {
            bg = it
        }, root)

        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                2
            ).apply {
                setMargins(0, 24, 0, 24)
            }
            setBackgroundColor(Color.LTGRAY)
        })

        root.addView(TextView(this).apply {
            text = "Настройки"
            textSize = 18f
            setPadding(0, 0, 0, 12)
        })

        root.addView(TextView(this).apply {
            text = "Формат:"
            textSize = 14f
        })

        layoutGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        listOf(
            "16:9" to LayoutPreset.HORIZONTAL,
            "9:16" to LayoutPreset.VERTICAL,
            "Сплит" to LayoutPreset.SPLIT
        ).forEach { (name, preset) ->
            layoutGroup.addView(RadioButton(this).apply {
                text = name
                tag = preset
                setPadding(0, 8, 16, 8)
            })
        }

        (layoutGroup.getChildAt(0) as RadioButton).isChecked = true
        root.addView(layoutGroup)

        root.addView(TextView(this).apply {
            text = "Текст:"
            textSize = 14f
            setPadding(0, 12, 0, 0)
        })

        dirGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        listOf(
            "Снизу ↑" to TextDirection.BOTTOM,
            "Сверху ↓" to TextDirection.TOP
        ).forEach { (name, dir) ->
            dirGroup.addView(RadioButton(this).apply {
                text = name
                tag = dir
                setPadding(0, 8, 16, 8)
            })
        }

        (dirGroup.getChildAt(0) as RadioButton).isChecked = true
        root.addView(dirGroup)

        frameCheck = CheckBox(this).apply {
            text = "Рамка"
            setPadding(0, 12, 0, 0)
        }

        progressCheck = CheckBox(this).apply {
            text = "Прогресс-бар"
            isChecked = true
        }

        greenscreenCheck = CheckBox(this).apply {
            text = "Гринскрин"
        }

        root.addView(frameCheck)
        root.addView(progressCheck)
        root.addView(greenscreenCheck)

        root.addView(TextView(this).apply {
            text = "Название (пусто = из файла):"
            textSize = 14f
            setPadding(0, 12, 0, 0)
        })

        titleInput = EditText(this).apply {
            hint = "Название"
            setPadding(0, 8, 0, 0)
        }

        root.addView(titleInput)

        go = Button(this).apply {
            text = "Создать видео"
            setPadding(0, 24, 0, 0)
            setOnClickListener {
                render()
            }
        }

        status = TextView(this).apply {
            setPadding(0, 24, 0, 0)
            textSize = 16f
            setTextColor(Color.DKGRAY)
        }

        copyErrorButton = Button(this).apply {
            text = "Копировать ошибку"
            visibility = View.GONE

            setOnClickListener {
                val clipboard = getSystemService(
                    CLIPBOARD_SERVICE
                ) as ClipboardManager

                clipboard.setPrimaryClip(
                    ClipData.newPlainText(
                        "Ошибка LRC Video",
                        lastErrorText
                    )
                )

                Toast.makeText(
                    this@MainActivity,
                    "Ошибка скопирована",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        bar = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            visibility = View.GONE
            setPadding(0, 16, 0, 0)
        }

        eta = TextView(this).apply {
            textSize = 14f
        }

        root.addView(go)
        root.addView(status)
        root.addView(copyErrorButton)
        root.addView(bar)
        root.addView(eta)

        setContentView(root)
    }

    private fun selectedLayout(): LayoutPreset {
        val id = layoutGroup.checkedRadioButtonId

        if (id == -1) return LayoutPreset.HORIZONTAL

        return layoutGroup.findViewById<RadioButton>(id)
            ?.tag as? LayoutPreset
            ?: LayoutPreset.HORIZONTAL
    }

    private fun selectedDir(): TextDirection {
        val id = dirGroup.checkedRadioButtonId

        if (id == -1) return TextDirection.BOTTOM

        return dirGroup.findViewById<RadioButton>(id)
            ?.tag as? TextDirection
            ?: TextDirection.BOTTOM
    }

    private fun saveBitmap(
        bitmap: Bitmap,
        file: File
    ) {
        file.outputStream().use { output ->
            if (!bitmap.compress(
                    Bitmap.CompressFormat.PNG,
                    100,
                    output
                )
            ) {
                throw IllegalStateException(
                    "Не удалось записать изображение фона"
                )
            }
        }
    }

    private fun render() {
        val a = audio
        val l = lrc
        val c = cover

        if (a == null || l == null || c == null) {
            status.text = "Выберите аудио, .lrc и обложку"
            return
        }

        go.isEnabled = false
        copyErrorButton.visibility = View.GONE
        lastErrorText = ""

        status.text = "Подготовка…"
        bar.visibility = View.VISIBLE
        bar.isIndeterminate = true
        eta.text = "…"

        try {
            val lines = contentResolver.openInputStream(l)?.use {
                parseLrc(it.bufferedReader().readText())
            } ?: run {
                showError("Не удалось открыть .lrc файл")
                return
            }

            if (lines.isEmpty()) {
                showError("В .lrc нет строк с временем")
                return
            }

            val coverBmp = contentResolver.openInputStream(c)?.use {
                BitmapFactory.decodeStream(it)
            } ?: run {
                showError("Не удалось открыть обложку")
                return
            }

            val bgBmp = bg?.let { uri ->
                contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                }
            }

            val mmr = MediaMetadataRetriever()

            val durationStr: String?
            val autoTitle: String?

            try {
                mmr.setDataSource(this, a)

                durationStr = mmr.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
                )

                autoTitle = mmr.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_TITLE
                )
            } finally {
                mmr.release()
            }

            val durMs = durationStr?.toLongOrNull()

            if (durMs == null || durMs <= 0L) {
                showError("Не удалось получить длительность аудио")
                return
            }

            val title = if (titleInput.text.isNullOrBlank()) {
                autoTitle
            } else {
                titleInput.text.toString()
            }

            val cfg = RenderConfig.fromInputs(
                selectedLayout(),
                selectedDir(),
                frameCheck.isChecked,
                progressCheck.isChecked,
                title,
                durMs,
                greenscreenCheck.isChecked
            )

            val renderer = LyricsRenderer(
                coverBmp,
                lines,
                bgBmp,
                cfg
            )

            /*
             * Создаём отдельный файл фонового изображения.
             * Теперь это реальный видеослой, а не blank.png.
             */
            val backgroundFile = File(
                cacheDir,
                "karaokeee_background.png"
            )

            saveBitmap(
                renderer.backgroundBitmap,
                backgroundFile
            )

            val backgroundItem = MediaItem.Builder()
                .setUri(Uri.fromFile(backgroundFile))
                .setMimeType(MimeTypes.IMAGE_PNG)
                .setImageDurationMs(durMs)
                .build()

            /*
             * Координаты стеклянной панели.
             * Переводим их в нормализованные координаты.
             */
            val panel = renderer.glassPanelRect

            val glassEffect = LiquidGlassEffect(
                panelLeft = panel.left,
                panelTop = panel.top,
                panelRight = panel.right,
                panelBottom = panel.bottom,
                cornerRadius = 40f,
                refractionStrength = 23f,
                chromaticAberration = 1.2f,
                opacity = 1f
            )

            val overlay = OverlayEffect(
                mutableListOf<TextureOverlay>(renderer)
            )

            /*
             * Порядок важен:
             * 1. GPU-шейдер обрабатывает фон.
             * 2. Поверх него рисуются текст и обложка.
             */
            val effects = Effects(
                emptyList(),
                listOf<Effect>(
                    glassEffect,
                    overlay
                )
            )

            val video = EditedMediaItem.Builder(backgroundItem)
                .setFrameRate(30)
                .setEffects(effects)
                .build()

            val audioItem = EditedMediaItem.Builder(
                MediaItem.fromUri(a)
            )
                .setRemoveVideo(true)
                .build()

            val composition = Composition.Builder(
                listOf(
                    EditedMediaItemSequence(listOf(video)),
                    EditedMediaItemSequence(listOf(audioItem))
                )
            ).build()

            val outFile = File(cacheDir, "out.mp4")

            if (outFile.exists()) {
                outFile.delete()
            }

            val transformer = Transformer.Builder(this)
                .addListener(object : Transformer.Listener {

                    override fun onCompleted(
                        composition: Composition,
                        exportResult: ExportResult
                    ) {
                        try {
                            save(outFile)
                            go.isEnabled = true
                            bar.visibility = View.GONE
                            eta.text = ""
                        } catch (e: Exception) {
                            showError("Ошибка сохранения видео", e)
                        }
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        showError(
                            "Ошибка рендера: ${exportException.message ?: "без сообщения"}",
                            exportException
                        )
                    }
                })
                .build()

            transformer.start(
                composition,
                outFile.absolutePath
            )

            val progressHolder = ProgressHolder()

            ui.post(object : Runnable {
                override fun run() {
                    if (go.isEnabled) return

                    try {
                        val state = transformer.getProgress(progressHolder)

                        if (state != Transformer.PROGRESS_STATE_NOT_STARTED) {
                            bar.isIndeterminate = false
                            bar.progress = progressHolder.progress
                            eta.text = "${progressHolder.progress}%"
                        }
                    } catch (e: Exception) {
                        Log.e("LrcVideo", "Progress error", e)
                    }

                    if (!go.isEnabled) {
                        ui.postDelayed(this, 500)
                    }
                }
            })

        } catch (e: Exception) {
            showError(
                "Ошибка: ${e::class.java.simpleName}: ${e.message ?: "без сообщения"}",
                e
            )
        }
    }

    private fun save(file: File) {
        val values = ContentValues().apply {
            put(
                MediaStore.Video.Media.DISPLAY_NAME,
                "lyrics_${System.currentTimeMillis()}.mp4"
            )
            put(
                MediaStore.Video.Media.MIME_TYPE,
                "video/mp4"
            )
            put(
                MediaStore.Video.Media.RELATIVE_PATH,
                "Movies/Karaokeee"
            )
        }

        val uri = contentResolver.insert(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            values
        ) ?: throw IllegalStateException(
            "Не удалось создать файл видео в MediaStore"
        )

        contentResolver.openOutputStream(uri)?.use { output ->
            file.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException(
            "Не удалось открыть файл для записи"
        )

        status.text = "Готово! Видео в Movies/Karaokeee"
    }
}
