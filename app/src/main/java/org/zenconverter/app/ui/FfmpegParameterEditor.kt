package org.zenconverter.app.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.zenconverter.app.R
import org.zenconverter.app.conversion.*
import org.zenconverter.app.i18n.LocalizedText
import org.zenconverter.app.i18n.localizedText
import org.zenconverter.app.settings.FfmpegTemplateStore
import org.zenconverter.app.ui.theme.ZenDimensions
import java.util.UUID

internal fun ParameterError.messageText(): LocalizedText {
    val detail = when (problem) {
        ParameterProblem.Empty -> localizedText(R.string.params_error_empty)
        ParameterProblem.Syntax -> localizedText(R.string.params_error_syntax)
        ParameterProblem.Missing -> localizedText(R.string.params_error_missing, key)
        ParameterProblem.Input -> localizedText(R.string.params_error_input)
        ParameterProblem.Output -> localizedText(R.string.params_error_output)
        ParameterProblem.SideFile -> localizedText(R.string.params_error_side_file, key)
        ParameterProblem.Format -> localizedText(R.string.params_error_format)
    }
    return if (line > 0) localizedText(R.string.params_line, line, detail) else detail
}

@Composable
internal fun FfmpegParameterEditor(
    file: QueuedFile,
    grouped: Boolean,
    texts: UiText,
    onPickSource: (String, Uri) -> Unit,
    onChange: (FfmpegDraft) -> Unit
) {
    val target = TargetId.fromKey(file.targetFormat) ?: return
    val video = file.videoOptions
    val isVideo = target in videoParameterTargets
    val trim = if (isVideo) video.trimRange else file.audioOptions.trimRange
    if (target !in parameterMuxers || grouped || file.inputUris.size != 1 || trim.isSplitActive ||
        (isVideo && video.frameInterpolation == VideoFrameInterpolationMode.Rife2x)) return

    val draft = file.customDraft
    var fullscreen by rememberSaveable(file.id) { mutableStateOf(false) }
    var templates by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(ZenDimensions.RadiusChip))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        ModeChip(stringResource(R.string.params_gui), draft == null, {
            draft?.let { onChange(it.deactivate()) }
        }, Modifier.weight(1f))
        ModeChip(stringResource(R.string.params_direct), draft != null, {
            if (draft == null) {
                val info = file.inputInfo
                val flow = if (isVideo && video.frameInterpolation == VideoFrameInterpolationMode.OpticalFlow2x) {
                    val shortSide = minOf(info?.width ?: 0, info?.height ?: 0)
                    val cap = video.maxShortSidePixels ?: 1080.takeUnless { shortSide in 1..1080 }
                    opticalFlowGraph(cap, info?.frameRate?.takeIf { it in 1f..240f } ?: 30f)
                } else null
                onChange(FfmpegDraft.fromGui(target, video, file.audioOptions, info?.durationMs, file.parameterDraft, flow))
            }
        }, Modifier.weight(1f))
    }
    if (draft == null) return
    ParameterField(draft, texts, Modifier.fillMaxWidth(), onChange)
    draft.parameters?.extraInputs?.forEach { name ->
        key(name) { ExtraInput(name, file.parameterFiles[name], onPickSource) }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { templates = true }) { Text(stringResource(R.string.params_load)) }
        TextButton(enabled = draft.error == null, onClick = { saving = true }) {
            Text(stringResource(R.string.params_save))
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = { fullscreen = true }) {
            Icon(Icons.Rounded.Fullscreen, stringResource(R.string.params_fullscreen))
        }
    }
    if (fullscreen) {
        Dialog(onDismissRequest = { fullscreen = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().imePadding().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.params_direct), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { fullscreen = false }) { Text(stringResource(R.string.text_option_value_close)) }
                    }
                    ParameterField(draft, texts, Modifier.weight(1f).fillMaxWidth(), onChange)
                }
            }
        }
    }
    if (templates || saving) {
        TemplateDialog(
            draft, saving,
            onDismiss = { templates = false; saving = false },
            onChange = onChange
        )
    }
}

/** A second local -i is an alias, never permission to open an arbitrary path. */
@Composable
private fun ExtraInput(name: String, uri: Uri?, onPickSource: (String, Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { selected ->
        if (selected != null) onPickSource(name, selected)
    }
    val resolver = LocalContext.current.contentResolver
    val displayName by produceState<String?>(null, uri) {
        value = uri?.let {
            withContext(Dispatchers.IO) {
                runCatching {
                    resolver.query(it, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) cursor.getString(0) else null
                    }
                }.getOrNull() ?: it.lastPathSegment
            }
        }
    }
    TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
        Text(
            if (uri == null) stringResource(R.string.params_pick_extra, name)
            else stringResource(R.string.params_bound_extra, name, displayName.orEmpty()),
            maxLines = 2,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ParameterField(draft: FfmpegDraft, texts: UiText, modifier: Modifier, onChange: (FfmpegDraft) -> Unit) {
    OutlinedTextField(
        value = draft.text,
        onValueChange = { onChange(draft.edit(it)) },
        modifier = modifier,
        minLines = 3,
        maxLines = 12,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
        isError = draft.error != null,
        supportingText = {
            if (draft.parameters?.reportOnly != true) {
                Text(draft.error?.let { texts.taskMessage(it.messageText()) } ?: stringResource(R.string.params_hint))
            }
        }
    )
}

@Composable
private fun TemplateDialog(
    draft: FfmpegDraft,
    saving: Boolean,
    onDismiss: () -> Unit,
    onChange: (FfmpegDraft) -> Unit
) {
    val directory = LocalContext.current.noBackupFilesDir
    val store = remember(directory) { FfmpegTemplateStore(directory) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<FfmpegTemplate>?>(null) }
    var failure by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var removing by remember { mutableStateOf<FfmpegTemplate?>(null) }
    val previous = items?.find { it.id == draft.templateId }
    val updating = previous != null && name.trim() == previous.name
    val duplicate = items.orEmpty().any { it.name == name.trim() && it.id != previous?.id }
    fun perform(operation: () -> Unit, success: () -> Unit) {
        busy = true
        failure = false
        scope.launch {
            try {
                items = withContext(Dispatchers.IO) { operation(); store.list() }
                success()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failure = true
            } finally {
                busy = false
            }
        }
    }
    LaunchedEffect(store) {
        perform({}) {
            items?.find { it.id == draft.templateId }?.let {
                name = it.name
            }
        }
    }
    fun save() {
        val id = if (updating) requireNotNull(previous).id else UUID.randomUUID().toString()
        val item = draft.template(id, name)
        perform({ store.save(item) }) {
            onChange(draft.edit(draft.text, item.id))
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(if (saving) R.string.params_save else R.string.params_load)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (failure) Text(stringResource(R.string.params_storage_error), color = MaterialTheme.colorScheme.error)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (saving) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it }, singleLine = true,
                        label = { Text(stringResource(R.string.params_name)) }, isError = duplicate, enabled = !busy
                    )
                    if (duplicate) Text(stringResource(R.string.params_duplicate_name), color = MaterialTheme.colorScheme.error)
                    if (previous != null && !duplicate) {
                        Text(stringResource(R.string.params_rename_hint), style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    if (items?.isEmpty() == true && !busy && !failure) Text(stringResource(R.string.params_empty))
                    for (item in items.orEmpty().asReversed()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                enabled = !busy,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    onChange(draft.load(item))
                                    onDismiss()
                                }
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(
                                        item.name, maxLines = 2,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Text(
                                        item.text, maxLines = 2,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(enabled = !busy, onClick = { removing = item }) {
                                Text(stringResource(R.string.ui_remove))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (saving) {
                TextButton(
                    enabled = items != null && !busy && !duplicate && name.isNotBlank(),
                    onClick = { save() }
                ) { Text(stringResource(if (updating) R.string.params_update else R.string.params_save)) }
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text(stringResource(R.string.ui_cancel)) }
        }
    )
    removing?.let { item ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.params_delete, item.name)) },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    perform({ store.delete(item.id) }) {
                        if (item.id == draft.templateId) onChange(draft.edit(draft.text, null))
                    }
                }) { Text(stringResource(R.string.ui_remove)) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.ui_cancel)) } }
        )
    }
}
