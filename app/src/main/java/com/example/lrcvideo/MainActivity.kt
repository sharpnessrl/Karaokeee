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
    private var bgVideo: Uri? = null

    private lateinit var status: TextView
    private lateinit var go: Button
    private lateinit var bar: ProgressBar
    private lateinit var eta: TextView
    private lateinit var copyErrorButton: Button

    private lateinit var layoutGroup: RadioGroup
    private lateinit var dirGroup: RadioGroup
    private lateinit var progressStyleGroup: RadioGroup

    private lateinit var frameCheck: CheckBox
    private lateinit var progressCheck: CheckBox
    private lateinit var greenscreenCheck: CheckBox
    private lateinit var videoAudioCheck: CheckBox
    private lateinit var titleInput: EditText

    private var lastErrorText = ""

    private val ui = Handler(Looper.getMainLooper())

    private fun picker(
        label: String,
        mime: Array<String>,
        onPick: (Uri) -> Unit,
        root: LinearLayout
    ) {
        val button = Button(this).apply {
            text = label
        }

        val launcher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri ->
            if (uri != null) {
                try {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }

                onPick(uri)
                button.text = "✓ $label"
            }
        }

        button.setOnClickListener {
            launcher.launch(mime)
        }

        root.addView(button)
    }

    private fun addLabel(
        root: LinearLayout,
        value: String
    ) {
        root.addView(TextView(this).apply {
            text = value
            textSize = 14f
            setPadding(0, 14, 0, 4)
        })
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

        Log.e("Karaokeee", message, throwable)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        scroll.addView(root)

        addLabel(root, "Исходные файлы")

        picker(
            "Аудиофайл",
            arrayOf("audio/*", "application/ogg"),
            { audio = it },
            root
        )

        picker(
            "Файл субтитров .lrc",
            arrayOf("*/*"),
            { lrc = it },
            root
        )

        picker(
            "Обложка",
            arrayOf("image/*"),
            { cover = it },
            root
        )

        picker(
            "Фон — изображение",
            arrayOf("image/*"),
            { bg = it },
            root
        )

        picker(
            "Фон — видео",
            arrayOf("video/*"),
            { bgVideo = it },
            root
        )

        videoAudioCheck = CheckBox(this).apply {
            text = "Брать музыку из видеофона"
            setPadding(0, 12, 0, 0)
        }

        root.addView(videoAudioCheck)

        root.addView(View(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                2
            ).apply {
                setMargins(0, 20, 0, 12)
            }

            setBackgroundColor(Color.LTGRAY)
        })

        addLabel(root, "Формат видео")

        layoutGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        listOf(
            "16:9" to LayoutPreset.HORIZONTAL,
            "9:16" to LayoutPreset.VERTICAL,
            "Сплит" to LayoutPreset.SPLIT,
            "Перспектива" to LayoutPreset.PERSPECTIVE
        ).forEach { (name, preset) ->
            layoutGroup.addView(
                RadioButton(this).apply {
                    text = name
                    tag = preset
                    setPadding(0, 8, 16, 8)
                }
            )
        }

        (layoutGroup.getChildAt(0) as RadioButton).isChecked = true
        root.addView(layoutGroup)

        addLabel(root, "Направление текста")

        dirGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }

        listOf(
            "Снизу вверх" to TextDirection.BOTTOM,
            "Сверху вниз" to TextDirection.TOP
        ).forEach { (name, direction) ->
            dirGroup.addView(
                RadioButton(this).apply {
                    text = name
                    tag = direction
                    setPadding(0, 8, 16, 8)
                }
            )
        }

        (dirGroup.getChildAt(0) as RadioButton).isChecked = true
        root.addView(dirGroup)

        addLabel(root, "Прогресс-бар")

        progressCheck = CheckBox(this).apply {
            text = "Показывать прогресс-бар"
            isChecked = true
        }

        root.addView(progressCheck)

        progressStyleGroup = RadioGroup(this).apply {
            orientation = RadioGroup.VERTICAL
        }

        listOf(
            "Полоса с миниатюрами" to ProgressStyle.THUMBNAILS,
            "Волнообразная полоса" to ProgressStyle.WAVE,
            "Музыкальная анимация" to ProgressStyle.MUSIC,
            "Pixel" to ProgressStyle.PIXEL
        ).forEach { (name, style) ->
            progressStyleGroup.addView(
                RadioButton(this).apply {
                    text = name
                    tag = style
                    setPadding(0, 6, 0, 6)
                }
            )
        }

        (progressStyleGroup.getChildAt(0) as RadioButton).isChecked = true
        root.addView(progressStyleGroup)

        progressCheck.setOnCheckedChangeListener { _, checked ->
            for (i in 0 until progressStyleGroup.childCount) {
                progressStyleGroup.getChildAt(i).isEnabled = checked
            }
        }

        frameCheck = CheckBox(this).apply {
            text = "Рамка вокруг обложки"
            setPadding(0, 12, 0, 0)
        }

        greenscreenCheck = CheckBox(this).apply {
            text = "Режим гринскрина"
        }

        root.addView(frameCheck)
        root.addView(greenscreenCheck)

        addLabel(root, "Название композиции")

        titleInput = EditText(this).apply {
            hint = "Пусто — взять из аудиофайла"
        }

        root.addView(titleInput)

        go = Button(this).apply {
            text = "Создать видео"
            setOnClickListener {
                render()
            }
        }

        status = TextView(this).apply {
            setPadding(0, 18, 0, 0)
            textSize = 14f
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
                        "Ошибка Karaokeee",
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
        }

        eta = TextView(this).apply {
            textSize = 14f
        }

        root.addView(go)
        root.addView(status)
        root.addView(copyErrorButton)
        root.addView(bar)
        root.addView(eta)

        setContentView(scroll)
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

    private fun selectedDirection(): TextDirection {
        val id = dirGroup.checkedRadioButtonId

        if (id == -1) {
            return TextDirection.BOTTOM
        }

        return dirGroup.findViewById<RadioButton>(id)
            ?.tag as? TextDirection
            ?: TextDirection.BOTTOM
    }

    private fun selectedProgressStyle(): ProgressStyle {
        val id = progressStyleGroup.checkedRadioButtonId

        if (id == -1) {
            return ProgressStyle.THUMBNAILS
        }

        return progressStyleGroup.findViewById<RadioButton>(id)
            ?.tag as? ProgressStyle
            ?: ProgressStyle.THUMBNAILS
    }

    private fun readDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()

        return try {
            retriever.setDataSource(this, uri)

            retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull()
                ?: throw IllegalStateException(
                    "Не удалось определить длительность файла"
                )
        } finally {
            retriever.release()
        }
    }

    private fun readTitle(uri: Uri): String? {
        val retriever = MediaMetadataRetriever()

        return try {
            retriever.setDataSource(this, uri)

            retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_TITLE
            )
        } finally {
            retriever.release()
        }
    }

    private fun readBitmap(uri: Uri): Bitmap {
        return contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it)
        } ?: throw IllegalStateException(
            "Не удалось открыть изображение"
        )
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
                    "Не удалось сохранить фоновое изображение"
                )
            }
        }
    }

    private fun extractProgressThumbnails(
        uri: Uri,
        count: Int = 12
    ): List<Bitmap> {
        val retriever = MediaMetadataRetriever()
        val result = mutableListOf<Bitmap>()

        try {
            retriever.setDataSource(this, uri)

            val durationMs = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_DURATION
            )?.toLongOrNull() ?: return emptyList()

            if (durationMs <= 0L) {
                return emptyList()
            }

            for (i in 0 until count) {
                val timeMs = (
                    durationMs * i.toDouble() / count
                ).toLong()

                val frame = retriever.getFrameAtTime(
                    timeMs * 1000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                ) ?: continue

                val thumbnail = Bitmap.createScaledBitmap(
                    frame,
                    128,
                    72,
                    true
                )

                if (thumbnail !== frame) {
                    frame.recycle()
                }

                result.add(thumbnail)
            }
        } finally {
            retriever.release()
        }

        return result
    }

    private fun makeVisualItem(
        mediaItem: MediaItem,
        renderer: LyricsRenderer,
        removeAudio: Boolean
    ): EditedMediaItem {
        val panel = renderer.glassPanelRect

        val glass = LiquidGlassEffect(
            panelLeft = panel.left,
            panelTop = panel.top,
            panelRight = panel.right,
            panelBottom = panel.bottom,
            cornerRadius = 44f,
            refractionStrength = 42f,
            chromaticAberration = 3.2f,
            opacity = 0.78f
        )

        val overlay = OverlayEffect(
            mutableListOf<TextureOverlay>(renderer)
        )

        val effects = Effects(
            emptyList(),
            listOf<Effect>(
                glass,
                overlay
            )
        )

        return EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(removeAudio)
            .setFrameRate(30)
            .setEffects(effects)
            .build()
    }

    private fun render() {
        val lyricUri = lrc
        val coverUri = cover
        val videoUri = bgVideo
        val imageUri = bg

        val useVideoAudio = videoAudioCheck.isChecked

        if (lyricUri == null || coverUri == null) {
            status.text = "Выберите LRC-файл и обложку"
            return
        }

        if (useVideoAudio && videoUri == null) {
            status.text = "Для музыки из видео выберите видеофон"
            return
        }

        if (!useVideoAudio && audio == null) {
            status.text = "Выберите аудиофайл"
            return
        }

        if (videoUri == null && imageUri == null &&
            !greenscreenCheck.isChecked
        ) {
            // При отсутствии фона используется обложка.
        }

        go.isEnabled = false
        copyErrorButton.visibility = View.GONE
        lastErrorText = ""

        status.text = "Подготовка…"
        bar.visibility = View.VISIBLE
        bar.isIndeterminate = true
        eta.text = ""

        try {
            val lines = contentResolver
                .openInputStream(lyricUri)
                ?.use {
                    parseLrc(it.bufferedReader().readText())
                } ?: throw IllegalStateException(
                    "Не удалось прочитать LRC-файл"
                )

            if (lines.isEmpty()) {
                throw IllegalStateException(
                    "В LRC-файле не найдены строки с временными метками"
                )
            }

            val coverBitmap = readBitmap(coverUri)

            val backgroundBitmap = imageUri?.let {
                readBitmap(it)
            }

            val audioSource = if (useVideoAudio) {
                videoUri!!
            } else {
                audio!!
            }

            val durationMs = readDuration(audioSource)

            if (durationMs <= 0L) {
                throw IllegalStateException(
                    "Некорректная длительность композиции"
                )
            }

            val title = titleInput.text.toString()
                .takeIf { it.isNotBlank() }
                ?: readTitle(audioSource)

            val progressStyle = selectedProgressStyle()

            status.text = when (progressStyle) {
                ProgressStyle.MUSIC -> "Анализ аудио…"
                ProgressStyle.THUMBNAILS -> "Подготовка миниатюр…"
                ProgressStyle.WAVE -> "Подготовка визуализации…"
                ProgressStyle.PIXEL -> "Подготовка прогресс-бара…"
            }

            val audioLevels = if (
                progressCheck.isChecked &&
                progressStyle == ProgressStyle.MUSIC
            ) {
                AudioAnalyzer.analyze(
                    context = this,
                    uri = audioSource,
                    durationMs = durationMs,
                    bins = 160
                )
            } else {
                FloatArray(0)
            }

            val thumbnails = if (
                videoUri != null &&
                progressCheck.isChecked &&
                progressStyle == ProgressStyle.THUMBNAILS
            ) {
                extractProgressThumbnails(
                    videoUri,
                    12
                )
            } else {
                emptyList()
            }

            val config = RenderConfig.fromInputs(
                layout = selectedLayout(),
                direction = selectedDirection(),
                frame = frameCheck.isChecked,
                progress = progressCheck.isChecked,
                progressStyle = progressStyle,
                titleText = title,
                durationMs = durationMs,
                greenscreen = greenscreenCheck.isChecked,
                useVideoAudio = useVideoAudio,
                audioLevels = audioLevels
            )

            val outputFile = File(
                cacheDir,
                "karaokeee_output.mp4"
            )

            if (outputFile.exists()) {
                outputFile.delete()
            }

            val fallbackBitmap = when {
                config.useGreenscreen -> null
                backgroundBitmap != null -> backgroundBitmap
                else -> coverBitmap
            }

            val visualSequence = mutableListOf<EditedMediaItem>()

            if (videoUri != null) {
                val videoDuration = readDuration(videoUri)

                val actualVideoDuration = minOf(
                    videoDuration,
                    durationMs
                )

                val videoMediaItem = MediaItem.Builder()
                    .setUri(videoUri)
                    .setClippingConfiguration(
                        MediaItem.ClippingConfiguration.Builder()
                            .setEndPositionMs(actualVideoDuration)
                            .build()
                    )
                    .build()

                val videoRenderer = LyricsRenderer(
                    cover = coverBitmap,
                    lines = lines,
                    background = fallbackBitmap,
                    cfg = config,
                    progressThumbnails = thumbnails
                )

                visualSequence.add(
                    makeVisualItem(
                        videoMediaItem,
                        videoRenderer,
                        removeAudio = !useVideoAudio
                    )
                )

                if (actualVideoDuration < durationMs) {
                    val remainingDuration =
                        durationMs - actualVideoDuration

                    val fallbackFile = File(
                        cacheDir,
                        "karaokeee_fallback.png"
                    )

                    val fallbackRenderer = LyricsRenderer(
                        cover = coverBitmap,
                        lines = lines,
                        background = fallbackBitmap,
                        cfg = config,
                        progressThumbnails = thumbnails
                    )

                    saveBitmap(
                        fallbackRenderer.backgroundBitmap,
                        fallbackFile
                    )

                    val fallbackItem = MediaItem.Builder()
                        .setUri(Uri.fromFile(fallbackFile))
                        .setMimeType(MimeTypes.IMAGE_PNG)
                        .setImageDurationMs(remainingDuration)
                        .build()

                    visualSequence.add(
                        makeVisualItem(
                            fallbackItem,
                            fallbackRenderer,
                            removeAudio = true
                        )
                    )
                }
            } else {
                val renderer = LyricsRenderer(
                    cover = coverBitmap,
                    lines = lines,
                    background = fallbackBitmap,
                    cfg = config
                )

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
                    .setImageDurationMs(durationMs)
                    .build()

                visualSequence.add(
                    makeVisualItem(
                        backgroundItem,
                        renderer,
                        removeAudio = true
                    )
                )
            }

            val sequences = mutableListOf(
                EditedMediaItemSequence(visualSequence)
            )

            if (!useVideoAudio) {
                val audioItem = EditedMediaItem.Builder(
                    MediaItem.fromUri(audio!!)
                )
                    .setRemoveVideo(true)
                    .build()

                sequences.add(
                    EditedMediaItemSequence(
                        listOf(audioItem)
                    )
                )
            }

            val composition = Composition.Builder(
                sequences
            ).build()

            status.text = "Рендеринг видео…"

            val transformer = Transformer.Builder(this)
                .addListener(
                    object : Transformer.Listener {

                        override fun onCompleted(
                            composition: Composition,
                            exportResult: ExportResult
                        ) {
                            try {
                                save(outputFile)

                                go.isEnabled = true
                                bar.visibility = View.GONE
                                eta.text = ""

                            } catch (e: Exception) {
                                showError(
                                    "Ошибка сохранения видео",
                                    e
                                )
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            showError(
                                "Ошибка экспорта: ${exportException.message}",
                                exportException
                            )
                        }
                    }
                )
                .build()

            transformer.start(
                composition,
                outputFile.absolutePath
            )

            val progressHolder = ProgressHolder()

            ui.post(
                object : Runnable {
                    override fun run() {
                        if (go.isEnabled) return

                        try {
                            val state = transformer.getProgress(
                                progressHolder
                            )

                            if (
                                state !=
                                Transformer.PROGRESS_STATE_NOT_STARTED
                            ) {
                                bar.isIndeterminate = false
                                bar.progress = progressHolder.progress
                                eta.text = "${progressHolder.progress}%"
                            }
                        } catch (e: Exception) {
                            Log.e(
                                "Karaokeee",
                                "Не удалось получить прогресс",
                                e
                            )
                        }

                        if (!go.isEnabled) {
                            ui.postDelayed(this, 500)
                        }
                    }
                }
            )

        } catch (e: Exception) {
            showError(
                "Ошибка подготовки: " +
                    "${e::class.java.simpleName}: " +
                    "${e.message ?: "без сообщения"}",
                e
            )
        }
    }

    private fun save(file: File) {
        val values = ContentValues().apply {
            put(
                MediaStore.Video.Media.DISPLAY_NAME,
                "karaokeee_${System.currentTimeMillis()}.mp4"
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
            "Не удалось создать файл в Movies/Karaokeee"
        )

        contentResolver.openOutputStream(uri)?.use { output ->
            file.inputStream().use { input ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException(
            "Не удалось записать экспортированное видео"
        )

        status.text = "Готово! Видео сохранено в Movies/Karaokeee"
    }
}