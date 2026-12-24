package org.zenconverter.app.conversion

/** Presets stay on the queue item. Edits and templates are kept verbatim. */
class FfmpegDraft private constructor(
    val active: Boolean,
    val guiText: String,
    val text: String,
    val templateId: String?,
    private val fallback: TargetId
) {
    internal val parameters: FfmpegParameters?
    internal val error: ParameterError?
    internal val modified get() = text != guiText

    init {
        var issue: ParameterError? = null
        parameters = try {
            FfmpegParameterParser(text, fallback).parse()
        } catch (e: ParameterError) {
            issue = e
            null
        }
        error = issue
    }

    internal fun deactivate() = FfmpegDraft(false, guiText, text, templateId, fallback)

    internal fun edit(value: String, id: String? = templateId) =
        FfmpegDraft(true, guiText, value, id, fallback)

    internal fun template(id: String, name: String) =
        FfmpegTemplate(id, name.trim(), fallback, text)

    internal fun load(template: FfmpegTemplate) =
        FfmpegDraft(true, guiText, template.text, template.id, template.fallback)

    companion object {
        internal fun fromGui(
            target: TargetId,
            video: VideoExportOptions,
            audio: AudioExportOptions,
            sourceMs: Long?,
            previous: FfmpegDraft? = null,
            opticalFlow: String? = null
        ): FfmpegDraft {
            val trim = if (target in videoParameterTargets) video.trimRange else audio.trimRange
            val baseline = guiParameters(target, video, audio, trim.durationMs(sourceMs), opticalFlow).render()
            // Switching back and forth is lossless. A change to the effective preset
            // starts a fresh command, without merging unrelated manual arguments.
            if (previous != null && previous.guiText == baseline) return previous.edit(previous.text)
            return FfmpegDraft(true, baseline, baseline, null, target)
        }
    }
}

internal data class FfmpegTemplate(
    val id: String,
    val name: String,
    val fallback: TargetId,
    val text: String
)
