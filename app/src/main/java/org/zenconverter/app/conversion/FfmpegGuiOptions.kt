package org.zenconverter.app.conversion

import java.util.Locale

internal const val FFMPEG_VIDEO_ENCODER_H264 = "libx264"
internal const val FFMPEG_VIDEO_ENCODER_H265 = "libx265"
internal const val FFMPEG_VIDEO_ENCODER_VP9 = "libvpx-vp9"
internal const val FFMPEG_VIDEO_ENCODER_VP8 = "libvpx"
internal const val FFMPEG_AAC_ENCODER = "aac"
internal const val FFMPEG_MP3_ENCODER = "libmp3lame"
internal const val FFMPEG_WAV_ENCODER = "pcm_s16le"
internal const val FFMPEG_FLAC_ENCODER = "flac"
internal const val FFMPEG_WMA_ENCODER = "wmav2"
internal const val FFMPEG_OPUS_ENCODER = "libopus"
internal val OPUS_SUPPORTED_SAMPLE_RATES = setOf(48_000, 24_000, 16_000, 12_000, 8_000)

internal data class FfmpegVideoProfile(
    val videoCodec: String,
    val format: String,
    val useFastStart: Boolean = false,
    val pixelFormat: String = "yuv420p",
    val preset: String? = "veryfast",
    val crf: String,
    val videoTag: String? = null
)

internal data class FfmpegAudioProfile(
    val codec: String,
    val format: String,
    val useFastStart: Boolean = false,
    val supportsBitrate: Boolean = true,
    val supportsAttachedPicture: Boolean = false
)

internal fun ffmpegVideoAudioOptionsFor(
    compressionMode: VideoCompressionMode,
    manualAudioOptions: AudioExportOptions
): AudioExportOptions {
    return when (compressionMode) {
        VideoCompressionMode.Standard -> manualAudioOptions
        VideoCompressionMode.VisualLossless -> AudioExportOptions(audioBitrate = 192_000)
        VideoCompressionMode.BalancedShrink -> AudioExportOptions(audioBitrate = 160_000)
        VideoCompressionMode.SmallFile -> AudioExportOptions(audioBitrate = 128_000)
    }
}

internal fun ffmpegVideoProfileFor(target: TargetId?, video: VideoExportOptions): FfmpegVideoProfile? {
    val format = when (target) {
        TargetId.Mp4 -> "mp4"
        TargetId.Mov -> "mov"
        TargetId.Mkv -> "matroska"
        TargetId.Webm -> "webm"
        else -> return null
    }
    val webm = target == TargetId.Webm
    val codec = when {
        webm && video.videoMimeType == VideoExportOptions.VIDEO_MIME_TYPE_VP8 -> FFMPEG_VIDEO_ENCODER_VP8
        webm -> FFMPEG_VIDEO_ENCODER_VP9
        video.videoMimeType == VideoExportOptions.VIDEO_MIME_TYPE_H265 -> FFMPEG_VIDEO_ENCODER_H265
        else -> FFMPEG_VIDEO_ENCODER_H264
    }
    val fastStart = target == TargetId.Mp4 || target == TargetId.Mov
    return FfmpegVideoProfile(
        videoCodec = codec,
        format = format,
        useFastStart = fastStart,
        videoTag = if (fastStart && codec == FFMPEG_VIDEO_ENCODER_H265) "hvc1" else null,
        preset = when {
            webm -> null
            video.compressionMode == VideoCompressionMode.Standard -> "veryfast"
            else -> "medium"
        },
        crf = videoCrfFor(codec, video.compressionMode)
    )
}

private fun videoCrfFor(codec: String, mode: VideoCompressionMode): String {
    fun quality(h264: Int, h265: Int, vpx: Int) = when (codec) {
        FFMPEG_VIDEO_ENCODER_H265 -> h265
        FFMPEG_VIDEO_ENCODER_VP9, FFMPEG_VIDEO_ENCODER_VP8 -> vpx
        else -> h264
    }
    return when (mode) {
        VideoCompressionMode.Standard -> quality(23, 28, 30)
        VideoCompressionMode.VisualLossless -> quality(18, 20, 24)
        VideoCompressionMode.BalancedShrink -> quality(21, 24, 31)
        VideoCompressionMode.SmallFile -> quality(24, 28, 38)
    }.toString()
}

internal fun ffmpegAudioProfileFor(target: TargetId?): FfmpegAudioProfile? = when (target) {
    TargetId.Mp3 -> FfmpegAudioProfile(FFMPEG_MP3_ENCODER, "mp3", supportsAttachedPicture = true)
    TargetId.M4a -> FfmpegAudioProfile(FFMPEG_AAC_ENCODER, "ipod", useFastStart = true, supportsAttachedPicture = true)
    TargetId.Wav -> FfmpegAudioProfile(FFMPEG_WAV_ENCODER, "wav", supportsBitrate = false)
    TargetId.Flac -> FfmpegAudioProfile(FFMPEG_FLAC_ENCODER, "flac", supportsBitrate = false, supportsAttachedPicture = true)
    TargetId.Wma -> FfmpegAudioProfile(FFMPEG_WMA_ENCODER, "asf")
    TargetId.Opus -> FfmpegAudioProfile(FFMPEG_OPUS_ENCODER, "opus")
    else -> null
}

private fun ffmpegVideoFilterFor(video: VideoExportOptions, durationMs: Long?): String? {
    val advanced = if (video.compressionMode == VideoCompressionMode.Standard) video.advanced else VideoAdvancedOptions()
    val filters = buildList {
        addAll(ffmpegVideoRotationFiltersFor(advanced.rotation))
        addAll(ffmpegVideoMirrorFiltersFor(advanced.mirror))
        ffmpegVideoAspectFilterFor(advanced.aspectRatio)?.let { add(it) }
        ffmpegVideoScaleFilterFor(video.maxShortSidePixels)?.let { add(it) }
        if (advanced.reverse) add("reverse")
        ffmpegVideoMotionBlurFilterFor(advanced.motionBlur)?.let { add(it) }
        advanced.fadeInSeconds?.let { seconds ->
            add("fade=t=in:st=0:d=${ffmpegSeconds(seconds.toDouble())}")
        }
        advanced.fadeOutSeconds?.let { seconds ->
            val start = ffmpegFadeOutStartSeconds(durationMs ?: return@let, seconds)
            add("fade=t=out:st=$start:d=${ffmpegSeconds(seconds.toDouble())}")
        }
    }
    return filters.takeIf { it.isNotEmpty() }?.joinToString(separator = ",")
}

private fun ffmpegVideoRotationFiltersFor(rotation: VideoRotationMode): List<String> {
    return when (rotation) {
        VideoRotationMode.Clockwise90 -> listOf("transpose=clock")
        VideoRotationMode.CounterClockwise90 -> listOf("transpose=cclock")
        VideoRotationMode.Rotate180 -> listOf("transpose=clock", "transpose=clock")
        VideoRotationMode.None -> emptyList()
    }
}

private fun ffmpegVideoMirrorFiltersFor(mirror: VideoMirrorMode): List<String> {
    return when (mirror) {
        VideoMirrorMode.Horizontal -> listOf("hflip")
        VideoMirrorMode.Vertical -> listOf("vflip")
        VideoMirrorMode.Both -> listOf("hflip", "vflip")
        VideoMirrorMode.Off -> emptyList()
    }
}

internal fun ffmpegVideoAspectFilterFor(aspectRatio: VideoAspectRatioMode): String? {
    val ratio = when (aspectRatio) {
        VideoAspectRatioMode.Fit16By9,
        VideoAspectRatioMode.Crop16By9 -> "(16/9)"
        VideoAspectRatioMode.Fit9By16,
        VideoAspectRatioMode.Crop9By16 -> "(9/16)"
        VideoAspectRatioMode.Fit1By1,
        VideoAspectRatioMode.Crop1By1 -> "1"
        VideoAspectRatioMode.Keep -> return null
    }
    return when (aspectRatio) {
        VideoAspectRatioMode.Fit16By9,
        VideoAspectRatioMode.Fit9By16,
        VideoAspectRatioMode.Fit1By1 ->
            "pad=w='if(gt(iw/ih\\,$ratio)\\,iw\\,ceil(ih*$ratio/2)*2)':" +
                "h='if(gt(iw/ih\\,$ratio)\\,ceil(iw/($ratio)/2)*2\\,ih)':" +
                "x=(ow-iw)/2:y=(oh-ih)/2:color=black"
        VideoAspectRatioMode.Crop16By9,
        VideoAspectRatioMode.Crop9By16,
        VideoAspectRatioMode.Crop1By1 ->
            "crop=w='if(gt(iw/ih\\,$ratio)\\,floor(ih*$ratio/2)*2\\,iw)':" +
                "h='if(gt(iw/ih\\,$ratio)\\,ih\\,floor(iw/($ratio)/2)*2)':" +
                "x=(iw-ow)/2:y=(ih-oh)/2"
        VideoAspectRatioMode.Keep -> null
    }
}

internal fun ffmpegVideoScaleFilterFor(targetShortSide: Int?): String? {
    val shortSide = targetShortSide?.takeIf { it > 0 } ?: return null
    return "scale=w='if(gte(iw\\,ih)\\,-2\\,min(iw\\,$shortSide))':" +
        "h='if(gte(iw\\,ih)\\,min(ih\\,$shortSide)\\,-2)':flags=lanczos"
}

internal fun ffmpegVideoMotionBlurFilterFor(motionBlur: VideoMotionBlurMode): String? {
    return when (motionBlur) {
        VideoMotionBlurMode.Subtle -> "tmix=frames=3:weights='1 2 1'"
        VideoMotionBlurMode.Standard -> "tmix=frames=5:weights='1 2 4 2 1'"
        VideoMotionBlurMode.Heavy -> "tmix=frames=7:weights='1 1 2 4 2 1 1'"
        VideoMotionBlurMode.Off -> null
    }
}

private fun ffmpegAudioFilterFor(
    audioOptions: AudioExportOptions,
    durationMs: Long?,
    forceReverse: Boolean = false
): String? {
    val advanced = audioOptions.advanced
    val filters = buildList {
        if (forceReverse || advanced.reverse) add("areverse")
        ffmpegAudioDenoiseFilterFor(advanced.noiseReduction)?.let { add(it) }
        when (advanced.volume) {
            AudioVolumeMode.Mute -> add("volume=0")
            AudioVolumeMode.Half -> add("volume=0.5")
            AudioVolumeMode.OneAndHalf -> add("volume=1.5")
            AudioVolumeMode.Double -> add("volume=2.0")
            AudioVolumeMode.Original -> Unit
        }
        when (advanced.echo) {
            AudioEchoMode.Light -> add("aecho=0.8:0.88:60:0.35")
            AudioEchoMode.Room -> add("aecho=0.8:0.9:80|160:0.35|0.25")
            AudioEchoMode.Off -> Unit
        }
        advanced.fadeInSeconds?.let { seconds ->
            add("afade=t=in:st=0:d=${ffmpegSeconds(seconds.toDouble())}")
        }
        advanced.fadeOutSeconds?.let { seconds ->
            val start = ffmpegFadeOutStartSeconds(durationMs ?: return@let, seconds)
            add("afade=t=out:st=$start:d=${ffmpegSeconds(seconds.toDouble())}")
        }
    }
    return filters.takeIf { it.isNotEmpty() }?.joinToString(separator = ",")
}

private fun ffmpegAudioDenoiseFilterFor(mode: AudioNoiseReductionMode): String? {
    return when (mode) {
        AudioNoiseReductionMode.Light -> "afftdn=nr=6"
        AudioNoiseReductionMode.Standard -> "afftdn=nr=12"
        AudioNoiseReductionMode.Off -> null
    }
}

private fun ffmpegFadeOutStartSeconds(durationMs: Long, fadeSeconds: Float): String {
    val startSeconds = (durationMs.toDouble() / 1000.0 - fadeSeconds.toDouble())
        .coerceAtLeast(0.0)
    return ffmpegSeconds(startSeconds)
}

internal fun ffmpegSeconds(seconds: Double): String {
    return String.format(Locale.US, "%.3f", seconds)
}

/** The editor and ordinary exports both use these resolved options, including preset overrides. */
internal fun guiParameters(
    target: TargetId,
    video: VideoExportOptions,
    audio: AudioExportOptions,
    durationMs: Long?,
    opticalFlow: String? = null
): GuiFfmpegOptions {
    val profile = ffmpegVideoProfileFor(target, video)
    val audioProfile = requireNotNull(ffmpegAudioProfileFor(when {
        profile == null -> target
        target == TargetId.Webm -> TargetId.Opus
        else -> TargetId.M4a
    }))
    val trim = if (profile == null) audio.trimRange else video.trimRange
    val options = buildMap {
        if (profile != null) {
            put("-c:v", profile.videoCodec)
            put("-pix_fmt", profile.pixelFormat)
            if (target == TargetId.Webm) {
                put("-deadline", "realtime")
                put("-cpu-used", "4")
                if (profile.videoCodec == FFMPEG_VIDEO_ENCODER_VP9) put("-row-mt", "1")
                put("-threads", Runtime.getRuntime().availableProcessors().coerceIn(1, 8).toString())
            }
            profile.preset?.let { put("-preset", it) }
            if (video.videoBitrate != null) {
                put("-b:v", video.videoBitrate.toString())
            } else {
                if (target == TargetId.Webm) put("-b:v", "0")
                put("-crf", profile.crf)
            }
            (opticalFlow ?: ffmpegVideoFilterFor(video, durationMs))?.let { put("-vf", it) }
            if (video.frameInterpolation == VideoFrameInterpolationMode.Off) {
                video.maxFrameRate?.takeIf { it > 0 }?.let { put("-fpsmax", it.toString()) }
            }
        }

        val sound = if (profile == null) audio else ffmpegVideoAudioOptionsFor(video.compressionMode, audio)
        if (profile != null && sound.advanced.volume == AudioVolumeMode.Mute) {
            put("-an", "")
        } else {
            put("-c:a", audioProfile.codec)
            val reverse = profile != null && video.compressionMode == VideoCompressionMode.Standard &&
                opticalFlow == null && video.advanced.reverse
            ffmpegAudioFilterFor(sound, durationMs, reverse)?.let { put("-af", it) }
            if (audioProfile.supportsBitrate) {
                if (target == TargetId.Mp3 && sound.mp3BitrateMode == Mp3BitrateMode.Vbr) {
                    put("-q:a", sound.mp3VbrQuality.coerceIn(0, 9).toString())
                } else sound.audioBitrate?.let { put("-b:a", it.toString()) }
            }
            sound.sampleRateHz?.takeIf {
                audioProfile.codec != FFMPEG_OPUS_ENCODER || it in OPUS_SUPPORTED_SAMPLE_RATES
            }?.let { put("-ar", it.toString()) }
            sound.channelCount?.let { put("-ac", it.toString()) }
        }
    }
    return GuiFfmpegOptions(target, trim, options)
}

internal fun opticalFlowGraph(shortSide: Int?, sourceFps: Float): String = buildList {
    ffmpegVideoScaleFilterFor(shortSide)?.let { add(it) }
    val fps = (sourceFps * 2f).coerceIn(24f, 120f)
    val rate = ffmpegSeconds(fps.toDouble()).trimEnd('0').trimEnd('.')
    add("minterpolate=fps=$rate:mi_mode=mci:mc_mode=obmc:me_mode=bilat:me=epzs:mb_size=16:search_param=32:vsbmc=0:scd=fdiff:scd_threshold=10")
}.joinToString(",")

/** Only the normal export and the initial text use the preset builder. */
internal class GuiFfmpegOptions(
    private val target: TargetId,
    private val trim: MediaTrimRange,
    private val options: Map<String, String>
) {
    fun reverseFrameSize(source: VideoSize) = reverseFrameSize(options["-vf"].orEmpty(), source)

    fun arguments(
        input: String = INPUT_TOKEN,
        output: String = OUTPUT_TOKEN,
        startSeconds: Double = trim.startSeconds ?: 0.0,
        durationLimitMs: Long? = trim.durationMs(null),
        trimmed: Boolean = trim.isEnabled,
        pictureStreamIndex: Long? = null,
        flacBitDepth: Int? = null,
        addMetadata: (MutableList<String>) -> Unit = {}
    ): List<String> = buildList {
        val audio = ffmpegAudioProfileFor(target)
        addAll(listOf("-hide_banner", "-nostdin"))
        if (audio != null) addAll(listOf("-loglevel", "error"))
        add("-y")
        if (startSeconds > 0.0) addAll(listOf("-ss", ffmpegSeconds(startSeconds)))
        if (durationLimitMs != null && durationLimitMs > 0) {
            addAll(listOf("-t", ffmpegSeconds(durationLimitMs / 1000.0)))
        }
        addAll(listOf("-i", input))
        if (audio == null) {
            addAll(listOf("-ignore_unknown", "-map", "0:v:0"))
            if ("-an" !in options) addAll(listOf("-map", "0:a:0?"))
            addAll(listOf("-sn", "-dn"))
        } else {
            addAll(listOf("-map", "0:a:0"))
            if (audio.supportsAttachedPicture) {
                addAll(listOf("-map", pictureStreamIndex?.let { "0:$it" } ?: "0:v:disp:attached_pic?", "-c:v", "copy"))
            } else add("-vn")
            addAll(listOf("-sn", "-dn", "-map_metadata", "0", "-map_metadata:s:a:0", "0:s:a:0"))
            addAll(listOf("-map_chapters", if (trimmed) "-1" else "0"))
            addMetadata(this)
        }
        for ((key, value) in options) {
            add(key)
            if (key != "-an") add(value)
        }
        if (target == TargetId.Flac && flacBitDepth != null) {
            addAll(listOf("-bits_per_raw_sample", flacBitDepth.toString()))
        }
        if (target == TargetId.Mp4 || target == TargetId.Mov || audio?.useFastStart == true) {
            if (options["-c:v"] == FFMPEG_VIDEO_ENCODER_H265) addAll(listOf("-tag:v", "hvc1"))
            addAll(listOf("-movflags", "+faststart"))
        }
        addAll(listOf("-f", parameterMuxers.getValue(target), output))
    }

    fun render(): String = arguments().joinToString(" ", prefix = "ffmpeg ") { arg ->
        if (arg.any { it.isWhitespace() || it in "'\"\\;|()?" }) {
            "\"" + arg.replace("\"", "\\\"") + "\""
        } else arg
    }
}
