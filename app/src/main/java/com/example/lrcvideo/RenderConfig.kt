
package com.example.lrcvideo

enum class LayoutPreset {
    HORIZONTAL,
    VERTICAL,
    SPLIT,
    PERSPECTIVE
}

enum class TextDirection {
    BOTTOM,
    TOP
}

enum class ProgressStyle {
    THUMBNAILS,
    WAVE,
    MUSIC,
    PIXEL
}

data class RenderConfig(
    val width: Int,
    val height: Int,
    val layout: LayoutPreset,
    val textDirection: TextDirection,
    val showFrame: Boolean,
    val showProgressBar: Boolean,
    val progressStyle: ProgressStyle,
    val showTitle: Boolean,
    val useGreenscreen: Boolean,
    val title: String?,
    val durationMs: Long,
    val useVideoAudio: Boolean = false,
    val audioLevels: FloatArray = FloatArray(0)
) {
    companion object {
        fun fromInputs(
            layout: LayoutPreset,
            direction: TextDirection,
            frame: Boolean,
            progress: Boolean,
            progressStyle: ProgressStyle,
            titleText: String?,
            durationMs: Long,
            greenscreen: Boolean,
            useVideoAudio: Boolean = false,
            audioLevels: FloatArray = FloatArray(0)
        ): RenderConfig {
            val (w, h) = when (layout) {
                LayoutPreset.VERTICAL -> 720 to 1280
                LayoutPreset.PERSPECTIVE -> 720 to 1280
                else -> 1280 to 720
            }

            return RenderConfig(
                width = w,
                height = h,
                layout = layout,
                textDirection = direction,
                showFrame = frame,
                showProgressBar = progress,
                progressStyle = progressStyle,
                showTitle = !titleText.isNullOrBlank(),
                useGreenscreen = greenscreen,
                title = titleText,
                durationMs = durationMs,
                useVideoAudio = useVideoAudio,
                audioLevels = audioLevels
            )
        }
    }
}
