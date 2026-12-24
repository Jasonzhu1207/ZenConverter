package org.zenconverter.app.conversion

data class VideoExportOptions(
    val maxShortSidePixels: Int? = null,
    val videoBitrate: Int? = null,
    val videoMimeType: String = VIDEO_MIME_TYPE_H264,
    val maxFrameRate: Int? = null,
    val compressionMode: VideoCompressionMode = VideoCompressionMode.Standard,
    val frameInterpolation: VideoFrameInterpolationMode = VideoFrameInterpolationMode.Off,
    val gifStickerMode: Boolean = false,
    val trimRange: MediaTrimRange = MediaTrimRange(),
    val advanced: VideoAdvancedOptions = VideoAdvancedOptions()
) {
    companion object {
        const val VIDEO_MIME_TYPE_H264 = "video/avc"
        const val VIDEO_MIME_TYPE_H265 = "video/hevc"
        const val VIDEO_MIME_TYPE_VP9 = "video/x-vnd.on2.vp9"
        const val VIDEO_MIME_TYPE_VP8 = "video/x-vnd.on2.vp8"
    }
}

enum class VideoCompressionMode {
    Standard,
    VisualLossless,
    BalancedShrink,
    SmallFile
}

enum class VideoFrameInterpolationMode {
    Off,
    OpticalFlow2x,
    Rife2x
}

data class AudioExportOptions(
    val audioBitrate: Int? = null,
    val mp3BitrateMode: Mp3BitrateMode = Mp3BitrateMode.Cbr,
    val mp3VbrQuality: Int = DEFAULT_MP3_VBR_QUALITY,
    val sampleRateHz: Int? = null,
    val channelCount: Int? = null,
    val trimRange: MediaTrimRange = MediaTrimRange(),
    val advanced: AudioAdvancedOptions = AudioAdvancedOptions()
)

enum class Mp3BitrateMode {
    Cbr,
    Vbr
}

const val DEFAULT_MP3_VBR_QUALITY = 2

data class MediaTrimRange(
    val startSeconds: Double? = null,
    val endSeconds: Double? = null,
    val splitPoints: List<Double> = emptyList()
) {
    val isEnabled: Boolean
        get() = startSeconds != null || endSeconds != null || splitPoints.isNotEmpty()

    val isSplitActive: Boolean
        get() = splitPoints.isNotEmpty()

    val segmentCount: Int
        get() = splitPoints.size + 1
}

data class VideoAdvancedOptions(
    val reverse: Boolean = false,
    val fadeInSeconds: Float? = null,
    val fadeOutSeconds: Float? = null,
    val mirror: VideoMirrorMode = VideoMirrorMode.Off,
    val rotation: VideoRotationMode = VideoRotationMode.None,
    val aspectRatio: VideoAspectRatioMode = VideoAspectRatioMode.Keep,
    val motionBlur: VideoMotionBlurMode = VideoMotionBlurMode.Off
) {
    val hasEnabledEffects: Boolean
        get() = reverse ||
            fadeInSeconds != null ||
            fadeOutSeconds != null ||
            mirror != VideoMirrorMode.Off ||
            rotation != VideoRotationMode.None ||
            aspectRatio != VideoAspectRatioMode.Keep ||
            motionBlur != VideoMotionBlurMode.Off
}

data class AudioAdvancedOptions(
    val reverse: Boolean = false,
    val fadeInSeconds: Float? = null,
    val fadeOutSeconds: Float? = null,
    val volume: AudioVolumeMode = AudioVolumeMode.Original,
    val echo: AudioEchoMode = AudioEchoMode.Off,
    val noiseReduction: AudioNoiseReductionMode = AudioNoiseReductionMode.Off
) {
    val hasEnabledEffects: Boolean
        get() = reverse ||
            fadeInSeconds != null ||
            fadeOutSeconds != null ||
            volume != AudioVolumeMode.Original ||
            echo != AudioEchoMode.Off ||
            noiseReduction != AudioNoiseReductionMode.Off
}

enum class VideoMirrorMode {
    Off,
    Horizontal,
    Vertical,
    Both
}

enum class VideoRotationMode {
    None,
    Clockwise90,
    CounterClockwise90,
    Rotate180
}

enum class VideoAspectRatioMode {
    Keep,
    Fit16By9,
    Fit9By16,
    Fit1By1,
    Crop16By9,
    Crop9By16,
    Crop1By1
}

enum class VideoMotionBlurMode {
    Off,
    Subtle,
    Standard,
    Heavy
}

enum class AudioVolumeMode {
    Original,
    Mute,
    Half,
    OneAndHalf,
    Double
}

enum class AudioEchoMode {
    Off,
    Light,
    Room
}

enum class AudioNoiseReductionMode {
    Off,
    Light,
    Standard
}
