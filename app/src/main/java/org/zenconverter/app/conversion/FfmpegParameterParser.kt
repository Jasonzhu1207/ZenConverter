package org.zenconverter.app.conversion

import java.util.Locale

internal enum class ParameterProblem {
    Empty, Syntax, Missing, Input, Output, SideFile, Format
}

internal class ParameterError(
    val problem: ParameterProblem,
    val line: Int = 0,
    val key: String = ""
) : IllegalArgumentException()

private data class Word(val value: String, val line: Int)

/** Split the command line once. FFmpeg receives an argv array, never shell input.
 * Keep FFmpeg's own escapes (notably \, and \:) and quotes inside filter strings. */
private fun tokenize(text: String): List<Word> = buildList {
    var pos = 0
    var line = 1
    var quote: Char? = null
    var quoteLine = 0
    var wordLine = 0
    val word = StringBuilder()
    fun finish() {
        if (wordLine != 0) add(Word(word.toString(), wordLine))
        wordLine = 0
        word.clear()
    }
    while (pos < text.length) {
        val ch = text[pos++]
        if (ch == '\u0000') throw ParameterError(ParameterProblem.Syntax, line)
        if (quote == null && ch.isWhitespace()) {
            finish()
            if (ch == '\n') line++
            continue
        }
        val next = text.getOrNull(pos)
        if (ch == '\\' && quote != '\'' && (next == '\n' || (next == '\r' && text.getOrNull(pos + 1) == '\n'))) {
            pos += if (next == '\r') 2 else 1
            line++
            continue
        }
        if (wordLine == 0) wordLine = line
        when {
            ch == quote -> quote = null
            quote == null && (ch == '"' || ch == '\'') -> {
                quote = ch
                quoteLine = line
            }
            ch == '\\' && quote != '\'' && next != null &&
                (next == '"' || next == '\\' || next == '$' || next == '`' ||
                    (quote == null && (next.isWhitespace() || next == '\''))) -> word.append(text[pos++])
            else -> word.append(ch)
        }
        if (ch == '\n') line++
    }
    if (quote != null) throw ParameterError(ParameterProblem.Syntax, quoteLine)
    finish()
}

// FFmpeg 7.1 boolean switches take no value, including their -no… forms.
// Other options (including codec/muxer AVOptions unknown to the UI) take one
// value. This distinction is only needed to locate file operands.
private val switches = setOf(
    "hide_banner", "y", "n", "ignore_unknown", "copy_unknown", "recast_media", "accurate_seek",
    "benchmark", "benchmark_all", "stdin", "dump", "hex", "re", "copyts", "start_at_zero",
    "shortest", "bitexact", "xerror", "copyinkf", "auto_conversion_filters", "stats", "debug_ts",
    "find_stream_info", "display_hflip", "display_vflip", "vn", "force_fps", "autorotate",
    "autoscale", "fix_sub_duration_heartbeat", "an", "sn", "fix_sub_duration", "dn", "qphist"
)
private val sideFiles = setOf(
    "attach", "dump_attachment", "filter_script", "filter_complex_script", "fpre", "report",
    "vstats", "vstats_file", "passlogfile", "sdp_file", "stats_enc_pre", "stats_enc_post", "stats_mux_pre",
    "progress", "segment_list", "hls_segment_filename", "hls_key_info_file"
)
private val nonFileMuxers = setOf(
    "tee", "fifo", "segment", "ssegment", "stream_segment", "hls", "dash", "hds",
    "smoothstreaming", "webm_chunk", "rtp", "rtp_mpegts", "rtsp", "sap"
)
// FFmpeg information commands return text without opening an output file.
private val helpOptions = setOf("-h", "-?", "-help", "--help")
private val informationOptions = setOf(
    "-version", "-buildconf", "-L", "-formats", "-muxers", "-demuxers", "-devices", "-codecs",
    "-decoders", "-encoders", "-bsfs", "-filters", "-pix_fmts", "-layouts", "-sample_fmts",
    "-dispositions", "-colors", "-protocols", "-hwaccels"
)
private val graphKeys = setOf("filter", "vf", "af", "filter_complex", "lavfi")
private val formatName = Regex("""[a-zA-Z0-9][a-zA-Z0-9_+-]*""")
private val protocol = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]+:""")
private val fileSource = Regex("""(?:^|[,;\]])\s*a?movie(?:@[^=]+)?\s*=""")
private val sequencePattern = Regex("""%0?\d*d""")
private val shellOperators = setOf("|", "||", "&", "&&", ";", "<", ">", ">>")

internal class FfmpegParameterParser(private val text: String, private val fallback: TargetId) {
    fun parse(): FfmpegParameters {
        val words = tokenize(text)
        val program = words.firstOrNull()?.value?.substringAfterLast('/')?.substringAfterLast('\\')
        var index = if (program?.lowercase(Locale.ROOT) in setOf("ffmpeg", "ffmpeg.exe")) 1 else 0
        if (index == words.size) throw ParameterError(ParameterProblem.Empty)

        val argv = mutableListOf<String>()
        val inputs = mutableListOf<CommandInput>()
        val outputs = mutableListOf<CommandOutput>()
        val graphs = mutableListOf<String>()
        var timing = FfmpegTiming()
        var format: String? = null
        var formatIndex = -1
        var hasInput = false
        var information = false
        var lastOutput = -1

        fun finishGroup() {
            timing = FfmpegTiming()
            format = null
            formatIndex = -1
        }

        fun addOutput(arg: String, line: Int) {
            val filename = arg.substringAfterLast('/').substringAfterLast('\\')
            val suffix = filename.substringAfterLast('.', "").lowercase(Locale.ROOT).ifEmpty { null }
            val muxer = muxerAliases[format] ?: format
            lastOutput = argv.size
            if (muxer == "null") {
                // The null muxer discards media. Keep its diagnostic output on the card.
                argv += "-"
                finishGroup()
                return
            }
            if (filename.isBlank() || arg == "-" || arg == INPUT_TOKEN || arg in shellOperators ||
                protocol.containsMatchIn(arg) || sequencePattern.containsMatchIn(filename) ||
                (muxer ?: suffix) in nonFileMuxers || (muxer == null && suffix in setOf("m3u8", "mpd")) ||
                (arg != OUTPUT_TOKEN && suffix == null && muxer == null)
            ) throw ParameterError(ParameterProblem.Output, line)
            if (suffix != null && !formatName.matches(suffix)) throw ParameterError(ParameterProblem.Format, line)
            if (muxer != null) argv[formatIndex] = muxer
            outputs += CommandOutput(argv.size, FfmpegOutput.resolve(muxer, filename, fallback), timing)
            argv += OUTPUT_TOKEN
            finishGroup()
        }

        while (index < words.size) {
            val (arg, line) = words[index++]
            fun fail(problem: ParameterProblem): Nothing = throw ParameterError(problem, line, arg.take(48))
            if (!arg.startsWith('-') || arg == "-") {
                addOutput(arg, line)
                continue
            }
            if (arg in informationOptions || arg in helpOptions) {
                information = true
                argv += arg
                if (arg in helpOptions && index < words.size && !words[index].value.startsWith('-')) {
                    argv += words[index++].value
                }
                continue
            }
            val key = arg.drop(1).substringBefore(':')
            if (key.startsWith('/') || key in sideFiles) fail(ParameterProblem.SideFile)
            if (key.isBlank() || key == "-") fail(ParameterProblem.Syntax)
            argv += arg
            if (key in switches || key.removePrefix("no") in switches) continue
            val value = words.getOrNull(index++)?.value ?: fail(ParameterProblem.Missing)
            if (value == OUTPUT_TOKEN || value in shellOperators) fail(ParameterProblem.Missing)
            when {
                arg == "-i" -> {
                    if (value.isBlank() || value == "-" || protocol.containsMatchIn(value)) fail(ParameterProblem.Input)
                    if (format == "lavfi") {
                        if (fileSource.containsMatchIn(value)) fail(ParameterProblem.SideFile)
                        graphs += value
                        argv += value
                    } else {
                        inputs += CommandInput(argv.size, value, timing)
                        argv += INPUT_TOKEN
                    }
                    finishGroup()
                    hasInput = true
                }
                arg == "-f" -> {
                    if (!formatName.matches(value)) fail(ParameterProblem.Format)
                    format = value
                    formatIndex = argv.size
                    argv += value
                }
                else -> {
                    if (key in graphKeys) {
                        if (fileSource.containsMatchIn(value)) fail(ParameterProblem.SideFile)
                        graphs += value
                    }
                    timing.record(arg, value)
                    argv += value
                }
            }
        }

        if (information) {
            if (hasInput || lastOutput >= 0) throw ParameterError(ParameterProblem.Syntax, words.last().line)
            return FfmpegParameters(argv, emptyList(), emptyList(), emptyList())
        }
        if (lastOutput < 0) {
            addOutput(OUTPUT_TOKEN, words.last().line)
        } else if (lastOutput != argv.lastIndex) {
            // A final unbound option group could otherwise silently do nothing.
            throw ParameterError(ParameterProblem.Output, words.last().line)
        }
        if (!hasInput) {
            // Shorthand options belong to the output. Explicit -i keeps native
            // input/output scoping for -ss, -t, -f and other per-file options.
            argv.addAll(0, listOf("-i", INPUT_TOKEN))
            inputs += CommandInput(1, INPUT_TOKEN, FfmpegTiming())
            outputs.replaceAll { it.copy(position = it.position + 2) }
        }
        return FfmpegParameters(argv, inputs, outputs, graphs)
    }
}
