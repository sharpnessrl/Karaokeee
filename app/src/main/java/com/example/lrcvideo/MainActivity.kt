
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
import android.util.Log
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.effect.OverlayEffect
import androidx.media3.transformer.*
import com.google.common.collect.ImmutableList
import java.io.File

class MainActivity : ComponentActivity() {
    private var audio: Uri? = null
    private var lrc: Uri? = null
    private var cover: Uri? = null
    private var bg: Uri? = null

    private lateinit var status: TextView
    private lateinit var go: Button
    private lateinit var bar: ProgressBar
    private lateinit var eta: TextView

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
            registerForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
                if (u != null) {
                    onPick(u)
                    btn.text = "✓ $label"
                }
            }

        btn.setOnClickListener {
            launcher.launch(mime)
        }

        root.addView(btn)
    }

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)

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
        root.addView(bar)
        root.addView(eta)

        setContentView(root)
    }

    private fun selectedLayout(): LayoutPreset {
        val id = layoutGroup.checkedRadioButtonId

        if (id == -1) {
            return LayoutPreset.HORIZONTAL
        }

        return layoutGroup.findViewById<RadioButton>(id)
            ?.tag as? LayoutPreset
            ?: LayoutPreset.HORIZONTAL
    }

    private fun selectedDir(): TextDirection {
        val id = dirGroup.checkedRadioButtonId

        if (id == -1) {
            return TextDirection.BOTTOM
        }

        return dirGroup.findViewById<RadioButton>(id)
            ?.tag as? TextDirection
            ?: TextDirection.BOTTOM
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
        status.text = "Подготовка…"
        bar.visibility = View.VISIBLE
        bar.isIndeterminate = true
        eta.text = "…"

        try {
            // Читаем LRC
            val lrcStream = contentResolver.openInputStream(l)

            if (lrcStream == null) {
                status.text = "Не удалось открыть .lrc файл"
                go.isEnabled = true
                return
            }

            val lines = parseLrc(
                lrcStream.bufferedReader().readText()
            )

            lrcStream.close()

            if (lines.isEmpty()) {
                status.text = "В .lrc нет строк с временем"
                go.isEnabled = true
                return
            }

            // Читаем обложку
            val coverStream = contentResolver.openInputStream(c)

            if (coverStream == null) {
                status.text = "Не удалось открыть обложку"
                go.isEnabled = true
                return
            }

            val coverBmp = BitmapFactory.decodeStream(coverStream)
            coverStream.close()

            if (coverBmp == null) {
                status.text = "Не удалось декодировать обложку"
                go.isEnabled = true
                return
            }

            // Читаем фон
            val bgBmp = bg?.let { bgUri ->
                val stream = contentResolver.openInputStream(bgUri)

                if (stream != null) {
                    val bmp = BitmapFactory.decodeStream(stream)
                    stream.close()
                    bmp
                } else {
                    null
                }
            }

            // Получаем метаданные аудио
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(this, a)

            val durationStr = mmr.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )

            val autoTitle = mmr.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_TITLE
            )

            mmr.release()

            if (durationStr == null) {
                status.text = "Не удалось получить длительность аудио"
                go.isEnabled = true
                return
            }

            val durMs = durationStr.toLong()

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

            val overlay = OverlayEffect(
                ImmutableList.of(
                    LyricsRenderer(
                        coverBmp,
                        lines,
                        bgBmp,
                        cfg
                    )
                )
            )

            val effects = Effects(
                java.util.Collections.emptyList(),
                listOf<Effect>(overlay)
            )

            // Создаем blank.png
            val blankFile = File(cacheDir, "blank.png")

            val blankBmp = Bitmap.createBitmap(
                cfg.width,
                cfg.height,
                Bitmap.Config.ARGB_8888
            )

            if (!cfg.useGreenscreen) {
                blankBmp.eraseColor(Color.BLACK)
            } else {
                blankBmp.eraseColor(Color.rgb(0, 255, 0))
            }

            blankFile.outputStream().use {
                blankBmp.compress(
                    Bitmap.CompressFormat.PNG,
                    100,
                    it
                )
            }

            blankBmp.recycle()

            // ИСПРАВЛЕНИЕ:
            // Указываем Media3 длительность изображения.
            val blankMediaItem = MediaItem.Builder()
                .setUri(blankFile.absolutePath)
                .setImageDurationMs(durMs)
                .build()

            val video = EditedMediaItem.Builder(blankMediaItem)
                .setFrameRate(30)
                .setEffects(effects)
                .build()

            // Аудиодорожка
            val audioItem = EditedMediaItem.Builder(
                MediaItem.fromUri(a)
            )
                .setRemoveVideo(true)
                .build()

            // Объединяем видео и аудио
            val comp = Composition.Builder(
                listOf(
                    EditedMediaItemSequence(listOf(video)),
                    EditedMediaItemSequence(listOf(audioItem))
                )
            ).build()

            // Файл результата
            val outFile = File(cacheDir, "out.mp4")

            if (outFile.exists()) {
                outFile.delete()
            }

            val tr = Transformer.Builder(this)
                .addListener(object : Transformer.Listener {

                    override fun onCompleted(
                        composition: Composition,
                        r: ExportResult
                    ) {
                        save(outFile)

                        go.isEnabled = true
                        bar.visibility = View.GONE
                        eta.text = ""
                    }

                    override fun onError(
                        composition: Composition,
                        r: ExportResult,
                        e: ExportException
                    ) {
                        status.text =
                            "Ошибка рендера: ${e.message ?: "неизвестно"}"

                        Log.e("LrcVideo", "Render error", e)

                        go.isEnabled = true
                        bar.visibility = View.GONE
                    }
                })
                .build()

            tr.start(comp, outFile.absolutePath)

            // Отслеживание прогресса
            val ph = ProgressHolder()

            ui.post(object : Runnable {
                override fun run() {
                    if (
                        tr.getProgress(ph) !=
                        Transformer.PROGRESS_STATE_NOT_STARTED
                    ) {
                        bar.isIndeterminate = false
                        bar.progress = ph.progress
                        eta.text = "${ph.progress}%"
                    }

                    if (go.isEnabled) {
                        return
                    }

                    ui.postDelayed(this, 500)
                }
            })

        } catch (e: Exception) {
            Log.e("LrcVideo", "Error", e)

            val stackTrace = e.stackTrace
                .take(5)
                .joinToString("\n") {
                    "  at $it"
                }

            status.text =
                "Ошибка: ${e::class.java.simpleName}: " +
                "${e.message ?: "без сообщения"}\n$stackTrace"

            go.isEnabled = true
            bar.visibility = View.GONE
        }
    }

    private fun save(f: File) {
        try {
            val v = ContentValues().apply {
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
                    "Movies/LrcVideo"
                )
            }

            val u = contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                v
            )

            if (u != null) {
                contentResolver.openOutputStream(u)?.use { o ->
                    f.inputStream().use {
                        it.copyTo(o)
                    }
                }
            }

            status.text = "Готово! Видео в Movies/LrcVideo"

        } catch (e: Exception) {
            status.text = "Ошибка сохранения: ${e.message}"
            Log.e("LrcVideo", "Save error", e)
        }
    }
}
