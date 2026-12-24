package org.zenconverter.app.conversion

import org.zenconverter.app.settings.FfmpegTemplateStore
import java.nio.file.Files
import java.util.Locale

// Standalone JVM checks. See docs/testing-ffmpeg-parameters.md.
private val range = MediaTrimRange(5.0, 25.0)
private val sound = AudioExportOptions(
    audioBitrate = 192000, sampleRateHz = 48000, channelCount = 2, trimRange = range,
    advanced = AudioAdvancedOptions(
        reverse = true, fadeInSeconds = 0.5f, fadeOutSeconds = 1.5f,
        volume = AudioVolumeMode.OneAndHalf, echo = AudioEchoMode.Room,
        noiseReduction = AudioNoiseReductionMode.Standard
    )
)
private var roundTrips = 0
private fun parse(text: String, target: TargetId = TargetId.Mp4) = FfmpegParameterParser(text, target).parse()

private fun reject(text: String, problem: ParameterProblem, line: Int? = null) {
    try {
        parse(text)
        error("Unexpectedly accepted $text")
    } catch (e: ParameterError) {
        check(e.problem == problem && (line == null || line == e.line)) {
            "$text failed with ${e.problem} at ${e.line} instead of $problem"
        }
    }
}

private fun roundTrip(target: TargetId, video: VideoExportOptions, audio: AudioExportOptions, flow: String? = null) {
    val options = guiParameters(target, video, audio, 20_000, flow)
    val draft = FfmpegDraft.fromGui(target, video, audio, 30_000, opticalFlow = flow)
    val parsed = checkNotNull(draft.parameters) { "${draft.error?.problem} for ${draft.text}" }
    check(parsed.target == target && parsed.progressDurationMs(30_000) == 20_000L)
    check(parsed.bind(listOf("a file.mp4"), "out") == options.arguments("a file.mp4", "out")) { draft.text }
    check(!draft.modified && draft.text.startsWith("ffmpeg ") && draft.text.endsWith(" {output}"))
    roundTrips++
}

private fun checkTargets() {
    check(parameterMuxers.size == 10)
    for (id in parameterMuxers.keys) {
        if (id !in videoParameterTargets) {
            roundTrip(id, VideoExportOptions(), sound)
            roundTrip(id, VideoExportOptions(), sound.copy(mp3BitrateMode = Mp3BitrateMode.Vbr))
            continue
        }
        val codecs = if (id == TargetId.Webm) listOf(VideoExportOptions.VIDEO_MIME_TYPE_VP8, VideoExportOptions.VIDEO_MIME_TYPE_VP9)
            else listOf(VideoExportOptions.VIDEO_MIME_TYPE_H264, VideoExportOptions.VIDEO_MIME_TYPE_H265)
        for (codec in codecs) {
            val base = VideoExportOptions(720, null, codec, 30, trimRange = range)
            for (mode in VideoCompressionMode.entries) roundTrip(id, base.copy(compressionMode = mode), sound)
            roundTrip(id, base.copy(videoBitrate = 2_500_000), sound.copy(advanced = AudioAdvancedOptions(volume = AudioVolumeMode.Mute)))
            for (aspect in VideoAspectRatioMode.entries) {
                val effects = VideoAdvancedOptions(
                    true, 1.0f, 2.0f, VideoMirrorMode.Both, VideoRotationMode.Rotate180, aspect, VideoMotionBlurMode.Heavy
                )
                roundTrip(id, base.copy(advanced = effects), sound)
            }
            roundTrip(id, base.copy(frameInterpolation = VideoFrameInterpolationMode.OpticalFlow2x), sound, opticalFlowGraph(720, 29.97f))
        }
    }
}

private fun checkVideoMetadata() {
    val gui = guiParameters(TargetId.Mp4, VideoExportOptions(), AudioExportOptions(), 20_000, null)
    val normal = gui.arguments()
    check("-map_metadata" !in normal && "-metadata" !in normal && "+use_metadata_tags" !in normal)

    val title = "夏の景色 -map_metadata -1 = sample"
    val common = listOf("title" to title, "creation_time" to "2021-07-09T23:14:59.000000Z")
    val source = VideoMetadata(common, emptyList()) { error("Valid source time must win") }
    val kept = gui.arguments { source.appendTo(it, TargetId.Mp4) }
    check(kept.windowed(2).contains(listOf("-map_metadata", "0")))
    check("creation_time=2021-07-09T23:14:59Z" in kept)
    check("+faststart" in kept && "+use_metadata_tags" !in kept)
    check(gui.arguments() == normal)

    val extended = VideoMetadata(
        listOf(
            "title" to title, "major_brand" to "qt", "rotate" to "90", "duration" to "123",
            "creation_time" to "invalid", "com.apple.quicktime.creationdate" to "2019-05-03T04:05:06.123+0800",
            "com.apple.quicktime.location.ISO6709" to "+12.3456+023.4567/", "bad=tag" to "skip"
        ),
        listOf("creation_time" to "2022-02-03T04:05:06Z")
    ) { null }
    val args = gui.arguments { extended.appendTo(it, TargetId.Mp4) }
    check("+use_metadata_tags" in args && "+faststart" in args && "location=+12.3456+023.4567/" in args)
    check("creation_time=2019-05-02T20:05:06.123Z" in args)
    check("major_brand=" in args && "rotate=" in args && "duration=" in args)
    val frames = buildList { extended.appendTo(this, TargetId.Mkv, fromFrames = true) }
    check("-map_metadata" !in frames && "-movflags" !in frames)
    check(frames.windowed(2).contains(listOf("-metadata", "title=$title")))
    check(frames.none { it.startsWith("bad=") || it.startsWith("rotate=") || it.startsWith("major_brand=") })
    check("creation_time=2019-05-02T20:05:06.123Z" in frames)

    fun date(raw: String, stream: String? = null, indexed: Long? = null): String? {
        val metadata = VideoMetadata(
            listOf("CREATION_TIME" to raw),
            listOfNotNull(stream?.let { "creation_time" to it })
        ) { indexed }
        return buildList { metadata.appendTo(this, TargetId.Webm) }.singleOrNull { it.startsWith("creation_time=") }
    }
    check(date("2022-10-06 20:07:08-04:00") == "creation_time=2022-10-07T00:07:08Z")
    check(date("2023-02-29T12:00:00Z", "2017-12-31T11:22:33Z") == "creation_time=2017-12-31T11:22:33Z")
    check(date("2020", indexed = 1521011366000L) == "creation_time=2018-03-14T07:09:26Z")
    check(date("2018-03-14T07:09:26") == "creation_time=")
    val bare = VideoMetadata(emptyList(), emptyList()) { null }
    check(buildList { bare.appendTo(this, TargetId.Mp4) } == listOf("-map_metadata", "0"))
}

private fun checkEditing() {
    val video = VideoExportOptions(maxFrameRate = 30, trimRange = range)
    val audio = AudioExportOptions(audioBitrate = 192000)
    val draft = FfmpegDraft.fromGui(TargetId.Mp4, video, audio, 30_000)
    check("-ss 5.000 -t 20.000 -i {input}" in draft.text)
    check("-crf 23 -fpsmax 30 -c:a aac -b:a 192000" in draft.text)
    val edited = draft.edit(draft.text.replace("23", "19").replace("mp4", "matroska").replace("veryfast", "medium"))
    val p = checkNotNull(edited.parameters)
    check(p.target == TargetId.Mkv && p.progressDurationMs(30_000) == 20_000L)
    val args = p.bind(listOf("in"), "out")
    check("19" in args && "23" !in args && "medium" in args && args.count { it == "-crf" } == 1)
    val inactive = edited.deactivate()
    check(!inactive.active)
    val restored = FfmpegDraft.fromGui(TargetId.Mp4, video, audio, 30_000, inactive)
    check(restored.active && restored.text == edited.text)
    val preset = FfmpegDraft.fromGui(TargetId.Mov, video.copy(
        compressionMode = VideoCompressionMode.BalancedShrink, videoMimeType = VideoExportOptions.VIDEO_MIME_TYPE_H265,
        maxShortSidePixels = 1080
    ), sound, 30_000, inactive)
    check(!preset.modified && preset.templateId == null)
    check("-crf 24" in preset.text && "-b:a 160000" in preset.text && "-tag:v hvc1" in preset.text)
    check("areverse" !in preset.text && "-f mov" in preset.text)
    val text = "ffmpeg -i {input} -t 0.4 -af afade=t=out:st=18.500:d=1.500 -f mp3 {output}"
    check(edited.edit(text).text == text)
    check(edited.edit("").parameters == null)
    check(edited.edit("").edit("-c copy").parameters?.target == TargetId.Mp4)
}

private fun checkNativeSyntax() {
    val graph = "[0:v]split[l][r];[l]hflip[a];[a][r]hstack=inputs=2[v]"
    val raw = """
        ffmpeg -hide_banner -ss 00:00:01.250 -i "file name.mp4" \
          -filter_complex "$graph" -map '[v]' -map 0:a? -map -0:s? \
          -metadata title="中文 clip" -metadata:s:a:0 'comment={input} {output}' \
          -c copy -c:v:0 libx264 -crf 22 -crf 17 -x264-params "bframes=4:ref=2" \
          -map_metadata -1 -t 2500ms -shortest -f matroska "out name.mkv"
    """.trimIndent().replace("\n", "\r\n")
    val parsed = parse(raw)
    check(parsed.target == TargetId.Mkv && parsed.progressDurationMs(6000) == 2500L)
    check(parsed.bind(listOf("saf:foo bar"), "/cache/out file.mkv") == listOf(
        "-hide_banner", "-ss", "00:00:01.250", "-i", "saf:foo bar", "-filter_complex", graph,
        "-map", "[v]", "-map", "0:a?", "-map", "-0:s?", "-metadata", "title=中文 clip",
        "-metadata:s:a:0", "comment={input} {output}", "-c", "copy", "-c:v:0", "libx264",
        "-crf", "22", "-crf", "17", "-x264-params", "bframes=4:ref=2", "-map_metadata", "-1",
        "-t", "2500ms", "-shortest", "-f", "matroska", "/cache/out file.mkv"
    ))
    val quoted = parse("""ffmpeg.exe -i input\ video.mp4 -vf "scale='min(iw\,720)':-2,tmix=frames=3:weights='1 2 1'" -metadata title="a \"quote\"" -metadata "" output.mov""")
    check(quoted.bind(listOf("in"), "out") == listOf(
        "-i", "in", "-vf", """scale='min(iw\,720)':-2,tmix=frames=3:weights='1 2 1'""",
        "-metadata", "title=a \"quote\"", "-metadata", "", "out"
    ))
    val hybrid = parse("-f lavfi -i color=c=black:s=160x90:d=1 -itsoffset -0.2 -i {input} -map 0:v -map 1:a -f mp4 {output}")
    check(hybrid.inputCount == 1 && hybrid.bind(listOf("real"), "out")[3].startsWith("color="))
    val multi = parse("-i {input} -ss 1.5 -i {input} -map 0:v -map 1:a -c copy out.mkv")
    check(multi.bind(listOf("one", "two"), "out").take(6) == listOf("-i", "one", "-ss", "1.5", "-i", "two"))
    check(parse("-noautorotate -i in.mp4 -vn -c:a copy out.m4a").target == TargetId.M4a)
    check(parse("-i in -c copy out.mkv").bind(listOf("src"), "dst") == listOf("-i","src","-c","copy","dst"))
    check(parse("-c:a libmp3lame -q:a 2 -f mp3").target == TargetId.Mp3)
    check(parse("-f mkv -c:v libaom-av1 -crf 32 -b:v 0 -an").bind(listOf("in"), "out").contains("libaom-av1"))
    check(parse("-threads 0 -b:v 2.5M -maxrate 3M -bufsize 6M -vf eq=contrast=1.2 -f webm").target == TargetId.Webm)
    check(parse("-f mov -f matroska out.mp4").target == TargetId.Mkv)
    check(parse("-f m4a").bind(listOf("in"), "out")[3] == "ipod")
    check(parse("-f wma").target == TargetId.Wma)
    check(parse("-c copy", TargetId.M4a).output.extension == "m4a")
    check(parse("-f adts").output.extension == "aac")
    check(parse("-f mpegts {output}").output.extension == "ts")
    check(parse("-c:a libopus sound.ogg").output.isAudio)
    check(parse("-c:v mpeg4 out.avi").output.label == "AVI")
    check(parse("-f nut").target == TargetId.CustomFfmpeg)
    check(parse("-f custom_muxer").output.extension == "custom_muxer")
    check(parse("-new_encoder_option value").bind(listOf("in"),"out")[2] == "-new_encoder_option")
    val longValue = "x".repeat(16_384)
    check(parse("-metadata comment=$longValue -c copy").bind(listOf("input"),"output")[3].length > 16_384)
    check(parse("-ss 1.234567 -i a -ss 0.1 -to 1.1 -f flac").progressDurationMs(20_000) == 1000L)
    check(parse("-sseof -3 -i in -c copy").progressDurationMs(20_000) == 3000L)
    check(parse("-i in -t 1000000us -c copy").progressDurationMs(null) == 1000L)
    check(parse("-stream_loop 10 -re -i in -c copy").progressDurationMs(4_000) == 44_000L)
    check(parse("-stream_loop -1 -i in -t 10 -c copy").progressDurationMs(4_000) == 10_000L)
    check(parse("-stream_loop -1 -i in -c copy").progressDurationMs(4_000) == null)
    check(parse("-stream_loop -1 -t 2.5s -i in -vf reverse").inputDurationMs(4_000) == 2_500L)
}

private fun checkFiles() {
    val command = parse("""ffmpeg -i "one clip.mp4" -i voice.m4a -ss 2 -i voice.m4a -map 0:v -map 1:a -c copy -t 3 video.mkv -map 2:a -t 5 -c:a libmp3lame "D:\music\track one.mp3" """)
    check(command.inputCount == 3 && command.extraInputs == listOf("voice.m4a"))
    val inputs = command.inputSources("picked video", mapOf("voice.m4a" to "picked audio"))
    check(inputs == listOf("picked video", "picked audio", "picked audio"))
    check(command.outputs.map { it.baseName } == listOf("video", "track one"))
    check(command.outputs.map { it.target } == listOf(TargetId.Mkv, TargetId.Mp3))
    check(command.progressDurationMs(12000) == 5000L)
    check(command.bind(inputs, listOf("out-1", "out-2")) == listOf(
        "-i","picked video","-i","picked audio","-ss","2","-i","picked audio","-map","0:v","-map","1:a",
        "-c","copy","-t","3","out-1","-map","2:a","-t","5","-c:a","libmp3lame","out-2"
    ))
    val swapped = parse("-i other -i {input} -i {input} -map 0 -map 1:a output.mkv")
    check(swapped.extraInputs == listOf("other"))
    check(swapped.inputSources(1, mapOf("other" to 2)) == listOf(2,1,1))
    check(runCatching { swapped.inputSources(1,emptyMap()) }.isFailure)
    val short = parse("-map 0:v -c:v copy -f mkv {output} -map 0:a -c:a copy {output}.m4a")
    check(short.outputs.all { it.baseName == null })
    check(short.bind(listOf("a"),listOf("v","s")) == listOf(
        "-i","a","-map","0:v","-c:v","copy","-f","matroska","v","-map","0:a","-c:a","copy","s"
    ))
    check(parse("-i {input} -i {input} -map 0 -map 1 -f mp4").extraInputs.isEmpty())
    check(parse("-i {input} -f lavfi -i color=c=black:d=2 -map 1:v -map 0:a out.mp4").extraInputs.isEmpty())
}

private fun checkReports() {
    for (query in listOf("-version", "-encoders", "-filters", "-h encoder=libx264", "-formats", "-hwaccels")) {
        val plan = parse("ffmpeg -hide_banner $query")
        check(plan.reportOnly && plan.inputCount == 0 && plan.outputs.isEmpty())
        check(plan.bind(emptyList(), emptyList()) == listOf("-hide_banner") + query.split(" "))
    }
    val discard = parse("ffmpeg -i {input} -vn -af volumedetect -f null -")
    check(discard.reportOnly && discard.bind(listOf("src"), emptyList()) ==
        listOf("-i", "src", "-vn", "-af", "volumedetect", "-f", "null", "-"))
    check(parse("-map 0 -c copy -f null -").inputCount == 1)
    check(parse("-map 0 -f null - -map 0:a -c:a copy out.m4a").outputs.single().target == TargetId.M4a)
    check(!parse("-metadata title=-encoders -c copy").reportOnly)
}

private fun checkValidation() {
    reject("ffmpeg ", ParameterProblem.Empty)
    reject("ffmpeg -i", ParameterProblem.Missing, 1)
    reject("ffmpeg -i input\n-vf \"hflip", ParameterProblem.Syntax, 2)
    reject("-c:a aac \u0000", ParameterProblem.Syntax)
    reject("-i file.mp4 one.mp4 -c copy", ParameterProblem.Output)
    reject("-i file.mp4 -f image2 frame%05d.jpg", ParameterProblem.Output)
    reject("-i file.mp4 -f mp4 out.mp4 -f hls extra.m3u8", ParameterProblem.Output)
    reject("-i https://example.invalid/a.mp4 -c copy file.mkv", ParameterProblem.Input)
    reject("-i in -c copy rtmp://example.invalid/stream", ParameterProblem.Output)
    reject("-i in -i http://example.invalid/other -map 0 -map 1 out.mkv", ParameterProblem.Input)
    reject("ffmpeg -i in -f hls list.m3u8", ParameterProblem.Output)
    reject("-filter_complex_script script.txt -f mp4", ParameterProblem.SideFile)
    reject("-vf movie=extra.mp4 -f mp4", ParameterProblem.SideFile)
    reject("-f ../bad", ParameterProblem.Format)
    reject("-f mp4 {output} && echo done", ParameterProblem.Output)
    reject("-c:v libx264 -f {output}", ParameterProblem.Missing)
}

private fun checkReverseSize() {
    fun size(mode: VideoAspectRatioMode, side: Int? = null, rotate: VideoRotationMode = VideoRotationMode.None): VideoSize {
        val video = VideoExportOptions(maxShortSidePixels = side,
            advanced = VideoAdvancedOptions(reverse = true, aspectRatio = mode, rotation = rotate))
        val gui = guiParameters(TargetId.Mp4, video, AudioExportOptions(), 2000)
        val parsed = parse(gui.render())
        val source = VideoSize(1920, 1080)
        check(parsed.reversesVideo && parsed.reverseFrameSize(source) == gui.reverseFrameSize(source))
        return parsed.reverseFrameSize(source)
    }
    check(size(VideoAspectRatioMode.Keep, 720) == VideoSize(1280, 720))
    check(size(VideoAspectRatioMode.Fit1By1, 720) == VideoSize(720, 720))
    check(size(VideoAspectRatioMode.Fit9By16) == VideoSize(1920, 3414))
    check(size(VideoAspectRatioMode.Crop1By1) == VideoSize(1080, 1080))
    check(size(VideoAspectRatioMode.Fit9By16, 720, VideoRotationMode.Clockwise90) == VideoSize(720, 1280))
    check(parse("-filter_complex '[0:v]reverse[v]' -map '[v]'").reversesVideo)
    check(!parse("-af areverse -metadata comment=reverse").reversesVideo)
    val scaled = parse("-filter_complex '[0:v]scale=320:240,reverse[v];[v]scale=128:96[o]' -map '[o]'")
    check(scaled.reverseFrameSize(VideoSize(640,480)) == VideoSize(320,240))
    check(parse("-i in -vf reverse -t 2").inputDurationMs(70000) == 70000L)
}

private fun checkTemplates() {
    val directory = Files.createTempDirectory("zen-template-check").toFile()
    try {
        val store = FfmpegTemplateStore(directory)
        val draft = FfmpegDraft.fromGui(TargetId.Mp3, VideoExportOptions(), sound, 30_000)
        val content = "ffmpeg  -i {input} -ss 5 -t 3\n-map 0:a -metadata title='示例 文本' -c:a libopus -f ogg {output}"
        val template = draft.edit(content).template("one", "语音")
        store.save(template)
        check(FfmpegTemplateStore(directory).list() == listOf(template))
        val next = FfmpegDraft.fromGui(TargetId.Mp4, VideoExportOptions(), AudioExportOptions(), 10_000)
        val loaded = next.load(template)
        check(loaded.text == content && loaded.parameters?.output?.extension == "ogg")
        val update = loaded.edit(loaded.text.replace("-ss 5", "-ss 2")).template("one", template.name)
        store.save(update)
        check(store.list() == listOf(update))
        store.save(template.copy(id = "two", name = "copy"))
        check(store.list().size == 2)
        check(runCatching { store.save(template.copy(id = "three")) }.isFailure)
        store.delete("two")
        check(store.list() == listOf(update))
        check(runCatching { store.save(template.copy(text = "-i")) }.isFailure)
        check(runCatching { store.save(template.copy(fallback = TargetId.Pdf)) }.isFailure)
        check(store.list() == listOf(update))
        store.delete("one")
        check(store.list().isEmpty() && loaded.text == content)
        val file = directory.resolve("ffmpeg-templates.json")
        val legacy = """{"version":1,"templates":[{"id":"saved","name":"V1","target":"MP3","parameters":"-c:a libmp3lame -f mp3","includeTrim":false}]}"""
        file.writeText(legacy)
        val old = store.list().single()
        check(next.load(old).parameters?.target == TargetId.Mp3)
        store.save(template)
        check(store.list() == listOf(old,template))
        val invalid = legacy.replace("MP3", "PDF")
        file.writeText(invalid)
        check(runCatching { store.save(template) }.isFailure)
        check(file.readText() == invalid)
    } finally {
        directory.listFiles()?.forEach { it.delete() }
        directory.delete()
    }
}

fun main() {
    Locale.setDefault(Locale.FRANCE)
    checkTargets()
    checkVideoMetadata()
    checkEditing()
    checkNativeSyntax()
    checkFiles()
    checkReports()
    checkValidation()
    checkReverseSize()
    checkTemplates()
    println("Passed $roundTrips preset round trips, video metadata, command syntax, files, reports, editing, formats, reverse estimates and templates.")
}
