package org.zenconverter.app.conversion

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToLong

internal val videoParameterTargets = setOf(TargetId.Mp4, TargetId.Mkv, TargetId.Mov, TargetId.Webm)
internal val parameterMuxers = TargetId.entries.mapNotNull { id ->
    val format = ffmpegAudioProfileFor(id)?.format ?: ffmpegVideoProfileFor(id, VideoExportOptions())?.format
    format?.let { id to it }
}.toMap()

internal const val INPUT_TOKEN = "{input}"
internal const val OUTPUT_TOKEN = "{output}"

internal fun MediaTrimRange.durationMs(sourceMs: Long?): Long? {
    val end = endSeconds?.let { (it * 1000).roundToLong() } ?: sourceMs ?: return null
    return (end - ((startSeconds ?: 0.0) * 1000).roundToLong()).coerceAtLeast(0)
}

// These are naming hints, not a list of permitted muxers. A file suffix alone lets
// libavformat select the muxer. An explicit -f takes precedence over a pasted name.
private val muxerExtensions = mapOf(
    "matroska" to "mkv", "ipod" to "m4a", "asf" to "wma", "adts" to "aac",
    "mpegts" to "ts", "mpeg" to "mpg", "mpeg1video" to "m1v", "mpeg2video" to "m2v",
    "webvtt" to "vtt", "yuv4mpegpipe" to "y4m", "rawvideo" to "yuv",
    "ffmetadata" to "ffmeta", "mjpeg" to "mjpg", "s16le" to "pcm", "obu" to "av1"
)
internal val muxerAliases = mapOf("mkv" to "matroska", "m4a" to "ipod", "wma" to "asf", "aac" to "adts", "ts" to "mpegts")
private val targetsByExtension = parameterMuxers.keys.associateBy { it.key.substringBefore(' ').lowercase(Locale.ROOT) }

internal data class FfmpegOutput(
    val target: TargetId,
    val extension: String,
    val baseName: String? = null
) {
    // A custom M4A command may carry a codec other than the GUI's AAC preset.
    val label get() = extension.uppercase(Locale.ROOT)
    val isAudio get() = ffmpegAudioProfileFor(target) != null || extension in audioExtensions

    companion object {
        private val audioExtensions = setOf(
            "aac", "ogg", "oga", "aif", "aiff", "ac3", "eac3", "amr", "alac", "au", "caf",
            "dts", "mka", "mp2", "pcm", "s16le", "tta", "wv", "w64", "weba"
        )

        fun resolve(muxer: String?, filename: String, fallback: TargetId): FfmpegOutput {
            val suffix = filename.substringAfterLast('.', "").lowercase(Locale.ROOT).ifEmpty { null }
            val ext = when {
                muxer == null && suffix == null -> parameterMuxers.getValue(fallback).let { muxerExtensions[it] ?: it }
                muxer == null -> requireNotNull(suffix)
                muxer == "image2" || muxer == "image2pipe" -> suffix ?: "jpg"
                muxer == "matroska" && suffix == "mka" -> suffix
                muxer == "mp4" && suffix in listOf("m4a", "m4v") -> requireNotNull(suffix)
                muxer == "asf" && suffix in listOf("asf", "wmv") -> requireNotNull(suffix)
                else -> muxerExtensions[muxer] ?: muxer
            }
            val baseName = filename.substringBeforeLast('.').trim().takeUnless { it == OUTPUT_TOKEN || it.isBlank() }
            return FfmpegOutput(targetsByExtension[ext] ?: TargetId.CustomFfmpeg, ext, baseName)
        }
    }
}

internal data class CommandInput(val position: Int, val name: String, val timing: FfmpegTiming)
internal data class CommandOutput(val position: Int, val file: FfmpegOutput, val timing: FfmpegTiming)

/** Preserve option order and duplicates. Bind only file positions so literal
 * metadata, filter labels and option values never undergo substitution. */
class FfmpegParameters internal constructor(
    private val arguments: List<String>,
    private val inputs: List<CommandInput>,
    private val destinations: List<CommandOutput>,
    private val graphs: List<String>
) {
    private val primary = inputs.firstOrNull { it.name == INPUT_TOKEN } ?: inputs.firstOrNull()
    internal val extraInputs = inputs.map { it.name }.distinct().filter { it != primary?.name }
    internal val outputs = destinations.map { it.file }
    internal val reportOnly get() = outputs.isEmpty()
    // The queue needs a profile for routing even for a text-only report.
    internal val output = outputs.firstOrNull() ?: FfmpegOutput(TargetId.CustomFfmpeg, "txt")
    internal val outputLabel get() = outputs.joinToString(" + ") { it.label }
    internal val target get() = output.target
    internal val inputCount get() = inputs.size

    internal fun <T> inputSources(selected: T, extra: Map<String, T>): List<T> =
        inputs.map { if (it.name == primary?.name) selected else extra.getValue(it.name) }

    internal fun bind(inputPaths: List<String>, outputPath: String): List<String> =
        bind(inputPaths, listOf(outputPath))

    internal fun bind(inputPaths: List<String>, outputPaths: List<String>): List<String> {
        require(inputPaths.size == inputs.size && outputPaths.size == destinations.size)
        return arguments.toMutableList().apply {
            inputs.forEachIndexed { index, input -> this[input.position] = inputPaths[index] }
            destinations.forEachIndexed { index, output -> this[output.position] = outputPaths[index] }
        }
    }

    // Timing is advisory. Never round, re-order or rewrite FFmpeg arguments.
    internal fun inputDurationMs(sourceMs: Long?) = primary?.timing?.durationMs(sourceMs)
    internal fun progressDurationMs(sourceMs: Long?): Long? {
        val source = inputDurationMs(sourceMs)
        if (reportOnly) return source
        return destinations.maxOfOrNull { it.timing.durationMs(source) ?: return null }
    }
    internal val reversesVideo get() = graphs.any { reverseFilter.containsMatchIn(it) }

    internal fun reverseFrameSize(source: VideoSize): VideoSize {
        val reversed = graphs.filter { reverseFilter.containsMatchIn(it) }
        return reversed.maxOfFrameSize(source)
    }

    private companion object {
        val reverseFilter = Regex("""(?:^|[,;\]])\s*reverse(?=[@=,;\[\s]|$)""")
    }
}

/** Interpret common timestamps for the progress bar only. FFmpeg owns validation. */
internal class FfmpegTiming {
    private var start: Long? = null
    private var fromEnd: Long? = null
    private var length: Long? = null
    private var end: Long? = null
    private var loops = 0

    fun record(key: String, value: String) {
        when (key) {
            "-stream_loop" -> loops = value.toIntOrNull() ?: 0
            "-ss" -> start = timeMs(value)
            "-sseof" -> fromEnd = timeMs(value)
            "-t" -> length = timeMs(value)
            "-to" -> end = timeMs(value)
        }
    }

    fun durationMs(sourceMs: Long?): Long? {
        val seek = start ?: fromEnd?.let { offset -> sourceMs?.plus(offset) } ?: 0L
        val repeats = loops + 1L
        val available = sourceMs?.minus(seek)?.takeIf {
            repeats > 0 && it in 0..Long.MAX_VALUE / repeats
        }?.times(repeats)
        val limit = length ?: end?.minus(seek)
        return listOfNotNull(available, limit).minOrNull()?.takeIf { it > 0 }
    }

    private fun timeMs(value: String): Long? {
        val suffix = when {
            value.endsWith("us") -> "us"
            value.endsWith("ms") -> "ms"
            value.endsWith("s") -> "s"
            else -> ""
        }
        val factor = when (suffix) {
            "us" -> 0.001
            "ms" -> 1.0
            else -> 1000.0
        }
        val parts = value.removePrefix("-").removeSuffix(suffix).split(':')
        if (parts.size > 3) return null
        val time = parts.fold(0.0) { n, part -> n * 60 + (part.toDoubleOrNull() ?: return null) }
        val ms = time * factor
        if (!ms.isFinite() || ms !in 0.0..Long.MAX_VALUE / 4.0) return null
        return (if (value.startsWith('-')) -ms else ms).roundToLong()
    }
}

internal data class VideoSize(val width: Int, val height: Int) {
    val shortSide: Int get() = minOf(width, height)
}

private val cap = Regex("""min\(iw\\,([0-9]+)\)""")
private val dimensions = Regex("""scale=(?:w=)?(\d+):(?:h=)?(\d+)(?::.*)?""")
private val filterSeparator = Regex("""(?<!\\),""")
private val aspectFilters = VideoAspectRatioMode.entries.mapNotNull { mode ->
    ffmpegVideoAspectFilterFor(mode)?.let { it to mode }
}.toMap()

// Estimate buffered dimensions for reverse without treating the filter graph as a whitelist.
internal fun List<String>.maxOfFrameSize(source: VideoSize): VideoSize =
    map { reverseFrameSize(it, source) }.maxByOrNull { it.width.toLong() * it.height } ?: source

internal fun reverseFrameSize(chain: String, source: VideoSize): VideoSize {
    var size = source
    for (raw in chain.split(filterSeparator)) {
        val filter = raw.trim().removePrefixLabels().substringBefore('[').trim()
        if (filter.startsWith("reverse")) break
        val w = size.width
        val h = size.height
        val limit = cap.find(filter)?.groupValues?.get(1)?.toIntOrNull()?.takeIf {
            it > 0 && filter == ffmpegVideoScaleFilterFor(it)
        }
        val aspect = aspectFilters[filter]
        val fixed = dimensions.matchEntire(filter)?.groupValues
        size = when {
            filter.startsWith("transpose=") -> VideoSize(h, w)
            aspect != null -> size.fitAspect(aspect)
            limit != null && size.shortSide > limit -> {
                val factor = limit.toDouble() / size.shortSide
                VideoSize(upperEven(w * factor), upperEven(h * factor))
            }
            fixed != null -> VideoSize(
                fixed[1].toIntOrNull()?.takeIf { it > 0 } ?: w,
                fixed[2].toIntOrNull()?.takeIf { it > 0 } ?: h
            )
            else -> size
        }
    }
    return size
}

private fun String.removePrefixLabels(): String {
    var filter = this
    while (filter.startsWith('[') && ']' in filter) filter = filter.substringAfter(']').trimStart()
    return filter
}

private fun upperEven(value: Double) = (ceil(value / 2) * 2).toInt().coerceAtLeast(2)

private fun VideoSize.fitAspect(mode: VideoAspectRatioMode): VideoSize {
    val ratio = when (mode) {
        VideoAspectRatioMode.Fit16By9, VideoAspectRatioMode.Crop16By9 -> 16.0 / 9
        VideoAspectRatioMode.Fit9By16, VideoAspectRatioMode.Crop9By16 -> 9.0 / 16
        else -> 1.0
    }
    val wide = width > height * ratio
    val crop = mode == VideoAspectRatioMode.Crop16By9 || mode == VideoAspectRatioMode.Crop9By16 ||
        mode == VideoAspectRatioMode.Crop1By1
    fun even(value: Double) = if (crop) (floor(value / 2) * 2).toInt().coerceAtLeast(2) else upperEven(value)
    return if (wide == crop) VideoSize(even(height * ratio), height) else VideoSize(width, even(width / ratio))
}
