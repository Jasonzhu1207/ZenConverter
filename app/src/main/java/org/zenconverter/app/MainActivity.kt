package org.zenconverter.app

import org.zenconverter.app.conversion.TargetId
import org.zenconverter.app.R
import org.zenconverter.app.i18n.LocalizedText
import org.zenconverter.app.i18n.localizedText
import org.zenconverter.app.i18n.LocalizedFailure
import org.zenconverter.app.i18n.localizedFailure


import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.pdf.LoadParams
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ext.SdkExtensions
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import android.content.res.Configuration
import org.zenconverter.app.i18n.AppLanguages
import androidx.activity.result.IntentSenderRequest
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.lifecycleScope
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import org.zenconverter.app.conversion.AudioExportOptions
import org.zenconverter.app.conversion.ConversionMediaCategory
import org.zenconverter.app.conversion.ConversionService
import org.zenconverter.app.conversion.ConversionTaskInput
import org.zenconverter.app.conversion.ConversionTaskState
import org.zenconverter.app.conversion.ConversionTaskStatus
import org.zenconverter.app.conversion.ConversionTaskStore
import org.zenconverter.app.conversion.FileBasicInfo
import org.zenconverter.app.conversion.FileBasicInfoReader
import org.zenconverter.app.conversion.GifFrameExportMode
import org.zenconverter.app.conversion.ImageExportOptions
import org.zenconverter.app.conversion.MarkdownExportOptions
import org.zenconverter.app.conversion.MediaTrimRange
import org.zenconverter.app.conversion.OutputDestination
import org.zenconverter.app.conversion.PdfExportOptions
import org.zenconverter.app.conversion.PdfSecurityMode
import org.zenconverter.app.conversion.PdfSecurityOptions
import org.zenconverter.app.conversion.PdfSplitMode
import org.zenconverter.app.conversion.PdfSplitValidationError
import org.zenconverter.app.conversion.PdfSplitValidator
import org.zenconverter.app.conversion.VideoExportOptions
import org.zenconverter.app.metadata.MetadataInspection
import org.zenconverter.app.metadata.MetadataMessageKey
import org.zenconverter.app.metadata.MetadataOperationException
import org.zenconverter.app.metadata.MetadataPrivacyManager
import org.zenconverter.app.metadata.MetadataStatusMessage
import org.zenconverter.app.metadata.MetadataTargetKind
import org.zenconverter.app.metadata.MetadataToolState
import org.zenconverter.app.model.EsrganModelManager
import org.zenconverter.app.model.EsrganModelSpec
import org.zenconverter.app.model.EsrganModelUiState
import org.zenconverter.app.model.RifeModelManager
import org.zenconverter.app.model.RifeModelSpec
import org.zenconverter.app.model.RifeModelUiState
import org.zenconverter.app.office.OfficeFontManager
import org.zenconverter.app.office.OfficeFontSpec
import org.zenconverter.app.office.OfficeFontUiState
import org.zenconverter.app.settings.AppPreferences
import androidx.compose.runtime.mutableStateMapOf
import org.zenconverter.app.settings.SavedOutputDirectory
import org.zenconverter.app.ui.ExternalImportTarget
import org.zenconverter.app.ui.FileCategory
import org.zenconverter.app.ui.PdfOutputPasswordPrompt
import org.zenconverter.app.ui.PdfPasswordPrompt
import org.zenconverter.app.ui.ZenConverterApp
import org.zenconverter.app.ui.OutputDirectory
import org.zenconverter.app.ui.OutputLocationMode
import org.zenconverter.app.ui.PdfMergeGroup
import org.zenconverter.app.ui.PdfMergeType
import org.zenconverter.app.ui.QueuedFile
import org.zenconverter.app.ui.messageText
import org.zenconverter.app.ui.supportsMetadataPreservation
import org.zenconverter.app.ui.TaskProgress
import org.zenconverter.app.ui.TaskProgressStatus
import org.zenconverter.app.ui.TargetFormat
import org.zenconverter.app.ui.VideoMergeGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.ArrayDeque
import java.util.Locale
import java.util.UUID

class MainActivity : AppCompatActivity() {
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        AppLanguages.configurationChanged()
    }
    private val queuedFiles = mutableStateListOf<QueuedFile>()
    private val pdfMergeGroups = mutableStateListOf<PdfMergeGroup>()
    private val videoMergeGroups = mutableStateListOf<VideoMergeGroup>()
    private val outputDirectory = mutableStateOf<OutputDirectory?>(null)
    private val outputLocationMode = mutableStateOf(OutputLocationMode.Default)
    private val pdfPasswordPrompt = mutableStateOf<PdfPasswordPrompt?>(null)
    private val pdfOutputPasswordPrompt = mutableStateOf<PdfOutputPasswordPrompt?>(null)
    private val metadataToolState = mutableStateOf<MetadataToolState>(MetadataToolState.Empty)
    private val esrganModelStates = mutableStateMapOf<String, EsrganModelUiState>()
    private val esrganDownloadJobs = mutableMapOf<String, Job>()
    private val rifeModelStates = mutableStateMapOf<String, RifeModelUiState>()
    private val rifeDownloadJobs = mutableMapOf<String, Job>()
    private val officeFontStates = mutableStateMapOf<String, OfficeFontUiState>()
    private val officeFontDownloadJobs = mutableMapOf<String, Job>()
    private val pendingQueuedPdfSelections = ArrayDeque<PendingQueuedPdfSelection>()
    private var pendingPdfOutputPasswordQueuedFileIds: List<String> = emptyList()
    private var pendingMetadataTargetKind: MetadataTargetKind? = null
    private var pendingMetadataMediaWriteGrant: PendingMetadataMediaWriteGrant? = null
    private var pendingMetadataReadPermissionRetry: PendingMetadataMediaWriteGrant? = null
    private var pendingAlbumPickKind: AlbumPickKind? = null
    private var pendingMarkdownAssetsFileIds: List<String> = emptyList()
    private var activeQueuedPdfPasswordSelection: PendingQueuedPdfSelection? = null
    private var pdfProbeRunning = false
    private var pdfBoxReady = false
    private var pdfSelectionGeneration = 0
    private var externalImportGeneration = 0
    private val supportedVideoMimeTypes = setOf(
        VideoExportOptions.VIDEO_MIME_TYPE_H264,
        VideoExportOptions.VIDEO_MIME_TYPE_H265,
        VideoExportOptions.VIDEO_MIME_TYPE_VP9,
        VideoExportOptions.VIDEO_MIME_TYPE_VP8
    )

    private val requestNotificationPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        requestLegacyWritePermissionThenStart()
    }

    private val requestLegacyWritePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startConversion()
        } else {
            ConversionTaskStore.showMessage(localizedText(R.string.ui_storage_permission_required))
        }
    }

    private val openDocuments = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        enqueueSelectedDocumentsFromUris(uris)
    }

    private val openImportFiles = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        enqueueSelectedDocumentsFromUris(galleryUrisFromIntent(result.data))
    }

    private val openImportAlbum = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val uris = galleryUrisFromIntent(result.data)
        enqueueSelectedDocumentsFromUris(uris)
    }

    private val requestAlbumMediaReadPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val kind = pendingAlbumPickKind ?: return@registerForActivityResult
        pendingAlbumPickKind = null
        if (granted) {
            openGalleryPicker(kind)
        } else {
            ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_gallery_import_needs_storage_permission))
        }
    }

    private val openImportFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult

        persistInputFilePermission(uri)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { listFolderDocuments(uri) }
            }
            val documents = result.getOrElse { throwable ->
                Log.w(TAG, "Could not read import folder $uri", throwable)
                emptyList()
            }
            if (documents.isEmpty()) {
                ConversionTaskStore.showMessage(localizedText(R.string.message_no_supported_files_were_added))
            } else {
                enqueueUnifiedDocuments(documents)
            }
        }
    }

    private val openMarkdownAssetsFolder = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val targetIds = pendingMarkdownAssetsFileIds
        pendingMarkdownAssetsFileIds = emptyList()
        if (uri == null || targetIds.isEmpty()) return@registerForActivityResult

        persistInputFilePermission(uri)
        val label = describeTreeUri(uri)
        updateQueuedFilesById(targetIds.toSet()) { file ->
            file.copy(
                markdownOptions = file.markdownOptions.copy(
                    assetsTreeUri = uri,
                    assetsFolderLabel = label,
                    sourceParentDocumentId = null
                )
            )
        }
    }

    private val openOutputDirectory = registerForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@registerForActivityResult

        val persisted = persistOutputDirectoryPermission(uri)
        val directory = OutputDirectory(
            uri = uri,
            label = describeTreeUri(uri),
            persistablePermissionSaved = persisted
        )
        outputDirectory.value = directory
        if (persisted) {
            AppPreferences.saveOutputDirectory(
                this,
                SavedOutputDirectory(uri = directory.uri, label = directory.label)
            )
        } else {
            AppPreferences.clearOutputDirectory(this)
        }
    }

    private val openMetadataDocument = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val kind = pendingMetadataTargetKind ?: return@registerForActivityResult
        pendingMetadataTargetKind = null
        if (result.resultCode != Activity.RESULT_OK) return@registerForActivityResult
        val uri = result.data?.data ?: return@registerForActivityResult

        val canWrite = persistMetadataFilePermission(
            uri = uri,
            requestWrite = kind == MetadataTargetKind.Image
        )
        inspectMetadataSelection(uri, kind, canWrite)
    }

    private val requestMetadataMediaReadPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingMetadataReadPermissionRetry ?: return@registerForActivityResult
        pendingMetadataReadPermissionRetry = null
        val ready = metadataToolState.value as? MetadataToolState.Ready ?: return@registerForActivityResult
        if (ready.inspection.uri != pending.uri) return@registerForActivityResult
        if (granted) {
            when (pending.operation) {
                MetadataWriteOperation.Clean -> cleanSelectedMetadata(allowMediaWriteRequest = true)
                MetadataWriteOperation.Restore -> {
                    val backupId = pending.backupId ?: return@registerForActivityResult
                    restoreSelectedMetadata(
                        backupId = backupId,
                        allowMediaWriteRequest = true
                    )
                }
            }
        } else {
            metadataToolState.value = ready.copy(
                busy = false,
                message = MetadataStatusMessage(MetadataMessageKey.WritePermissionNeeded)
            )
        }
    }

    private val requestMetadataMediaWrite = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val pending = pendingMetadataMediaWriteGrant ?: return@registerForActivityResult
        pendingMetadataMediaWriteGrant = null
        if (result.resultCode == Activity.RESULT_OK) {
            val ready = metadataToolState.value as? MetadataToolState.Ready ?: return@registerForActivityResult
            if (ready.inspection.uri != pending.uri) return@registerForActivityResult
            when (pending.operation) {
                MetadataWriteOperation.Clean -> cleanSelectedMetadata(allowMediaWriteRequest = false)
                MetadataWriteOperation.Restore -> {
                    val backupId = pending.backupId ?: return@registerForActivityResult
                    restoreSelectedMetadata(
                        backupId = backupId,
                        allowMediaWriteRequest = false
                    )
                }
            }
        } else {
            val ready = metadataToolState.value as? MetadataToolState.Ready ?: return@registerForActivityResult
            metadataToolState.value = ready.copy(
                busy = false,
                message = MetadataStatusMessage(MetadataMessageKey.WritePermissionNeeded)
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)
        AppLanguages.migrate(this)
        restoreOutputLocationPreference()
        refreshEsrganModelState()
        refreshRifeModelState()
        refreshOfficeFontState()
        setContent {
            ZenConverterApp(
                queuedFiles = queuedFiles,
                pdfMergeGroups = pdfMergeGroups,
                videoMergeGroups = videoMergeGroups,
                supportedVideoMimeTypes = supportedVideoMimeTypes,
                outputLocationMode = outputLocationMode.value,
                outputDirectory = outputDirectory.value,
                onOutputLocationModeChange = { mode ->
                    if (mode == OutputLocationMode.Custom) {
                        val current = outputDirectory.value
                        if (current != null && !AppPreferences.isOutputDirectoryAccessible(this, current.uri)) {
                            outputDirectory.value = null
                            AppPreferences.clearOutputDirectory(this)
                            ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_custom_output_folder_no_longer_exists_reset_to_default_directory))
                        }
                    }
                    outputLocationMode.value = mode
                    AppPreferences.setUsesCustomOutput(
                        this,
                        mode == OutputLocationMode.Custom
                    )
                },
                onPickFiles = {
                    launchFileImportPicker()
                },
                onPickAlbumImages = {
                    requestAlbumPermissionThenPick(AlbumPickKind.Images)
                },
                onPickAlbumVideos = {
                    requestAlbumPermissionThenPick(AlbumPickKind.Videos)
                },
                onPickFolder = {
                    openImportFolder.launch(null)
                },
                onPickMarkdownAssetsFolder = { fileIds ->
                    pendingMarkdownAssetsFileIds = fileIds
                    openMarkdownAssetsFolder.launch(null)
                },
                onUpdateQueuedFile = { updatedFile ->
                    updateQueuedFile(updatedFile)
                },
                onUpdateQueuedFiles = { updatedFiles ->
                    updateQueuedFiles(updatedFiles)
                },
                onCreatePdfMergeGroup = { mergeType ->
                    createPdfMergeGroup(mergeType)
                },
                onUpdatePdfMergeGroup = { updatedGroup ->
                    updatePdfMergeGroup(updatedGroup)
                },
                onRemovePdfMergeGroup = { groupId ->
                    pdfMergeGroups.removeAll { it.id == groupId }
                },
                onAddFileToPdfMergeGroup = { groupId, fileId ->
                    addFileToPdfMergeGroup(groupId, fileId)
                },
                onRemoveFileFromPdfMergeGroup = { groupId, fileId ->
                    removeFileFromPdfMergeGroup(groupId, fileId)
                },
                onCreateVideoMergeGroup = {
                    createVideoMergeGroup()
                },
                onUpdateVideoMergeGroup = { updatedGroup ->
                    updateVideoMergeGroup(updatedGroup)
                },
                onRemoveVideoMergeGroup = { groupId ->
                    videoMergeGroups.removeAll { it.id == groupId }
                },
                onAddFileToVideoMergeGroup = { groupId, fileId ->
                    addFileToVideoMergeGroup(groupId, fileId)
                },
                onRemoveFileFromVideoMergeGroup = { groupId, fileId ->
                    removeFileFromVideoMergeGroup(groupId, fileId)
                },
                onPickOutputDirectory = {
                    openOutputDirectory.launch(null)
                },
                onRemoveFile = { fileId ->
                    removeQueuedFile(fileId)
                },
                onClearQueue = {
                    queuedFiles.clear()
                    pdfMergeGroups.clear()
                    videoMergeGroups.clear()
                    pendingQueuedPdfSelections.clear()
                    activeQueuedPdfPasswordSelection = null
                    pendingPdfOutputPasswordQueuedFileIds = emptyList()
                    pdfSelectionGeneration += 1
                    externalImportGeneration += 1
                    pdfPasswordPrompt.value = null
                    pdfOutputPasswordPrompt.value = null
                    ConversionTaskStore.clear()
                },
                conversionTasks = ConversionTaskStore.tasks.map { it.toUiProgress() },
                conversionSummary = ConversionTaskStore.summaryMessage.value,
                isConversionRunning = ConversionTaskStore.isRunning.value,
                metadataToolState = metadataToolState.value,
                esrganModelStates = esrganModelStates,
                rifeModelStates = rifeModelStates,
                officeFontStates = officeFontStates,
                pdfPasswordPrompt = pdfPasswordPrompt.value,
                pdfOutputPasswordPrompt = pdfOutputPasswordPrompt.value,
                onPickMetadataImage = {
                    openMetadataPicker(MetadataTargetKind.Image)
                },
                onPickMetadataVideo = {
                    openMetadataPicker(MetadataTargetKind.Video)
                },
                onCleanMetadata = {
                    cleanSelectedMetadata()
                },
                onRestoreMetadata = { backupId ->
                    restoreSelectedMetadata(backupId)
                },
                onDownloadEsrganModel = { spec ->
                    downloadEsrganModel(spec)
                },
                onCancelEsrganModelDownload = { spec ->
                    cancelEsrganModelDownload(spec)
                },
                onDownloadRifeModel = { spec ->
                    downloadRifeModel(spec)
                },
                onCancelRifeModelDownload = { spec ->
                    cancelRifeModelDownload(spec)
                },
                onDownloadOfficeFont = { spec ->
                    downloadOfficeFont(spec)
                },
                onCancelOfficeFontDownload = { spec ->
                    cancelOfficeFontDownload(spec)
                },
                onDeleteOfficeFont = { spec ->
                    deleteOfficeFont(spec)
                },
                onSubmitPdfPassword = { password ->
                    val queuedPrompt = activeQueuedPdfPasswordSelection
                    if (queuedPrompt != null) {
                        pdfPasswordPrompt.value = null
                        activeQueuedPdfPasswordSelection = null
                        retryQueuedPdfWithPassword(queuedPrompt, password)
                    } else {
                        pdfPasswordPrompt.value = null
                        ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_password_protected_pdf_was_skipped))
                    }
                },
                onCancelPdfPassword = {
                    val queuedPrompt = activeQueuedPdfPasswordSelection
                    if (queuedPrompt != null) {
                        pdfPasswordPrompt.value = null
                        activeQueuedPdfPasswordSelection = null
                        queuedFiles.removeAll { it.id == queuedPrompt.fileId }
                        ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_password_protected_pdf_was_skipped))
                        processNextQueuedPdfSelection()
                    } else {
                        pdfPasswordPrompt.value = null
                        ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_password_protected_pdf_was_skipped))
                    }
                },
                onSubmitPdfOutputPassword = { password ->
                    val queuedEncryptIds = pendingPdfOutputPasswordQueuedFileIds
                    if (queuedEncryptIds.isNotEmpty()) {
                        pendingPdfOutputPasswordQueuedFileIds = emptyList()
                        pdfOutputPasswordPrompt.value = null
                        if (password.isBlank()) {
                            ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_pdf_password_was_empty))
                        } else {
                            updateQueuedFilesById(queuedEncryptIds.toSet()) { file ->
                                file.copy(
                                    pdfSecurityOptions = PdfSecurityOptions(
                                        mode = PdfSecurityMode.Encrypt,
                                        outputPassword = password
                                    )
                                )
                            }
                            requestNotificationPermissionThenStart()
                        }
                    }
                },
                onCancelPdfOutputPassword = {
                    if (pendingPdfOutputPasswordQueuedFileIds.isNotEmpty()) {
                        pendingPdfOutputPasswordQueuedFileIds = emptyList()
                        pdfOutputPasswordPrompt.value = null
                        ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_pdf_encryption_was_skipped))
                    } else {
                        pdfOutputPasswordPrompt.value = null
                        ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_pdf_encryption_was_skipped))
                    }
                },
                onStartConversion = {
                    requestNotificationPermissionThenStart()
                },
                onCancelConversion = {
                    ConversionService.cancel(this)
                }
            )
        }
        handleExternalIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleExternalIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        AppLanguages.configurationChanged()
        validateCustomOutputLocation()
    }

    private fun validateCustomOutputLocation() {
        val current = outputDirectory.value ?: return
        if (!AppPreferences.isOutputDirectoryAccessible(this, current.uri)) {
            outputDirectory.value = null
            outputLocationMode.value = OutputLocationMode.Default
            AppPreferences.clearOutputDirectory(this)
            AppPreferences.setUsesCustomOutput(this, false)
            ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_custom_output_folder_no_longer_exists_reset_to_default_directory))
        }
    }

    private fun refreshEsrganModelState() {
        for (spec in EsrganModelManager.ALL_MODELS) {
            esrganModelStates[spec.id] = if (EsrganModelManager.isDownloaded(this, spec)) {
                EsrganModelUiState.Downloaded
            } else {
                EsrganModelUiState.NotDownloaded
            }
        }
    }

    private fun downloadEsrganModel(spec: EsrganModelSpec = EsrganModelManager.MODEL_X4PLUS) {
        esrganDownloadJobs[spec.id]?.cancel()
        esrganDownloadJobs[spec.id] = lifecycleScope.launch {
            esrganModelStates[spec.id] = EsrganModelUiState.Downloading(0f)
            try {
                EsrganModelManager.download(this@MainActivity, spec) { progress ->
                    esrganModelStates[spec.id] = EsrganModelUiState.Downloading(progress)
                }
                esrganModelStates[spec.id] = EsrganModelUiState.Downloaded
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                refreshEsrganModelState()
                throw cancelled
            } catch (throwable: Throwable) {
                esrganModelStates[spec.id] = EsrganModelUiState.Failed(
                    throwable.localizedFailure(R.string.ui_download_failed)
                )
            }
        }
    }

    private fun cancelEsrganModelDownload(spec: EsrganModelSpec = EsrganModelManager.MODEL_X4PLUS) {
        esrganDownloadJobs[spec.id]?.cancel()
        esrganDownloadJobs.remove(spec.id)
        refreshEsrganModelState()
    }

    private fun refreshRifeModelState() {
        for (spec in RifeModelManager.ALL_MODELS) {
            rifeModelStates[spec.id] = if (RifeModelManager.isDownloaded(this, spec)) {
                RifeModelUiState.Downloaded
            } else {
                RifeModelUiState.NotDownloaded
            }
        }
    }

    private fun downloadRifeModel(spec: RifeModelSpec = RifeModelManager.MODEL_RIFE) {
        rifeDownloadJobs[spec.id]?.cancel()
        rifeDownloadJobs[spec.id] = lifecycleScope.launch {
            rifeModelStates[spec.id] = RifeModelUiState.Downloading(0f)
            try {
                RifeModelManager.download(this@MainActivity, spec) { progress ->
                    rifeModelStates[spec.id] = RifeModelUiState.Downloading(progress)
                }
                rifeModelStates[spec.id] = RifeModelUiState.Downloaded
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                refreshRifeModelState()
                throw cancelled
            } catch (throwable: Throwable) {
                rifeModelStates[spec.id] = RifeModelUiState.Failed(
                    throwable.localizedFailure(R.string.ui_download_failed)
                )
            }
        }
    }

    private fun cancelRifeModelDownload(spec: RifeModelSpec = RifeModelManager.MODEL_RIFE) {
        rifeDownloadJobs[spec.id]?.cancel()
        rifeDownloadJobs.remove(spec.id)
        refreshRifeModelState()
    }

    private fun refreshOfficeFontState() {
        for (spec in OfficeFontManager.ALL_FONTS) {
            officeFontStates[spec.id] = if (OfficeFontManager.isDownloaded(this, spec)) {
                OfficeFontUiState.Downloaded
            } else {
                OfficeFontUiState.NotDownloaded
            }
        }
    }

    private fun downloadOfficeFont(spec: OfficeFontSpec) {
        officeFontDownloadJobs[spec.id]?.cancel()
        officeFontDownloadJobs[spec.id] = lifecycleScope.launch {
            officeFontStates[spec.id] = OfficeFontUiState.Downloading(0f)
            try {
                OfficeFontManager.download(this@MainActivity, spec) { progress ->
                    officeFontStates[spec.id] = OfficeFontUiState.Downloading(progress)
                }
                officeFontStates[spec.id] = OfficeFontUiState.Downloaded
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                refreshOfficeFontState()
                throw cancelled
            } catch (throwable: Throwable) {
                officeFontStates[spec.id] = OfficeFontUiState.Failed(
                    throwable.localizedFailure(R.string.ui_download_failed)
                )
            }
        }
    }

    private fun cancelOfficeFontDownload(spec: OfficeFontSpec) {
        officeFontDownloadJobs[spec.id]?.cancel()
        officeFontDownloadJobs.remove(spec.id)
        refreshOfficeFontState()
    }

    private fun deleteOfficeFont(spec: OfficeFontSpec) {
        officeFontDownloadJobs[spec.id]?.cancel()
        officeFontDownloadJobs.remove(spec.id)
        OfficeFontManager.deleteFont(this, spec)
        refreshOfficeFontState()
    }

    private fun requestNotificationPermissionThenStart() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        requestLegacyWritePermissionThenStart()
    }

    private fun requestLegacyWritePermissionThenStart() {
        if (
            needsLegacyWritePermission() &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            requestLegacyWritePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        startConversion()
    }

    private fun startConversion() {
        if (queuedFiles.isEmpty()) return

        val outputDestination = when (outputLocationMode.value) {
            OutputLocationMode.Default -> OutputDestination.DefaultPublicDirectory
            OutputLocationMode.Custom -> {
                val outputUri = outputDirectory.value?.uri
                if (outputUri == null || !AppPreferences.isOutputDirectoryAccessible(this, outputUri)) {
                    outputDirectory.value = null
                    outputLocationMode.value = OutputLocationMode.Default
                    AppPreferences.clearOutputDirectory(this)
                    AppPreferences.setUsesCustomOutput(this, false)
                    ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_custom_output_folder_no_longer_exists_reset_to_default_directory))
                    return
                }
                OutputDestination.CustomDirectory(outputUri)
            }
        }

        if (needsLegacyWritePermission()) {
            ConversionTaskStore.showMessage(localizedText(R.string.ui_storage_permission_required))
            return
        }

        if (queuedFiles.any { !it.hasConnectedNativeTarget() }) {
            ConversionTaskStore.showMessage(localizedText(R.string.ui_failed))
            return
        }

        firstQueuedMediaValidationMessage()?.let { message ->
            ConversionTaskStore.showMessage(message)
            return
        }

        if (outputLocationMode.value == OutputLocationMode.Custom && outputDirectory.value == null) {
            ConversionTaskStore.showMessage(localizedText(R.string.ui_choose_folder_before_conversion))
            return
        }

        if (enqueueQueuedPdfPasswordProbesIfNeeded()) {
            processNextQueuedPdfSelection()
            return
        }

        firstQueuedPdfSplitValidationMessage()?.let { message ->
            ConversionTaskStore.showMessage(message)
            return
        }

        val encryptFilesNeedingPassword = queuedFiles.filter {
            it.pdfSecurityOptions.mode == PdfSecurityMode.Encrypt &&
                it.pdfSecurityOptions.outputPassword.isNullOrBlank()
        }
        if (encryptFilesNeedingPassword.isNotEmpty()) {
            pendingPdfOutputPasswordQueuedFileIds = encryptFilesNeedingPassword.map { it.id }
            pdfOutputPasswordPrompt.value = PdfOutputPasswordPrompt(fileCount = encryptFilesNeedingPassword.size)
            return
        }

        ConversionTaskStore.prepareRun(
            buildConversionInputs(outputDestination)
        )
        ConversionService.start(this)
        clearQueuedPdfPasswords()
    }

    private fun enqueueQueuedPdfPasswordProbesIfNeeded(): Boolean {
        if (
            pdfProbeRunning ||
            pdfPasswordPrompt.value != null ||
            pendingQueuedPdfSelections.isNotEmpty()
        ) {
            return true
        }
        val selections = queuedFiles
            .filter { it.needsQueuedPdfPasswordProbe() }
            .map { PendingQueuedPdfSelection(fileId = it.id, generation = pdfSelectionGeneration) }
        if (selections.isEmpty()) return false
        pendingQueuedPdfSelections.addAll(selections)
        return true
    }

    private fun processNextQueuedPdfSelection() {
        if (pdfProbeRunning || pdfPasswordPrompt.value != null) return
        val selection = pendingQueuedPdfSelections.poll() ?: run {
            requestNotificationPermissionThenStart()
            return
        }
        if (selection.generation != pdfSelectionGeneration) {
            processNextQueuedPdfSelection()
            return
        }
        val file = queuedFiles.firstOrNull { it.id == selection.fileId } ?: run {
            processNextQueuedPdfSelection()
            return
        }
        pdfProbeRunning = true
        Thread {
            val result = probeQueuedPdf(file, password = null)
            runOnUiThread {
                pdfProbeRunning = false
                if (selection.generation != pdfSelectionGeneration) {
                    processNextQueuedPdfSelection()
                    return@runOnUiThread
                }
                when (result) {
                    is PdfProbeResult.Opened -> {
                        markQueuedPdfPassword(file.id, null, result.pageCount)
                        processNextQueuedPdfSelection()
                    }
                    PdfProbeResult.PasswordRequired -> {
                        activeQueuedPdfPasswordSelection = selection
                        pdfPasswordPrompt.value = PdfPasswordPrompt(file.displayName)
                    }
                    is PdfProbeResult.Failed -> {
                        ConversionTaskStore.showMessage(result.message)
                        queuedFiles.removeAll { it.id == file.id }
                        processNextQueuedPdfSelection()
                    }
                }
            }
        }.start()
    }

    private fun retryQueuedPdfWithPassword(selection: PendingQueuedPdfSelection, password: String) {
        if (password.isBlank()) {
            ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_pdf_password_was_empty))
            queuedFiles.removeAll { it.id == selection.fileId }
            processNextQueuedPdfSelection()
            return
        }
        val file = queuedFiles.firstOrNull { it.id == selection.fileId } ?: run {
            processNextQueuedPdfSelection()
            return
        }
        pdfProbeRunning = true
        Thread {
            val result = probeQueuedPdf(file, password)
            runOnUiThread {
                pdfProbeRunning = false
                if (selection.generation != pdfSelectionGeneration) {
                    processNextQueuedPdfSelection()
                    return@runOnUiThread
                }
                when (result) {
                    is PdfProbeResult.Opened -> markQueuedPdfPassword(file.id, password, result.pageCount)
                    PdfProbeResult.PasswordRequired -> {
                        ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_pdf_password_was_incorrect_or_unsupported))
                        queuedFiles.removeAll { it.id == file.id }
                    }
                    is PdfProbeResult.Failed -> {
                        ConversionTaskStore.showMessage(result.message)
                        queuedFiles.removeAll { it.id == file.id }
                    }
                }
                processNextQueuedPdfSelection()
            }
        }.start()
    }

    private fun probeQueuedPdf(file: QueuedFile, password: String?): PdfProbeResult {
        val selection = PendingPdfSelection(
            request = file.toPendingSelection(),
            document = file.toSelectedDocument(),
            generation = pdfSelectionGeneration
        )
        return probePdf(selection, password)
    }

    private fun markQueuedPdfPassword(
        fileId: String,
        password: String?,
        probedPageCount: Int? = null
    ) {
        val index = queuedFiles.indexOfFirst { it.id == fileId }
        if (index >= 0) {
            val current = queuedFiles[index]
            val hadKnownPageCount = current.inputInfo?.pageCount != null
            val effectivePageCount = current.inputInfo?.pageCount ?: probedPageCount?.takeIf { it > 0 }
            val updatedInfo = if (probedPageCount != null && probedPageCount > 0 && !hadKnownPageCount) {
                (current.inputInfo ?: FileBasicInfo(sizeBytes = current.sizeBytes)).copy(pageCount = probedPageCount)
            } else {
                current.inputInfo
            }
            val currentSplit = current.pdfOptions.splitOptions
            val isUnconfiguredCustom = currentSplit.mode == PdfSplitMode.Custom &&
                currentSplit.startPage == null &&
                currentSplit.endPage == null &&
                currentSplit.splitAfterPages.isEmpty()
            val updatedPdfOptions = if (
                !hadKnownPageCount &&
                effectivePageCount != null &&
                effectivePageCount >= 2 &&
                TargetId.fromKey(current.targetFormat) == TargetId.PdfSplit &&
                isUnconfiguredCustom
            ) {
                val suggestedCut = PdfSplitValidator.nextSuggestedSplitPage(currentSplit, effectivePageCount)
                if (suggestedCut != null) {
                    current.pdfOptions.copy(splitOptions = currentSplit.copy(splitAfterPages = listOf(suggestedCut)))
                } else {
                    current.pdfOptions
                }
            } else {
                current.pdfOptions
            }
            queuedFiles[index] = current.copy(
                pdfPasswords = listOf(password),
                inputInfo = updatedInfo,
                pdfOptions = updatedPdfOptions
            )
        }
    }

    private fun updateQueuedFile(nextFile: QueuedFile) {
        updateQueuedFiles(listOf(nextFile))
    }

    private fun updateQueuedFiles(nextFiles: List<QueuedFile>) {
        nextFiles.forEach { next ->
            val index = queuedFiles.indexOfFirst { it.id == next.id }
            if (index < 0) return@forEach
            val previous = queuedFiles[index]
            if (previous.sourceCategory == FileCategory.Video || previous.sourceCategory == FileCategory.Audio) {
                val before = previous.customDraft?.takeIf { it.modified }
                val after = next.customDraft?.takeIf { it.modified }
                if (previous.targetFormat != next.targetFormat || previous.category != next.category ||
                    previous.videoOptions != next.videoOptions || previous.audioOptions != next.audioOptions ||
                    previous.parameterFiles != next.parameterFiles || before?.text != after?.text ||
                    before?.parameters?.outputs != after?.parameters?.outputs
                ) {
                    ConversionTaskStore.discardPreviousResult(next.id)
                }
            }
            queuedFiles[index] = next
        }
        sanitizePdfMergeGroups()
    }

    private fun firstQueuedMediaValidationMessage(): LocalizedText? {
        return queuedFiles.firstNotNullOfOrNull { file ->
            file.customDraft?.error?.let { issue ->
                return@firstNotNullOfOrNull localizedText(R.string.format_label_value, file.displayName, issue.messageText())
            }
            if (file.customDraft?.modified == true) {
                val missing = file.customDraft?.parameters?.extraInputs?.firstOrNull { it !in file.parameterFiles }
                return@firstNotNullOfOrNull missing?.let { localizedText(R.string.params_pick_extra, it) }
            }
            trimValidationMessageFor(file.trimRangeForCurrentTarget(), file.inputInfo?.durationMs)
        }
    }

    private fun firstQueuedPdfSplitValidationMessage(): LocalizedText? {
        return queuedFiles.firstNotNullOfOrNull { file ->
            if (file.category != FileCategory.Pdf || TargetId.fromKey(file.targetFormat) != TargetId.PdfSplit) {
                return@firstNotNullOfOrNull null
            }
            val error = PdfSplitValidator.validatePdfSplit(
                options = file.pdfOptions.splitOptions,
                totalPages = file.inputInfo?.pageCount,
                strictPageCountRequired = false
            ) ?: return@firstNotNullOfOrNull null
            when (error) {
                PdfSplitValidationError.SinglePagePdf ->
                    localizedText(R.string.message_pdf_split_requires_multiple_pages)
                PdfSplitValidationError.InvalidStartPage,
                PdfSplitValidationError.InvalidEndPage,
                PdfSplitValidationError.EndBeforeStart,
                PdfSplitValidationError.StartExceedsPageCount,
                PdfSplitValidationError.EndExceedsPageCount ->
                    localizedText(R.string.message_pdf_split_invalid_page_range)
                PdfSplitValidationError.SplitPointsOrder,
                PdfSplitValidationError.SplitPointsOutOfRange ->
                    localizedText(R.string.message_pdf_split_invalid_cut_points)
                PdfSplitValidationError.NoSplitOrTrimConfigured ->
                    localizedText(R.string.message_pdf_split_add_cut_or_range)
            }
        }
    }

    private fun trimValidationMessageFor(
        trimRange: MediaTrimRange,
        durationMs: Long?
    ): LocalizedText? {
        if (!trimRange.isEnabled) return null
        val startSeconds = trimRange.startSeconds ?: 0.0
        val endSeconds = trimRange.endSeconds
        if (startSeconds < 0.0) return localizedText(R.string.text_task_message_trim_start_must_be_zero_or_greater)
        val startMs = trimSecondsToMs(startSeconds) ?: return localizedText(R.string.ui_trim_range_too_large)
        if (endSeconds != null) {
            val endMs = trimSecondsToMs(endSeconds) ?: return localizedText(R.string.ui_trim_range_too_large)
            if (endMs <= startMs) return localizedText(R.string.ui_trim_end_after_start)
            if (durationMs != null && endMs > durationMs) {
                return localizedText(R.string.ui_trim_end_within_duration)
            }
        }
        if (durationMs != null && startMs >= durationMs) {
            return localizedText(R.string.ui_trim_start_before_duration)
        }
        if (trimRange.splitPoints.isNotEmpty()) {
            var lastSeconds = startSeconds
            val maxLimitSeconds = endSeconds ?: durationMs?.let { it.toDouble() / 1_000.0 }
            for (splitPoint in trimRange.splitPoints) {
                if (!splitPoint.isFinite() || splitPoint < 0.0) return localizedText(R.string.message_invalid_split_point)
                if (splitPoint <= lastSeconds) {
                    return localizedText(R.string.message_split_points_must_be_in_strictly_increasing_order_after_start)
                }
                if (maxLimitSeconds != null && splitPoint >= maxLimitSeconds) {
                    return localizedText(R.string.message_split_points_must_be_before_end_or_media_duration)
                }
                lastSeconds = splitPoint
            }
        }
        return null
    }

    private fun trimSecondsToMs(seconds: Double): Long? {
        if (!seconds.isFinite() || seconds < 0.0) return null
        return runCatching { Math.round(seconds * 1_000.0) }.getOrNull()
    }

    private fun removeQueuedFile(fileId: String) {
        ConversionTaskStore.discardPreviousResult(fileId)
        queuedFiles.removeAll { it.id == fileId }
        sanitizePdfMergeGroups()
        sanitizeVideoMergeGroups()
    }

    private fun createPdfMergeGroup(type: PdfMergeType) {
        val memberIds = mergeablePdfFiles(type)
            .map { it.id }
        if (memberIds.size < 2) {
            ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_select_at_least_two_files_to_merge))
            return
        }
        pdfMergeGroups.add(
            PdfMergeGroup(
                id = UUID.randomUUID().toString(),
                type = type,
                memberFileIds = memberIds
            )
        )
    }

    private fun updatePdfMergeGroup(group: PdfMergeGroup) {
        val index = pdfMergeGroups.indexOfFirst { it.id == group.id }
        if (index >= 0) {
            pdfMergeGroups[index] = group.copy(
                memberFileIds = group.memberFileIds.orderedByQueue()
            )
            sanitizePdfMergeGroups()
        }
    }

    private fun addFileToPdfMergeGroup(groupId: String, fileId: String) {
        val index = pdfMergeGroups.indexOfFirst { it.id == groupId }
        if (index < 0) return
        val group = pdfMergeGroups[index]
        val file = queuedFiles.firstOrNull { it.id == fileId } ?: return
        if (!file.isMergeableFor(group.type) || fileId in groupedPdfMergeFileIds()) return
        pdfMergeGroups[index] = group.copy(
            memberFileIds = (group.memberFileIds + fileId).distinct().orderedByQueue()
        )
        sanitizePdfMergeGroups()
    }

    private fun removeFileFromPdfMergeGroup(groupId: String, fileId: String) {
        val index = pdfMergeGroups.indexOfFirst { it.id == groupId }
        if (index < 0) return
        val group = pdfMergeGroups[index]
        val nextMemberIds = group.memberFileIds
            .filterNot { it == fileId }
            .orderedByQueue()
        if (nextMemberIds.size < 2) {
            pdfMergeGroups.removeAt(index)
        } else {
            pdfMergeGroups[index] = group.copy(memberFileIds = nextMemberIds)
        }
    }

    private fun sanitizePdfMergeGroups() {
        if (pdfMergeGroups.isEmpty()) return
        val sanitizedGroups = mutableListOf<PdfMergeGroup>()
        val usedIds = mutableSetOf<String>()
        pdfMergeGroups.forEach { group ->
            val memberIds = group.memberFileIds
                .orderedByQueue()
                .filter { fileId ->
                    fileId !in usedIds &&
                        queuedFiles.firstOrNull { it.id == fileId }?.isMergeableFor(group.type) == true
                }
            if (memberIds.size >= 2) {
                sanitizedGroups += group.copy(memberFileIds = memberIds)
                usedIds += memberIds
            }
        }
        pdfMergeGroups.clear()
        pdfMergeGroups.addAll(sanitizedGroups)
    }

    private fun mergeablePdfFiles(type: PdfMergeType): List<QueuedFile> {
        val groupedIds = groupedPdfMergeFileIds()
        return queuedFiles.filter { file ->
            file.id !in groupedIds && file.isMergeableFor(type)
        }
    }

    private fun groupedPdfMergeFileIds(): Set<String> {
        return pdfMergeGroups.flatMap { it.memberFileIds }.toSet()
    }

    private fun createVideoMergeGroup() {
        val memberIds = mergeableVideoFiles().map { it.id }
        if (memberIds.size < 2) {
            ConversionTaskStore.showMessage(localizedText(R.string.message_select_at_least_two_videos_to_merge))
            return
        }
        videoMergeGroups.add(
            VideoMergeGroup(
                id = UUID.randomUUID().toString(),
                memberFileIds = memberIds,
                targetFormat = "MP4"
            )
        )
    }

    private fun updateVideoMergeGroup(group: VideoMergeGroup) {
        val index = videoMergeGroups.indexOfFirst { it.id == group.id }
        if (index >= 0) {
            videoMergeGroups[index] = group.copy(
                memberFileIds = group.memberFileIds.orderedByQueue()
            )
            sanitizeVideoMergeGroups()
        }
    }

    private fun addFileToVideoMergeGroup(groupId: String, fileId: String) {
        val index = videoMergeGroups.indexOfFirst { it.id == groupId }
        if (index < 0) return
        val group = videoMergeGroups[index]
        val file = queuedFiles.firstOrNull { it.id == fileId } ?: return
        if (file.category != FileCategory.Video || file.customDraft != null || fileId in groupedVideoMergeFileIds()) return
        videoMergeGroups[index] = group.copy(
            memberFileIds = (group.memberFileIds + fileId).distinct().orderedByQueue()
        )
        sanitizeVideoMergeGroups()
    }

    private fun removeFileFromVideoMergeGroup(groupId: String, fileId: String) {
        val index = videoMergeGroups.indexOfFirst { it.id == groupId }
        if (index < 0) return
        val group = videoMergeGroups[index]
        val nextMemberIds = group.memberFileIds
            .filterNot { it == fileId }
            .orderedByQueue()
        if (nextMemberIds.size < 2) {
            videoMergeGroups.removeAt(index)
        } else {
            videoMergeGroups[index] = group.copy(memberFileIds = nextMemberIds)
        }
    }

    private fun sanitizeVideoMergeGroups() {
        if (videoMergeGroups.isEmpty()) return
        val sanitizedGroups = mutableListOf<VideoMergeGroup>()
        val usedIds = mutableSetOf<String>()
        videoMergeGroups.forEach { group ->
            val memberIds = group.memberFileIds
                .orderedByQueue()
                .filter { fileId ->
                    fileId !in usedIds &&
                        queuedFiles.any { it.id == fileId && it.category == FileCategory.Video && it.customDraft == null }
                }
            if (memberIds.size >= 2) {
                sanitizedGroups += group.copy(memberFileIds = memberIds)
                usedIds += memberIds
            }
        }
        videoMergeGroups.clear()
        videoMergeGroups.addAll(sanitizedGroups)
    }

    private fun mergeableVideoFiles(): List<QueuedFile> {
        val groupedIds = groupedVideoMergeFileIds()
        return queuedFiles.filter { file ->
            file.id !in groupedIds && file.category == FileCategory.Video && file.customDraft == null
        }
    }

    private fun groupedVideoMergeFileIds(): Set<String> {
        return videoMergeGroups.flatMap { it.memberFileIds }.toSet()
    }

    private fun List<String>.orderedByQueue(): List<String> {
        val ids = toSet()
        return queuedFiles.map { it.id }.filter { it in ids }
    }

    private fun buildConversionInputs(outputDestination: OutputDestination): List<ConversionTaskInput> {
        // Snapshot the choice once. Each job reads metadata from its own source.
        val preserveMetadata = AppPreferences.preserveMetadata(this)
        sanitizePdfMergeGroups()
        sanitizeVideoMergeGroups()
        val activePdfGroups = pdfMergeGroups
            .mapNotNull { group ->
                val members = group.memberFileIds.mapNotNull { fileId ->
                    queuedFiles.firstOrNull { it.id == fileId }
                }
                if (members.size >= 2) group to members else null
            }
        val activeVideoGroups = videoMergeGroups
            .mapNotNull { group ->
                val members = group.memberFileIds.mapNotNull { fileId ->
                    queuedFiles.firstOrNull { it.id == fileId }
                }
                if (members.size >= 2) group to members else null
            }
        val groupedPdfIds = activePdfGroups.flatMap { it.second.map { file -> file.id } }.toSet()
        val groupedVideoIds = activeVideoGroups.flatMap { it.second.map { file -> file.id } }.toSet()
        val allGroupedIds = groupedPdfIds + groupedVideoIds

        val pdfGroupByFirstMemberId = activePdfGroups.associateBy { (_, members) -> members.first().id }
        val videoGroupByFirstMemberId = activeVideoGroups.associateBy { (_, members) -> members.first().id }
        return buildList {
            queuedFiles.forEach { file ->
                val pdfGroup = pdfGroupByFirstMemberId[file.id]
                if (pdfGroup != null) {
                    add(pdfGroup.first.toConversionTaskInput(pdfGroup.second, outputDestination))
                }
                val videoGroup = videoGroupByFirstMemberId[file.id]
                if (videoGroup != null) {
                    add(videoGroup.first.toConversionTaskInput(videoGroup.second, outputDestination, preserveMetadata))
                }
                if (file.id !in allGroupedIds) {
                    add(file.toConversionTaskInput(outputDestination, preserveMetadata))
                }
            }
        }
    }

    private fun handleExternalIntent(intent: Intent?) {
        if (intent == null || intent.action !in EXTERNAL_IMPORT_ACTIONS) return
        val externalUris = externalUrisFromIntent(intent)
        if (externalUris.isEmpty()) return

        val generation = ++externalImportGeneration
        setIntent(Intent(Intent.ACTION_MAIN))

        lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) {
                buildExternalImportDocuments(externalUris)
            }
            if (generation != externalImportGeneration) return@launch
            if (items.isEmpty()) {
                ConversionTaskStore.showMessage(localizedText(R.string.message_no_shared_files_were_found))
                return@launch
            }
            enqueuePreparedDocuments(items)
        }
    }

    private fun requestAlbumPermissionThenPick(kind: AlbumPickKind) {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            when (kind) {
                AlbumPickKind.Images -> Manifest.permission.READ_MEDIA_IMAGES
                AlbumPickKind.Videos -> Manifest.permission.READ_MEDIA_VIDEO
            }
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            openGalleryPicker(kind)
        } else {
            pendingAlbumPickKind = kind
            requestAlbumMediaReadPermission.launch(permission)
        }
    }

    private fun launchFileImportPicker() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = MIME_TYPE_ANY
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            openImportFiles.launch(intent)
        } catch (_: ActivityNotFoundException) {
            openDocuments.launch(arrayOf(MIME_TYPE_ANY))
        }
    }

    private fun openGalleryPicker(kind: AlbumPickKind) {
        val mediaUri = when (kind) {
            AlbumPickKind.Images -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            AlbumPickKind.Videos -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val mediaType = when (kind) {
            AlbumPickKind.Images -> "image/*"
            AlbumPickKind.Videos -> "video/*"
        }
        val intent = Intent(Intent.ACTION_PICK, mediaUri).apply {
            type = mediaType
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            openImportAlbum.launch(intent)
        } catch (_: ActivityNotFoundException) {
            ConversionTaskStore.showMessage(localizedText(R.string.text_task_message_no_gallery_app_found))
        }
    }

    private fun galleryUrisFromIntent(intent: Intent?): List<Uri> {
        val results = linkedMapOf<String, Uri>()

        fun addUri(uri: Uri?) {
            if (uri != null) {
                results.putIfAbsent(uri.toString(), uri)
            }
        }

        addUri(intent?.data)
        intent?.clipData?.let { clipData ->
            for (index in 0 until clipData.itemCount) {
                addUri(clipData.getItemAt(index).uri)
            }
        }
        return results.values.toList()
    }

    private fun enqueueSelectedDocumentsFromUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        lifecycleScope.launch {
            val documents = withContext(Dispatchers.IO) {
                selectedDocumentsFromUris(uris)
            }
            enqueueUnifiedDocuments(documents)
        }
    }

    private fun selectedDocumentsFromUris(uris: List<Uri>): List<SelectedDocument> {
        return uris.map { uri ->
            persistInputFilePermission(uri)
            val metadata = queryOpenableMetadata(uri)
            val mimeType = contentResolver.getType(uri)
            SelectedDocument(
                uri = uri,
                displayName = metadata.displayName,
                sizeBytes = metadata.sizeBytes,
                mimeType = mimeType,
                inputInfo = FileBasicInfoReader.read(
                    context = this,
                    uri = uri,
                    displayName = metadata.displayName,
                    mimeType = mimeType,
                    fallbackSizeBytes = metadata.sizeBytes
                )
            )
        }
    }

    private fun enqueueUnifiedDocuments(documents: List<SelectedDocument>) {
        if (documents.isEmpty()) return
        val prepared = documents.map { document ->
            val extension = extensionFor(document.displayName)
            PreparedExternalImportDocument(
                document = document,
                extension = extension,
                detectedCategory = detectExternalImportCategory(document.mimeType, extension)
            )
        }
        enqueuePreparedDocuments(prepared)
    }

    private fun enqueuePreparedDocuments(prepared: List<PreparedExternalImportDocument>) {
        val pdfCount = prepared.count { it.detectedCategory == FileCategory.Pdf }
        val nextFiles = prepared.mapNotNull { candidate ->
            val category = candidate.detectedCategory ?: return@mapNotNull null
            val targets = externalTargetsFor(category, pdfCount, candidate.extension)
            if (targets.isEmpty()) return@mapNotNull null
            val defaultTarget = defaultExternalTargetFor(
                category = category,
                extension = candidate.extension,
                targets = targets
            ) ?: return@mapNotNull null
            candidate.document.toQueuedFile(
                request = PendingSelection(
                    category = defaultTarget.category,
                    targetFormat = defaultTarget.targetFormat
                ),
                sourceCategory = category,
                targetOptions = targets
            )
        }
        if (nextFiles.isNotEmpty()) {
            queuedFiles.addAll(nextFiles)
        }
        val skippedCount = prepared.size - nextFiles.size
        when {
            nextFiles.isEmpty() && prepared.isNotEmpty() ->
                ConversionTaskStore.showMessage(localizedText(R.string.message_no_supported_files_were_added))
            skippedCount > 0 ->
                ConversionTaskStore.showMessage(LocalizedText.Quantity(R.plurals.count_unsupported_files_skipped, skippedCount, listOf(skippedCount)))
        }
    }

    private fun updateQueuedFilesById(
        ids: Set<String>,
        transform: (QueuedFile) -> QueuedFile
    ) {
        queuedFiles.indices.forEach { index ->
            val file = queuedFiles[index]
            if (file.id in ids) {
                queuedFiles[index] = transform(file)
            }
        }
        sanitizePdfMergeGroups()
    }

    private fun externalUrisFromIntent(intent: Intent): List<ExternalImportUri> {
        val results = linkedMapOf<String, ExternalImportUri>()

        fun addUri(uri: Uri?, typeHint: String?) {
            if (uri == null) return
            results.putIfAbsent(uri.toString(), ExternalImportUri(uri, typeHint))
        }

        when (intent.action) {
            Intent.ACTION_VIEW -> addUri(intent.data, intent.type)
            Intent.ACTION_SEND -> addUri(intent.streamUri(), intent.type)
            Intent.ACTION_SEND_MULTIPLE -> {
                intent.streamUris().forEach { uri -> addUri(uri, intent.type) }
            }
        }
        intent.clipData?.let { clipData ->
            for (index in 0 until clipData.itemCount) {
                addUri(clipData.getItemAt(index).uri, intent.type)
            }
        }

        return results.values.toList()
    }

    private fun buildExternalImportDocuments(
        externalUris: List<ExternalImportUri>
    ): List<PreparedExternalImportDocument> {
        return externalUris.map { externalUri ->
            persistInputFilePermission(externalUri.uri)
            val document = selectedDocumentForExternalUri(externalUri)
            val extension = extensionFor(document.displayName)
            val category = detectExternalImportCategory(document.mimeType, extension)
            PreparedExternalImportDocument(
                document = document,
                extension = extension,
                detectedCategory = category
            )
        }
    }

    private fun selectedDocumentForExternalUri(externalUri: ExternalImportUri): SelectedDocument {
        val metadata = queryOpenableMetadata(externalUri.uri)
        val mimeType = externalMimeTypeFor(externalUri)
        return SelectedDocument(
            uri = externalUri.uri,
            displayName = metadata.displayName,
            sizeBytes = metadata.sizeBytes,
            mimeType = mimeType,
            inputInfo = FileBasicInfoReader.read(
                context = this,
                uri = externalUri.uri,
                displayName = metadata.displayName,
                mimeType = mimeType,
                fallbackSizeBytes = metadata.sizeBytes
            )
        )
    }

    private fun externalMimeTypeFor(externalUri: ExternalImportUri): String? {
        val resolverMimeType = runCatching {
            contentResolver.getType(externalUri.uri)
        }.getOrNull()
        return listOf(resolverMimeType, externalUri.typeHint)
            .firstOrNull { type ->
                !type.isNullOrBlank() && type != MIME_TYPE_ANY
            }
    }

    private fun detectExternalImportCategory(
        mimeType: String?,
        extension: String
    ): FileCategory? {
        val normalizedMimeType = mimeType.orEmpty().lowercase(Locale.US)
        return when {
            normalizedMimeType.startsWith("video/") ||
                extension in VIDEO_INPUT_EXTENSIONS -> FileCategory.Video
            normalizedMimeType.startsWith("audio/") ||
                extension in AUDIO_INPUT_EXTENSIONS -> FileCategory.Audio
            normalizedMimeType == MIME_TYPE_PDF ||
                normalizedMimeType == "application/x-pdf" ||
                normalizedMimeType.endsWith("/pdf") ||
                extension.equals("pdf", ignoreCase = true) -> FileCategory.Pdf
            normalizedMimeType in OFFICE_MIME_TYPES ||
                extension in OFFICE_INPUT_EXTENSIONS -> FileCategory.Document
            normalizedMimeType in MARKDOWN_MIME_TYPES ||
                extension in MARKDOWN_INPUT_EXTENSIONS -> FileCategory.Markdown
            normalizedMimeType in FONT_MIME_TYPES ||
                extension in FONT_INPUT_EXTENSIONS -> FileCategory.Font
            normalizedMimeType in SUBTITLE_MIME_TYPES ||
                extension in SUBTITLE_INPUT_EXTENSIONS -> FileCategory.Subtitle
            normalizedMimeType in IMAGE_MIME_TYPES ||
                extension in IMAGE_INPUT_EXTENSIONS -> FileCategory.Image
            else -> null
        }
    }

    private fun externalTargetsFor(
        category: FileCategory?,
        pdfCount: Int,
        extension: String = ""
    ): List<ExternalImportTarget> {
        return when (category) {
            FileCategory.Video -> FileCategory.Video.formats.map {
                ExternalImportTarget(FileCategory.Video, it)
            } + FileCategory.Audio.formats.map {
                ExternalImportTarget(FileCategory.Audio, it)
            }
            FileCategory.Audio -> FileCategory.Audio.formats.map {
                ExternalImportTarget(FileCategory.Audio, it)
            }
            FileCategory.Image -> FileCategory.Image.formats.map {
                ExternalImportTarget(FileCategory.Image, it)
            }
            FileCategory.Pdf -> FileCategory.Pdf.formats
                .filter { pdfCount > 1 || it.id != TargetId.Pdf }
                .map { ExternalImportTarget(FileCategory.Pdf, it) }
            FileCategory.Document -> FileCategory.Document.formats.map {
                ExternalImportTarget(FileCategory.Document, it)
            }
            FileCategory.Markdown -> FileCategory.Markdown.formats.map {
                ExternalImportTarget(FileCategory.Markdown, it)
            }
            FileCategory.Font -> FileCategory.Font.formats.map {
                ExternalImportTarget(FileCategory.Font, it)
            }
            FileCategory.Subtitle -> FileCategory.Subtitle.formats
                .filter { !it.extension.equals(extension, ignoreCase = true) }
                .map { ExternalImportTarget(FileCategory.Subtitle, it) }
            null -> emptyList()
        }
    }

    private fun defaultExternalTargetFor(
        category: FileCategory?,
        extension: String,
        targets: List<ExternalImportTarget>
    ): ExternalImportTarget? {
        val preferredLabel = when (category) {
            FileCategory.Video -> "MP4"
            FileCategory.Audio -> "M4A (AAC)"
            FileCategory.Image -> if (extension in JPEG_INPUT_EXTENSIONS) "PNG" else "JPG"
            FileCategory.Pdf -> "PNG"
            FileCategory.Document -> "PDF"
            FileCategory.Markdown -> "PDF"
            FileCategory.Font -> if (extension == "woff" || extension == "woff2") "TTF/OTF" else "WOFF2"
            FileCategory.Subtitle -> "SRT"
            null -> null
        }
        return targets.firstOrNull { target ->
            target.targetFormat.key.equals(preferredLabel, ignoreCase = true) &&
                target.category == category
        } ?: targets.firstOrNull()
    }

    private fun needsLegacyWritePermission(): Boolean {
        return outputLocationMode.value == OutputLocationMode.Default &&
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                PackageManager.PERMISSION_GRANTED
    }

    private fun openMetadataPicker(kind: MetadataTargetKind) {
        pendingMetadataTargetKind = kind
        val mimeTypes = when (kind) {
            MetadataTargetKind.Image -> arrayOf(
                "image/jpeg",
                "image/jpg",
                "image/jfif",
                "image/png",
                "image/webp",
                "image/heic",
                "image/heif"
            )
            MetadataTargetKind.Video -> arrayOf("video/*")
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = if (kind == MetadataTargetKind.Image) "image/*" else "video/*"
            putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            if (kind == MetadataTargetKind.Image) {
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        openMetadataDocument.launch(intent)
    }

    private fun inspectMetadataSelection(
        uri: Uri,
        kind: MetadataTargetKind,
        canWrite: Boolean,
        message: MetadataStatusMessage? = null
    ) {
        metadataToolState.value = MetadataToolState.Loading
        lifecycleScope.launch {
            val nextState = withContext(Dispatchers.IO) {
                runCatching {
                    val metadata = queryOpenableMetadata(uri)
                    val mimeType = contentResolver.getType(uri)
                    MetadataToolState.Ready(
                        inspection = MetadataPrivacyManager.inspect(
                            context = this@MainActivity,
                            uri = uri,
                            displayName = metadata.displayName,
                            sizeBytes = metadata.sizeBytes,
                            mimeType = mimeType,
                            kind = kind,
                            canWrite = canWrite
                        ),
                        message = message
                    )
                }.getOrElse { throwable ->
                    MetadataToolState.Error(metadataStatusFor(throwable, MetadataMessageKey.CouldNotRead))
                }
            }
            metadataToolState.value = nextState
        }
    }

    private fun cleanSelectedMetadata(allowMediaWriteRequest: Boolean = true) {
        val ready = metadataToolState.value as? MetadataToolState.Ready ?: return
        val inspection = ready.inspection
        metadataToolState.value = ready.copy(busy = true, message = null)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    MetadataPrivacyManager.requireJpegWriteAccess(this@MainActivity, inspection)
                    MetadataPrivacyManager.cleanJpegInPlace(this@MainActivity, inspection)
                }
            }
            result.onSuccess { message ->
                inspectMetadataSelection(
                    uri = inspection.uri,
                    kind = inspection.kind,
                    canWrite = inspection.canWrite,
                    message = message
                )
            }.onFailure { throwable ->
                if (
                    allowMediaWriteRequest &&
                    requestMetadataMediaWritePermission(
                        throwable = throwable,
                        inspection = inspection,
                        operation = MetadataWriteOperation.Clean
                    )
                ) {
                    metadataToolState.value = ready.copy(busy = false, message = null)
                    return@onFailure
                }
                metadataToolState.value = ready.copy(
                    busy = false,
                    message = metadataStatusFor(throwable, MetadataMessageKey.CouldNotWrite)
                )
            }
        }
    }

    private fun restoreSelectedMetadata(
        backupId: String,
        allowMediaWriteRequest: Boolean = true
    ) {
        val ready = metadataToolState.value as? MetadataToolState.Ready ?: return
        val inspection = ready.inspection
        metadataToolState.value = ready.copy(busy = true, message = null)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    MetadataPrivacyManager.requireJpegWriteAccess(this@MainActivity, inspection)
                    MetadataPrivacyManager.restoreJpegMetadataInPlace(
                        context = this@MainActivity,
                        inspection = inspection,
                        backupId = backupId
                    )
                }
            }
            result.onSuccess { message ->
                inspectMetadataSelection(
                    uri = inspection.uri,
                    kind = inspection.kind,
                    canWrite = inspection.canWrite,
                    message = message
                )
            }.onFailure { throwable ->
                if (
                    allowMediaWriteRequest &&
                    requestMetadataMediaWritePermission(
                        throwable = throwable,
                        inspection = inspection,
                        operation = MetadataWriteOperation.Restore,
                        backupId = backupId
                    )
                ) {
                    metadataToolState.value = ready.copy(busy = false, message = null)
                    return@onFailure
                }
                metadataToolState.value = ready.copy(
                    busy = false,
                    message = metadataStatusFor(throwable, MetadataMessageKey.CouldNotWrite)
                )
            }
        }
    }

    private fun requestMetadataMediaWritePermission(
        throwable: Throwable,
        inspection: MetadataInspection,
        operation: MetadataWriteOperation,
        backupId: String? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        if (!MetadataPrivacyManager.isMediaWritePermissionFailure(throwable)) return false
        val writeUri = MetadataPrivacyManager.mediaStoreUriForWriteRequest(this, inspection) ?: return false
        val pendingIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            runCatching {
                MediaStore.createWriteRequest(contentResolver, listOf(writeUri))
            }.getOrElse { exception ->
                Log.w(TAG, "Could not create media write request for $writeUri", exception)
                return false
            }
        } else {
            MetadataPrivacyManager.recoverableSecurityExceptionFor(throwable)
                ?.userAction
                ?.actionIntent
                ?: run {
                    if (requestAndroid10MetadataReadPermission(inspection, operation, backupId)) {
                        return true
                    }
                    Log.w(TAG, "Media write failure was not recoverable on Android 10 for $writeUri", throwable)
                    return false
                }
        }
        pendingMetadataMediaWriteGrant = PendingMetadataMediaWriteGrant(
            uri = inspection.uri,
            operation = operation,
            backupId = backupId
        )
        requestMetadataMediaWrite.launch(
            IntentSenderRequest.Builder(pendingIntent.intentSender).build()
        )
        return true
    }

    private fun requestAndroid10MetadataReadPermission(
        inspection: MetadataInspection,
        operation: MetadataWriteOperation,
        backupId: String?
    ): Boolean {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.Q) return false
        if (
            checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        pendingMetadataReadPermissionRetry = PendingMetadataMediaWriteGrant(
            uri = inspection.uri,
            operation = operation,
            backupId = backupId
        )
        requestMetadataMediaReadPermission.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
        return true
    }

    private fun persistMetadataFilePermission(
        uri: Uri,
        requestWrite: Boolean
    ): Boolean {
        val readFlag = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val writeFlag = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        return if (requestWrite) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, readFlag or writeFlag)
                true
            }.getOrElse {
                runCatching {
                    contentResolver.takePersistableUriPermission(uri, readFlag)
                }
                false
            }
        } else {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, readFlag)
            }
            false
        }
    }

    private fun metadataStatusFor(
        throwable: Throwable,
        fallback: MetadataMessageKey
    ): MetadataStatusMessage {
        return (throwable as? MetadataOperationException)?.status
            ?: MetadataStatusMessage(fallback)
    }

    private fun queryOpenableMetadata(uri: Uri): OpenableMetadata {
        var displayName: String? = null
        var sizeBytes: Long? = null

        contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    displayName = cursor.getString(nameIndex)
                }

                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    val rawSize = cursor.getLong(sizeIndex)
                    if (rawSize >= 0) sizeBytes = rawSize
                }
            }
        }

        val fallbackName = uri.path
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: uri.toString()

        return OpenableMetadata(
            displayName = displayName?.takeIf { it.isNotBlank() } ?: fallbackName,
            sizeBytes = sizeBytes
        )
    }

    private fun listFolderDocuments(treeUri: Uri): List<SelectedDocument> {
        val documents = mutableListOf<SelectedDocument>()
        val visitedDirectories = mutableSetOf<String>()
        val rootDocumentId = DocumentsContract.getTreeDocumentId(treeUri)
        val folderLabel = describeTreeUri(treeUri)

        fun collectChildren(parentDocumentId: String) {
            if (!visitedDirectories.add(parentDocumentId)) return

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                parentDocumentId
            )
            val children = mutableListOf<FolderChildDocument>()
            runCatching {
                contentResolver.query(
                    childrenUri,
                    arrayOf(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                        DocumentsContract.Document.COLUMN_MIME_TYPE,
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        DocumentsContract.Document.COLUMN_SIZE
                    ),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    val idIndex = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_DOCUMENT_ID
                    )
                    val mimeIndex = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_MIME_TYPE
                    )
                    val nameIndex = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_DISPLAY_NAME
                    )
                    val sizeIndex = cursor.getColumnIndex(
                        DocumentsContract.Document.COLUMN_SIZE
                    )
                    while (cursor.moveToNext()) {
                        val documentId = if (idIndex >= 0 && !cursor.isNull(idIndex)) {
                            cursor.getString(idIndex)
                        } else {
                            null
                        }
                        val mimeType = if (mimeIndex >= 0 && !cursor.isNull(mimeIndex)) {
                            cursor.getString(mimeIndex)
                        } else {
                            null
                        }
                        val displayName = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                            cursor.getString(nameIndex)
                        } else {
                            null
                        }
                        val sizeBytes = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            cursor.getLong(sizeIndex)
                        } else {
                            null
                        }
                        if (documentId != null) {
                            children.add(
                                FolderChildDocument(
                                    documentId = documentId,
                                    mimeType = mimeType,
                                    displayName = displayName,
                                    sizeBytes = sizeBytes
                                )
                            )
                        }
                    }
                }
            }.onFailure { throwable ->
                Log.w(TAG, "Could not list folder children of $parentDocumentId", throwable)
            }

            val childDirectories = mutableListOf<String>()
            children.forEach { child ->
                if (child.mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
                    childDirectories.add(child.documentId)
                    return@forEach
                }

                val documentUri = DocumentsContract.buildDocumentUriUsingTree(
                    treeUri,
                    child.documentId
                )
                val childDisplayName = child.displayName
                val childSizeBytes = child.sizeBytes
                val openableMetadata = if (
                    childSizeBytes == null ||
                    childDisplayName == null ||
                    childDisplayName.isBlank()
                ) {
                    queryOpenableMetadata(documentUri)
                } else {
                    OpenableMetadata(childDisplayName, childSizeBytes)
                }
                val displayName = childDisplayName
                    ?.takeIf { it.isNotBlank() }
                    ?: openableMetadata.displayName
                val sizeBytes = childSizeBytes ?: openableMetadata.sizeBytes
                val mimeType = child.mimeType
                    ?.takeIf { it.isNotBlank() && it != MIME_TYPE_ANY }
                    ?: runCatching { contentResolver.getType(documentUri) }.getOrNull()
                documents.add(
                    SelectedDocument(
                        uri = documentUri,
                        displayName = displayName,
                        sizeBytes = sizeBytes,
                        mimeType = mimeType,
                        inputInfo = FileBasicInfoReader.read(
                            context = this@MainActivity,
                            uri = documentUri,
                            displayName = displayName,
                            mimeType = mimeType,
                            fallbackSizeBytes = sizeBytes
                        ),
                        assetsTreeUri = treeUri,
                        assetsFolderLabel = folderLabel,
                        sourceParentDocumentId = parentDocumentId
                    )
                )
            }

            childDirectories.forEach { childDirectoryId ->
                collectChildren(childDirectoryId)
            }
        }

        collectChildren(rootDocumentId)
        return documents
    }

    private fun persistOutputDirectoryPermission(uri: Uri): Boolean {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        return runCatching {
            contentResolver.takePersistableUriPermission(uri, flags)
            true
        }.getOrDefault(false)
    }

    private fun persistInputFilePermission(uri: Uri) {
        runCatching {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    private fun describeTreeUri(uri: Uri): String {
        val segment = uri.lastPathSegment ?: return ""
        return segment.substringAfter(':', segment)
    }

    private fun restoreOutputLocationPreference() {
        val savedDirectory = AppPreferences.savedOutputDirectory(this)
        if (savedDirectory == null) {
            outputDirectory.value = null
            outputLocationMode.value = OutputLocationMode.Default
            if (AppPreferences.usesCustomOutput(this)) {
                AppPreferences.setUsesCustomOutput(this, false)
            }
            return
        }

        val hasWritePermission =
            contentResolver.persistedUriPermissions.any { permission ->
                permission.uri == savedDirectory.uri && permission.isWritePermission
            }
        val isAccessible = hasWritePermission && AppPreferences.isOutputDirectoryAccessible(this, savedDirectory.uri)
        if (!isAccessible) {
            outputDirectory.value = null
            outputLocationMode.value = OutputLocationMode.Default
            AppPreferences.clearOutputDirectory(this)
            AppPreferences.setUsesCustomOutput(this, false)
            return
        }

        outputDirectory.value = OutputDirectory(
            uri = savedDirectory.uri,
            label = describeTreeUri(savedDirectory.uri),
            persistablePermissionSaved = true
        )
        if (AppPreferences.usesCustomOutput(this)) {
            outputLocationMode.value = OutputLocationMode.Custom
        }
    }

    private fun probePdf(selection: PendingPdfSelection, password: String?): PdfProbeResult {
        if (selection.request.usesPdfBoxTarget()) {
            return probePdfWithPdfBox(selection.document.uri, password)
        }
        return probePdfWithRenderer(selection.document.uri, password)
    }

    private fun probePdfWithRenderer(uri: Uri, password: String?): PdfProbeResult {
        return try {
            val renderer = openPdfRenderer(uri, password)
            val pageCount = renderer.pageCount.takeIf { it > 0 }
            renderer.close()
            PdfProbeResult.Opened(pageCount)
        } catch (exception: SecurityException) {
            PdfProbeResult.PasswordRequired
        } catch (exception: IllegalArgumentException) {
            PdfProbeResult.Opened()
        } catch (exception: IOException) {
            PdfProbeResult.Failed(localizedText(R.string.text_task_message_could_not_open_this_pdf))
        } catch (exception: Throwable) {
            Log.w(TAG, "PDF probe failed", exception)
            PdfProbeResult.Failed(localizedText(R.string.text_task_message_could_not_read_this_pdf))
        }
    }

    private fun probePdfWithPdfBox(uri: Uri, password: String?): PdfProbeResult {
        return try {
            ensurePdfBoxReady()
            val memoryUsage = MemoryUsageSetting.setupTempFileOnly()
            contentResolver.openInputStream(uri)?.use { input ->
                val document = if (password == null) {
                    PDDocument.load(input, memoryUsage)
                } else {
                    PDDocument.load(input, password, memoryUsage)
                }
                document.use {
                    if (document.numberOfPages <= 0) {
                        PdfProbeResult.Failed(localizedText(R.string.text_task_message_pdf_has_no_pages))
                    } else {
                        PdfProbeResult.Opened(document.numberOfPages)
                    }
                }
            } ?: PdfProbeResult.Failed(localizedText(R.string.text_task_message_could_not_open_this_pdf))
        } catch (exception: InvalidPasswordException) {
            PdfProbeResult.PasswordRequired
        } catch (exception: IOException) {
            PdfProbeResult.Failed(localizedText(R.string.text_task_message_could_not_open_this_pdf))
        } catch (exception: Throwable) {
            Log.w(TAG, "PDFBox probe failed", exception)
            PdfProbeResult.Failed(localizedText(R.string.text_task_message_could_not_read_this_pdf))
        }
    }

    private fun openPdfRenderer(uri: Uri, password: String?): PdfRenderer {
        val descriptor = contentResolver.openFileDescriptor(uri, "r")
            ?: throw LocalizedFailure(localizedText(R.string.message_could_not_open_pdf))
        return try {
            if (password != null && supportsPdfPassword()) {
                PdfRenderer(
                    descriptor,
                    LoadParams.Builder()
                        .setPassword(password)
                        .build()
                )
            } else {
                PdfRenderer(descriptor)
            }
        } catch (throwable: Throwable) {
            runCatching { descriptor.close() }
            throw throwable
        }
    }

    private fun supportsPdfPassword(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        return SdkExtensions.getExtensionVersion(Build.VERSION_CODES.S) >= PDF_PASSWORD_EXTENSION
    }

    @Synchronized
    private fun ensurePdfBoxReady() {
        if (pdfBoxReady) return
        PDFBoxResourceLoader.init(applicationContext)
        pdfBoxReady = true
    }

    private fun clearQueuedPdfPasswords() {
        for (index in queuedFiles.indices) {
            val file = queuedFiles[index]
            if (
                file.pdfPasswords.any { it != null } ||
                file.pdfSecurityOptions.outputPassword != null
            ) {
                queuedFiles[index] = file.copy(
                    pdfPasswords = emptyList(),
                    pdfSecurityOptions = file.pdfSecurityOptions.copy(outputPassword = null)
                )
            }
        }
    }

    companion object {
        private const val TAG = "MainActivity"
        private const val PDF_PASSWORD_EXTENSION = 13
    }
}

private data class ExternalImportUri(
    val uri: Uri,
    val typeHint: String?
)

private data class PreparedExternalImportDocument(
    val document: SelectedDocument,
    val extension: String,
    val detectedCategory: FileCategory?
)

private data class PendingSelection(
    val category: FileCategory,
    val targetFormat: TargetFormat,
    val pdfSecurityOptions: PdfSecurityOptions = PdfSecurityOptions()
)

private data class SelectedDocument(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long?,
    val mimeType: String?,
    val inputInfo: FileBasicInfo?,
    val assetsTreeUri: Uri? = null,
    val assetsFolderLabel: String? = null,
    val sourceParentDocumentId: String? = null
)

private enum class MetadataWriteOperation {
    Clean,
    Restore
}

private enum class AlbumPickKind {
    Images,
    Videos
}

private data class PendingMetadataMediaWriteGrant(
    val uri: Uri,
    val operation: MetadataWriteOperation,
    val backupId: String? = null
)

private data class PendingPdfSelection(
    val request: PendingSelection,
    val document: SelectedDocument,
    val generation: Int
)

private data class PendingQueuedPdfSelection(
    val fileId: String,
    val generation: Int
)

private data class OpenableMetadata(
    val displayName: String,
    val sizeBytes: Long?
)

private data class FolderChildDocument(
    val documentId: String,
    val mimeType: String?,
    val displayName: String?,
    val sizeBytes: Long?
)

private sealed interface PdfProbeResult {
    data class Opened(val pageCount: Int? = null) : PdfProbeResult
    object PasswordRequired : PdfProbeResult
    data class Failed(val message: LocalizedText) : PdfProbeResult
}

private fun SelectedDocument.toQueuedFile(
    request: PendingSelection,
    sourceCategory: FileCategory = request.category,
    targetOptions: List<ExternalImportTarget> = emptyList(),
    gifFrameMode: GifFrameExportMode = GifFrameExportMode.FirstFrame,
    pdfPassword: String? = null
): QueuedFile {
    val initialMarkdownOptions = if (sourceCategory == FileCategory.Markdown && assetsTreeUri != null) {
        MarkdownExportOptions(
            assetsTreeUri = assetsTreeUri,
            assetsFolderLabel = assetsFolderLabel,
            sourceParentDocumentId = sourceParentDocumentId
        )
    } else {
        MarkdownExportOptions()
    }
    return QueuedFile(
        id = UUID.randomUUID().toString(),
        uri = uri,
        inputUris = listOf(uri),
        displayName = displayName,
        sizeBytes = sizeBytes,
        mimeType = mimeType,
        category = request.category,
        sourceCategory = sourceCategory,
        targetOptions = targetOptions,
        targetFormat = request.targetFormat.key,
        videoOptions = defaultVideoOptionsFor(request.targetFormat),
        audioOptions = AudioExportOptions(),
        imageOptions = ImageExportOptions(quality = 85),
        pdfOptions = PdfExportOptions(),
        markdownOptions = initialMarkdownOptions,
        inputInfo = inputInfo,
        gifFrameMode = gifFrameMode,
        pdfSecurityOptions = request.pdfSecurityOptions,
        pdfPasswords = pdfPassword?.let { listOf(it) }.orEmpty()
    )
}

private fun QueuedFile.needsQueuedPdfPasswordProbe(): Boolean {
    return category == FileCategory.Pdf && pdfPasswords.isEmpty()
}

private fun QueuedFile.isMergeableFor(type: PdfMergeType): Boolean {
    return when (type) {
        PdfMergeType.Images -> category == FileCategory.Image &&
            targetFormat.equals("PDF", ignoreCase = true)
        PdfMergeType.Pdfs -> category == FileCategory.Pdf &&
            targetFormat.equals("PDF", ignoreCase = true) &&
            pdfSecurityOptions.mode == PdfSecurityMode.None
    }
}

private fun QueuedFile.toPendingSelection(): PendingSelection {
    return PendingSelection(
        category = category,
        targetFormat = targetFormatObject(),
        pdfSecurityOptions = pdfSecurityOptions
    )
}

private fun QueuedFile.trimRangeForCurrentTarget(): MediaTrimRange {
    return when (category) {
        FileCategory.Video -> videoOptions.trimRange
        FileCategory.Audio -> audioOptions.trimRange
        FileCategory.Image,
        FileCategory.Pdf,
        FileCategory.Document,
        FileCategory.Markdown,
        FileCategory.Font,
        FileCategory.Subtitle -> MediaTrimRange()
    }
}

private fun QueuedFile.targetFormatObject(): TargetFormat =
    category.formats.first { it.id == TargetId.fromKey(targetFormat) }


private fun QueuedFile.toSelectedDocument(): SelectedDocument {
    return SelectedDocument(
        uri = uri,
        displayName = displayName,
        sizeBytes = sizeBytes,
        mimeType = mimeType,
        inputInfo = inputInfo
    )
}

private fun QueuedFile.toConversionTaskInput(
    outputDestination: OutputDestination,
    preserveMetadata: Boolean
): ConversionTaskInput {
    // The untouched preset retains the normal metadata/cover verification pipeline.
    // Once edited, the command alone controls maps, tags, trim and encoding.
    val custom = customDraft?.takeIf { it.modified }?.let { requireNotNull(it.parameters) }
    val effectiveCategory = when {
        custom == null -> category.toConversionCategory()
        custom.output.isAudio -> ConversionMediaCategory.Audio
        else -> ConversionMediaCategory.Video
    }
    return ConversionTaskInput(
        fileId = id,
        inputUri = uri,
        inputUris = custom?.inputSources(uri, parameterFiles) ?: inputUris,
        displayName = displayName,
        mimeType = mimeType,
        category = effectiveCategory,
        targetFormat = custom?.target?.key ?: targetFormat,
        outputDestination = outputDestination,
        videoOptions = if (custom == null) videoOptions else VideoExportOptions(),
        audioOptions = if (custom == null) audioOptions else AudioExportOptions(),
        customParameters = custom,
        preserveMetadata = preserveMetadata && supportsMetadataPreservation(),
        imageOptions = imageOptions,
        pdfOptions = pdfOptions,
        markdownOptions = markdownOptions,
        pdfSecurityOptions = pdfSecurityOptions,
        inputInfo = inputInfo,
        gifFrameMode = gifFrameMode,
        pdfPasswords = pdfPasswords,
        contactSheetOptions = contactSheetOptions
    )
}

private fun PdfMergeGroup.toConversionTaskInput(
    members: List<QueuedFile>,
    outputDestination: OutputDestination
): ConversionTaskInput {
    return when (type) {
        PdfMergeType.Images -> members.toMergedImagePdfInput(
            outputDestination = outputDestination,
            fileId = id,
            pdfOptions = pdfOptions
        )
        PdfMergeType.Pdfs -> members.toMergedPdfInput(
            outputDestination = outputDestination,
            fileId = id
        )
    }
}

private fun List<QueuedFile>.toMergedImagePdfInput(
    outputDestination: OutputDestination,
    fileId: String = first().id,
    pdfOptions: PdfExportOptions = first().pdfOptions
): ConversionTaskInput {
    val first = first()
    val totalSize = mapNotNull { it.sizeBytes }
        .takeIf { it.size == size }
        ?.sum()
    val gifFrameMode = if (any { it.gifFrameMode == GifFrameExportMode.FramesAsSinglePdf }) {
        GifFrameExportMode.FramesAsSinglePdf
    } else {
        GifFrameExportMode.FirstFrame
    }
    return ConversionTaskInput(
        fileId = fileId,
        inputUri = first.uri,
        inputUris = flatMap { file ->
            file.inputUris.ifEmpty { listOf(file.uri) }
        },
        displayName = "$size images",
        mimeType = "image/*",
        category = ConversionMediaCategory.Image,
        targetFormat = "PDF",
        outputDestination = outputDestination,
        videoOptions = VideoExportOptions(),
        audioOptions = AudioExportOptions(),
        imageOptions = first.imageOptions,
        pdfOptions = pdfOptions,
        inputInfo = FileBasicInfoReader.aggregate(
            documents = map { it.inputInfo },
            fallbackSizeBytes = totalSize
        ),
        gifFrameMode = gifFrameMode
    )
}

private fun List<QueuedFile>.toMergedPdfInput(
    outputDestination: OutputDestination,
    fileId: String
): ConversionTaskInput {
    val first = first()
    val totalSize = mapNotNull { it.sizeBytes }
        .takeIf { it.size == size }
        ?.sum()
    val inputUris = flatMap { file -> file.inputUris.ifEmpty { listOf(file.uri) } }
    val passwords = flatMap { file ->
        val uriCount = file.inputUris.ifEmpty { listOf(file.uri) }.size
        when {
            file.pdfPasswords.isEmpty() -> List(uriCount) { null }
            file.pdfPasswords.size >= uriCount -> file.pdfPasswords.take(uriCount)
            else -> file.pdfPasswords + List(uriCount - file.pdfPasswords.size) { null }
        }
    }
    return ConversionTaskInput(
        fileId = fileId,
        inputUri = first.uri,
        inputUris = inputUris,
        displayName = "$size PDFs",
        mimeType = MIME_TYPE_PDF,
        category = ConversionMediaCategory.Pdf,
        targetFormat = "PDF",
        outputDestination = outputDestination,
        videoOptions = VideoExportOptions(),
        audioOptions = AudioExportOptions(),
        imageOptions = ImageExportOptions(quality = 85),
        pdfOptions = PdfExportOptions(),
        inputInfo = FileBasicInfoReader.aggregate(
            documents = map { it.inputInfo },
            fallbackSizeBytes = totalSize,
            formatLabel = "PDF"
        ),
        pdfPasswords = passwords
    )
}

private fun VideoMergeGroup.toConversionTaskInput(
    members: List<QueuedFile>,
    outputDestination: OutputDestination,
    preserveMetadata: Boolean
): ConversionTaskInput {
    val first = members.first()
    val totalSize = members.mapNotNull { it.sizeBytes }
        .takeIf { it.size == members.size }
        ?.sum()
    val totalDurationMs = members.mapNotNull { it.inputInfo?.durationMs }
        .takeIf { it.size == members.size }
        ?.sum()
    val inputUris = members.flatMap { file ->
        file.inputUris.ifEmpty { listOf(file.uri) }
    }
    return ConversionTaskInput(
        fileId = id,
        inputUri = first.uri,
        inputUris = inputUris,
        displayName = "${members.size} videos",
        mimeType = first.mimeType ?: "video/*",
        category = ConversionMediaCategory.Video,
        preserveMetadata = preserveMetadata,
        targetFormat = targetFormat,
        outputDestination = outputDestination,
        videoOptions = videoOptions,
        audioOptions = audioOptions,
        imageOptions = first.imageOptions,
        pdfOptions = PdfExportOptions(),
        inputInfo = FileBasicInfo(
            durationMs = totalDurationMs,
            width = first.inputInfo?.width,
            height = first.inputInfo?.height,
            frameRate = first.inputInfo?.frameRate
        )
    )
}

private fun defaultVideoOptionsFor(targetFormat: TargetFormat): VideoExportOptions {
    return when {
        targetFormat.id == TargetId.Gif ||
            targetFormat.id == TargetId.Webp ||
            targetFormat.extension.equals("gif", ignoreCase = true) ||
            targetFormat.extension.equals("webp", ignoreCase = true) -> {
            VideoExportOptions(
                maxShortSidePixels = null,
                videoBitrate = null,
                videoMimeType = VideoExportOptions.VIDEO_MIME_TYPE_H264,
                maxFrameRate = null
            )
        }
        targetFormat.id == TargetId.Webm || targetFormat.extension.equals("webm", ignoreCase = true) -> {
            VideoExportOptions(
                videoMimeType = VideoExportOptions.VIDEO_MIME_TYPE_VP9
            )
        }
        else -> {
            VideoExportOptions()
        }
    }
}

private fun SelectedDocument.isGifInput(): Boolean {
    val normalizedMimeType = mimeType.orEmpty().lowercase(Locale.US)
    return normalizedMimeType == "image/gif" ||
        displayName.lowercase(Locale.US).endsWith(".gif")
}

private fun QueuedFile.hasConnectedNativeTarget(): Boolean =
    category.formats.any { it.id == TargetId.fromKey(targetFormat) }


private fun PendingSelection.isPdfMergeTarget(): Boolean {
    return category == FileCategory.Pdf &&
        targetFormat.key.equals("PDF", ignoreCase = true)
}

private fun PendingSelection.isPdfEncryptTarget(): Boolean {
    return category == FileCategory.Pdf &&
        targetFormat.id == TargetId.PdfEncrypt
}

private fun PendingSelection.isPdfDecryptTarget(): Boolean {
    return category == FileCategory.Pdf &&
        targetFormat.id == TargetId.PdfDecrypt
}

private fun PendingSelection.isPdfCompressTarget(): Boolean {
    return category == FileCategory.Pdf &&
        targetFormat.id == TargetId.PdfCompress
}

private fun PendingSelection.isPdfSplitTarget(): Boolean {
    return category == FileCategory.Pdf &&
        targetFormat.id == TargetId.PdfSplit
}

private fun PendingSelection.usesPdfBoxTarget(): Boolean {
    return category == FileCategory.Pdf &&
        (
            isPdfMergeTarget() ||
                isPdfEncryptTarget() ||
                isPdfDecryptTarget() ||
                isPdfCompressTarget() ||
                isPdfSplitTarget() ||
                pdfSecurityOptions.mode != PdfSecurityMode.None ||
                targetFormat.extension.equals("txt", ignoreCase = true) ||
                targetFormat.extension.equals("md", ignoreCase = true)
            )
}

private fun audioTargetExtensionFor(targetFormat: String): String? {
    val normalized = targetFormat.lowercase(Locale.US)
    return when {
        normalized.contains("mp3") -> "mp3"
        normalized.contains("m4a") || normalized.contains("aac") -> "m4a"
        normalized.contains("wav") -> "wav"
        normalized.contains("flac") -> "flac"
        normalized.contains("wma") -> "wma"
        normalized.contains("opus") -> "opus"
        else -> null
    }
}

private fun extensionFor(displayName: String): String {
    return displayName.substringAfterLast('.', missingDelimiterValue = "")
        .takeIf { it.length in 1..12 }
        ?.lowercase(Locale.US)
        .orEmpty()
}

private fun Intent.streamUri(): Uri? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
    }
}

private fun Intent.streamUris(): List<Uri> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
    } else {
        @Suppress("DEPRECATION")
        getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
    }
}

private fun FileCategory.toConversionCategory(): ConversionMediaCategory {
    return when (this) {
        FileCategory.Video -> ConversionMediaCategory.Video
        FileCategory.Audio -> ConversionMediaCategory.Audio
        FileCategory.Image -> ConversionMediaCategory.Image
        FileCategory.Pdf -> ConversionMediaCategory.Pdf
        FileCategory.Document -> ConversionMediaCategory.Document
        FileCategory.Markdown -> ConversionMediaCategory.Markdown
        FileCategory.Font -> ConversionMediaCategory.Font
        FileCategory.Subtitle -> ConversionMediaCategory.Subtitle
    }
}

private fun ConversionTaskState.toUiProgress(): TaskProgress {
    return TaskProgress(
        fileId = fileId,
        status = when (status) {
            ConversionTaskStatus.Queued -> TaskProgressStatus.Queued
            ConversionTaskStatus.Running -> TaskProgressStatus.Running
            ConversionTaskStatus.Completed -> TaskProgressStatus.Completed
            ConversionTaskStatus.Cancelled -> TaskProgressStatus.Cancelled
            ConversionTaskStatus.Failed -> TaskProgressStatus.Failed
        },
        progress = progress,
        message = diagnostic?.let { LocalizedText.Diagnostic(message, it) } ?: message,
        outputUri = outputUri,
        outputUris = outputUris,
        outputDirectoryUri = outputDirectoryUri,
        outputMimeType = outputMimeType,
        outputInfo = outputInfo,
        noticeMessage = noticeMessage
    )
}

private val CONNECTED_AUDIO_TARGETS = setOf("mp3", "m4a", "wav", "flac", "wma", "opus")
private val EXTERNAL_IMPORT_ACTIONS = setOf(
    Intent.ACTION_VIEW,
    Intent.ACTION_SEND,
    Intent.ACTION_SEND_MULTIPLE
)
private val VIDEO_INPUT_EXTENSIONS = setOf(
    "mp4",
    "m4v",
    "mov",
    "mkv",
    "webm",
    "avi",
    "3gp",
    "3gpp",
    "ts",
    "mts",
    "m2ts",
    "mpg",
    "mpeg",
    "vob",
    "flv",
    "ogv"
)
private val AUDIO_INPUT_EXTENSIONS = setOf(
    "mp3",
    "m4a",
    "aac",
    "wav",
    "flac",
    "wma",
    "ogg",
    "opus"
)
private val JPEG_INPUT_EXTENSIONS = setOf("jpg", "jpeg", "jfif", "jpe")
private val IMAGE_INPUT_EXTENSIONS = JPEG_INPUT_EXTENSIONS + setOf(
    "png",
    "webp",
    "gif",
    "heic",
    "heif",
    "ico"
)
private val IMAGE_MIME_TYPES = setOf(
    "image/jpeg",
    "image/jpg",
    "image/jfif",
    "image/png",
    "image/webp",
    "image/gif",
    "image/heic",
    "image/heif",
    "image/vnd.microsoft.icon",
    "image/x-icon",
    "image/ico"
)
private val OFFICE_INPUT_EXTENSIONS = setOf("docx", "pptx", "xlsx")
private val OFFICE_MIME_TYPES = setOf(
    MIME_TYPE_DOCX,
    MIME_TYPE_PPTX,
    MIME_TYPE_XLSX
)
private val MARKDOWN_INPUT_EXTENSIONS = setOf("md", "markdown", "mdown", "mkd")
private val MARKDOWN_MIME_TYPES = setOf(
    "text/markdown",
    "text/x-markdown"
)
private val FONT_INPUT_EXTENSIONS = setOf("ttf", "otf", "woff", "woff2")
private val FONT_MIME_TYPES = setOf(
    "font/ttf",
    "font/otf",
    "font/woff",
    "font/woff2",
    "application/x-font-ttf",
    "application/x-font-opentype",
    "application/font-sfnt",
    "application/font-woff",
    "application/font-woff2",
    "application/x-font-woff"
)
private val SUBTITLE_INPUT_EXTENSIONS = setOf("srt", "vtt", "lrc", "ass")
private val SUBTITLE_MIME_TYPES = setOf(
    "application/x-subrip",
    "text/vtt",
    "text/x-ssa",
    "text/x-ass"
)
private const val MIME_TYPE_ANY = "*/*"
private const val MIME_TYPE_PDF = "application/pdf"
private const val MIME_TYPE_DOCX =
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
private const val MIME_TYPE_PPTX =
    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
private const val MIME_TYPE_XLSX =
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
