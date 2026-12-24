package org.zenconverter.app.conversion
import org.zenconverter.app.R
import org.zenconverter.app.i18n.LocalizedText
import org.zenconverter.app.i18n.localizedText


import android.net.Uri
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

data class ConversionTaskInput(
    val fileId: String,
    val inputUri: Uri,
    val inputUris: List<Uri>,
    val displayName: String,
    val mimeType: String?,
    val category: ConversionMediaCategory,
    val targetFormat: String,
    val outputDestination: OutputDestination,
    val videoOptions: VideoExportOptions,
    val audioOptions: AudioExportOptions,
    val imageOptions: ImageExportOptions,
    val pdfOptions: PdfExportOptions,
    val pdfSecurityOptions: PdfSecurityOptions = PdfSecurityOptions(),
    val markdownOptions: MarkdownExportOptions = MarkdownExportOptions(),
    val inputInfo: FileBasicInfo? = null,
    val gifFrameMode: GifFrameExportMode = GifFrameExportMode.FirstFrame,
    val pdfPasswords: List<String?> = emptyList(),
    val contactSheetOptions: VideoContactSheetOptions = VideoContactSheetOptions(),
    val customParameters: FfmpegParameters? = null,
    val preserveMetadata: Boolean = false
)

data class VideoContactSheetOptions(
    val rows: Int = 3,
    val columns: Int = 4,
    val widthMode: ContactSheetWidthMode = ContactSheetWidthMode.Canvas,
    val canvasWidthPx: Int = 2048,
    val cellWidthPx: Int = 480,
    val cellHeightMode: ContactSheetCellHeightMode = ContactSheetCellHeightMode.AspectRatio,
    val cellHeightPx: Int = 270,
    val gapPx: Int = 12,
    val outerMarginPx: Int = 20,
    val alignment: ContactSheetAlignment = ContactSheetAlignment.Center,
    val fitMode: ContactSheetFitMode = ContactSheetFitMode.Crop,
    val background: ContactSheetBackground = ContactSheetBackground.Dark,
    val includeHeader: Boolean = true,
    val headerHeightPx: Int = 160,
    val includeTimestamp: Boolean = true,
    val includeWatermark: Boolean = true
) {
    val frameCount: Int
        get() = (rows.coerceIn(1, 10) * columns.coerceIn(1, 10)).coerceAtMost(ContactSheetGeometry.MAX_FRAME_COUNT)

    val grid: ContactSheetGrid
        get() = ContactSheetGrid.from(rows, columns)

    fun withGrid(grid: ContactSheetGrid): VideoContactSheetOptions {
        return copy(rows = grid.rows, columns = grid.cols)
    }
}

enum class ContactSheetWidthMode {
    Canvas,
    Cell
}

enum class ContactSheetCellHeightMode {
    AspectRatio,
    Fixed
}

enum class ContactSheetAlignment {
    Start,
    Center,
    End
}

enum class ContactSheetFitMode {
    Crop,
    Contain,
    Stretch
}

enum class ContactSheetBackground {
    Dark,
    Light,
    Transparent
}

enum class ContactSheetGrid(val rows: Int, val cols: Int, val frameCount: Int) {
    Grid3x3(3, 3, 9),
    Grid3x4(3, 4, 12),
    Grid4x4(4, 4, 16),
    Grid5x5(5, 5, 25);

    val labelKey: String get() = when (this) {
        Grid3x3 -> "3 × 3 (9)"
        Grid3x4 -> "3 × 4 (12)"
        Grid4x4 -> "4 × 4 (16)"
        Grid5x5 -> "5 × 5 (25)"
    }

    companion object {
        fun from(rows: Int, columns: Int): ContactSheetGrid {
            return entries.firstOrNull { it.rows == rows && it.cols == columns } ?: Grid3x4
        }
    }
}

sealed interface OutputDestination {
    object DefaultPublicDirectory : OutputDestination
    data class CustomDirectory(val uri: Uri) : OutputDestination
}

enum class ConversionMediaCategory {
    Video,
    Audio,
    Image,
    Pdf,
    Document,
    Markdown,
    Font,
    Subtitle
}

enum class ImageSuperResolutionMode(val scale: Int) {
    Off(1),
    X2(2),
    X3(3),
    X4(4),
    RealEsrganAnime4x(4),
    RealEsrgan4x(4)
}

data class ImageExportOptions(
    val quality: Int = 90,
    val webpLossless: Boolean = false,
    val superResolution: ImageSuperResolutionMode = ImageSuperResolutionMode.Off
)

data class PdfExportOptions(
    val imagePageMode: PdfImagePageMode = PdfImagePageMode.A4Fit,
    val renderQuality: PdfRenderQuality = PdfRenderQuality.Balanced,
    val compressionPreset: PdfCompressionPreset = PdfCompressionPreset.Balanced,
    val splitOptions: PdfSplitOptions = PdfSplitOptions()
)

enum class PdfSplitMode {
    Custom,
    EveryPage
}

data class PdfSplitOptions(
    val mode: PdfSplitMode = PdfSplitMode.Custom,
    val startPage: Int? = null,
    val endPage: Int? = null,
    val splitAfterPages: List<Int> = emptyList()
) {
    companion object {
        const val MAX_CUSTOM_SPLIT_POINTS = 24
    }

    fun effectiveStartPage(totalPages: Int? = null): Int {
        val raw = startPage ?: 1
        return if (totalPages != null && totalPages > 0) raw.coerceIn(1, totalPages) else raw.coerceAtLeast(1)
    }

    fun effectiveEndPage(totalPages: Int): Int {
        val raw = endPage ?: totalPages
        return raw.coerceIn(1, totalPages)
    }

    fun resolvedRanges(totalPages: Int): List<IntRange> {
        if (totalPages <= 0) return emptyList()
        if (mode == PdfSplitMode.EveryPage) {
            return (1..totalPages).map { page -> page..page }
        }
        val start = startPage ?: 1
        val end = endPage ?: totalPages
        if (start < 1 || end > totalPages || start > end) return emptyList()
        if (splitAfterPages.isEmpty()) {
            return listOf(start..end)
        }
        val ranges = mutableListOf<IntRange>()
        var cursor = start
        for (cutAfter in splitAfterPages) {
            if (cutAfter < cursor || cutAfter >= end) return emptyList()
            ranges.add(cursor..cutAfter)
            cursor = cutAfter + 1
        }
        if (cursor <= end) {
            ranges.add(cursor..end)
        }
        return ranges
    }
}

enum class MarkdownPageSize(val widthPt: Int, val heightPt: Int) {
    A4(595, 842),
    Letter(612, 792)
}

enum class MarkdownFontScale(val bodyPt: Float) {
    Compact(9.5f),
    Standard(10.5f),
    Large(12.0f)
}

data class MarkdownExportOptions(
    val pageSize: MarkdownPageSize = MarkdownPageSize.A4,
    val fontScale: MarkdownFontScale = MarkdownFontScale.Standard,
    val fetchRemoteMedia: Boolean = false,
    val assetsTreeUri: Uri? = null,
    val assetsFolderLabel: String? = null,
    val sourceParentDocumentId: String? = null
)

data class PdfSecurityOptions(
    val mode: PdfSecurityMode = PdfSecurityMode.None,
    val outputPassword: String? = null
)

enum class PdfSecurityMode {
    None,
    Encrypt,
    Decrypt
}

enum class PdfCompressionPreset {
    HighQuality,
    Balanced,
    SmallFile
}

enum class PdfImagePageMode {
    A4Fit,
    OriginalRatio
}

enum class PdfRenderQuality {
    LowResolution,
    Balanced,
    HighDetail
}

enum class GifFrameExportMode {
    FirstFrame,
    FramesAsImages,
    FramesAsSinglePdf,
    FramesAsPdfFiles
}

data class ConversionTaskState(
    val fileId: String,
    val displayName: String,
    val targetFormat: String,
    val status: ConversionTaskStatus,
    val progress: Float,
    val message: LocalizedText,
    val outputUri: Uri? = null,
    val outputUris: List<Uri> = emptyList(),
    val outputDirectoryUri: Uri? = null,
    val outputMimeType: String? = null,
    val outputInfo: FileBasicInfo? = null,
    val noticeMessage: LocalizedText? = null,
    val diagnostic: String? = null
)

enum class ConversionTaskStatus {
    Queued,
    Running,
    Completed,
    Cancelled,
    Failed
}

object ConversionTaskStore {
    val tasks = mutableStateListOf<ConversionTaskState>()
    val summaryMessage = mutableStateOf<LocalizedText?>(null)
    val isRunning = mutableStateOf(false)

    private val inputs = mutableListOf<ConversionTaskInput>()
    private var cancelled = false

    fun prepareRun(nextInputs: List<ConversionTaskInput>) {
        cancelled = false
        inputs.clear()
        inputs.addAll(nextInputs)
        isRunning.value = nextInputs.isNotEmpty()
        summaryMessage.value = if (nextInputs.isEmpty()) null else localizedText(R.string.task_processing)
        tasks.clear()
        tasks.addAll(
            nextInputs.map { input ->
                ConversionTaskState(
                    fileId = input.fileId,
                    displayName = input.displayName,
                    targetFormat = input.targetFormat,
                    status = ConversionTaskStatus.Queued,
                    progress = 0f,
                    message = localizedText(R.string.ui_waiting)
                )
            }
        )
    }

    fun showMessage(message: LocalizedText) {
        summaryMessage.value = message
    }

    // A completed output belongs to the settings used to create it. Editing a
    // single card must not invalidate share actions for the rest of the batch.
    internal fun discardPreviousResult(fileId: String) {
        if (isRunning.value) return
        val index = tasks.indexOfFirst { it.fileId == fileId }
        if (index >= 0) {
            tasks.removeAt(index)
            inputs.removeAt(index)
        }
        summaryMessage.value = tasks.lastOrNull { it.status == ConversionTaskStatus.Failed }?.message
    }

    fun taskCount(): Int = tasks.size

    fun inputAt(index: Int): ConversionTaskInput? = inputs.getOrNull(index)

    fun isCancelled(): Boolean = cancelled

    fun markRunning(index: Int) {
        updateTask(index) { task ->
            task.copy(
                status = ConversionTaskStatus.Running,
                progress = 0f,
                message = localizedText(R.string.task_processing)
            )
        }
        summaryMessage.value = localizedText(R.string.task_processing)
        isRunning.value = true
    }

    fun markSaving(index: Int) {
        updateTask(index) { task ->
            task.copy(
                status = ConversionTaskStatus.Running,
                progress = task.progress.coerceAtLeast(0.98f),
                message = localizedText(R.string.task_saving)
            )
        }
        summaryMessage.value = localizedText(R.string.task_saving)
        isRunning.value = true
    }

    fun updateProgress(index: Int, progress: Float) {
        updateTask(index) { task ->
            task.copy(
                status = ConversionTaskStatus.Running,
                progress = progress.coerceIn(0f, 1f),
                message = localizedText(R.string.task_processing)
            )
        }
    }

    fun markCompleted(
        index: Int,
        outputUri: Uri? = null,
        outputUris: List<Uri> = outputUri?.let { listOf(it) }.orEmpty(),
        outputDirectoryUri: Uri? = null,
        outputMimeType: String? = null,
        outputInfo: FileBasicInfo? = null,
        noticeMessage: LocalizedText? = null
    ) {
        updateTask(index) { task ->
            task.copy(
                status = ConversionTaskStatus.Completed,
                progress = 1f,
                message = localizedText(R.string.ui_flow_complete),
                outputUri = outputUri,
                outputUris = outputUris,
                outputDirectoryUri = outputDirectoryUri,
                outputMimeType = outputMimeType,
                outputInfo = outputInfo,
                noticeMessage = noticeMessage
            )
        }
    }

    fun markFailed(index: Int, message: LocalizedText, diagnostic: String? = null) {
        updateTask(index) { task ->
            task.copy(
                status = ConversionTaskStatus.Failed,
                message = message,
                diagnostic = diagnostic
            )
        }
        summaryMessage.value = message
    }

    fun markRunFinished(customSummary: LocalizedText? = null) {
        isRunning.value = false
        summaryMessage.value = customSummary
            ?: tasks.lastOrNull { it.status == ConversionTaskStatus.Failed }?.message
            ?: localizedText(R.string.ui_flow_complete)
        clearSensitiveInputs()
    }

    fun cancelAll() {
        cancelled = true
        isRunning.value = false
        summaryMessage.value = localizedText(R.string.ui_cancelled)
        for (index in tasks.indices) {
            val task = tasks[index]
            if (task.status == ConversionTaskStatus.Queued || task.status == ConversionTaskStatus.Running) {
                tasks[index] = task.copy(
                    status = ConversionTaskStatus.Cancelled,
                    message = localizedText(R.string.ui_cancelled)
                )
            }
        }
        clearSensitiveInputs()
    }

    fun failRunning(message: LocalizedText) {
        isRunning.value = false
        summaryMessage.value = message
        val index = tasks.indexOfFirst { it.status == ConversionTaskStatus.Running }
        if (index >= 0) {
            tasks[index] = tasks[index].copy(
                status = ConversionTaskStatus.Failed,
                message = message
            )
        }
        clearSensitiveInputs()
    }

    fun clear() {
        cancelled = false
        isRunning.value = false
        summaryMessage.value = null
        inputs.clear()
        tasks.clear()
    }

    fun aggregateProgress(): Float {
        if (tasks.isEmpty()) return 0f
        return tasks.sumOf { it.progress.toDouble() }.toFloat() / tasks.size
    }

    private fun updateTask(
        index: Int,
        transform: (ConversionTaskState) -> ConversionTaskState
    ) {
        if (index !in tasks.indices) return
        tasks[index] = transform(tasks[index])
    }

    private fun clearSensitiveInputs() {
        for (index in inputs.indices) {
            val input = inputs[index]
            if (
                input.pdfPasswords.any { it != null } ||
                input.pdfSecurityOptions.outputPassword != null
            ) {
                inputs[index] = input.copy(
                    pdfPasswords = emptyList(),
                    pdfSecurityOptions = input.pdfSecurityOptions.copy(outputPassword = null)
                )
            }
        }
    }
}
