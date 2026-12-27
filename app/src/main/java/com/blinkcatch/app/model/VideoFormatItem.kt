package com.blinkcatch.app.model

data class VideoFormatItem(
    val id: String,
    val label: String,
    val description: String,
    val formatSpec: String,
    val isAudioOnly: Boolean = false
)

object FormatPresets {
    val photoFormat = VideoFormatItem(
        id = "photo",
        label = "Original Photo",
        description = "Full-resolution image",
        formatSpec = "photo"
    )

    /**
     * One-tap default. Capped at 1080p because higher YouTube streams are VP9/AV1 only, which many
     * phones and gallery apps can't play; the service also prefers H.264 + AAC.
     */
    val bestFormat = VideoFormatItem(
        id = "best",
        label = "Best quality",
        description = "Highest quality up to 1080p HD",
        formatSpec = "bestvideo[height<=1080]+bestaudio/best[height<=1080]/best"
    )

    val audioFormat = VideoFormatItem(
        id = "audio",
        label = "MP3",
        description = "Audio only",
        formatSpec = "bestaudio/best",
        isAudioOnly = true
    )

    val defaultFormats = listOf(bestFormat, audioFormat)
}
