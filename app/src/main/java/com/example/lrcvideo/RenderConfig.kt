package com.example.lrcvideo

enum class LayoutPreset {
    HORIZONTAL,
    VERTICAL,
    SPLIT
}

enum class TextDirection { BOTTOM, TOP }

data class RenderConfig(
    val width: Int,
    val height: Int,
    val layout: LayoutPreset,
    val textDirection: TextDirection,
    val showFrame: Boolean,
    val showProgressBar: Boolean,
    val showTitle: Boolean,
    val useGreenscreen: Boolean,
    val title: String?,
    val durationMs: Long
) {
    companion object {
        fun fromInputs(
            layout: LayoutPreset,
            direction: TextDirection,
            frame: Boolean,
            progress: Boolean,
            titleText: String?,
            durationMs: Long,
            greenscreen: Boolean
        ): RenderConfig {
            val (w, h) = when (layout) {
                LayoutPreset.VERTICAL -> 720 to 1280
                else -> 1280 to 720
            }
            return RenderConfig(w, h, layout, direction, frame, progress,
                titleText != null && titleText.isNotBlank(), greenscreen, titleText, durationMs)
        }
    }
}