package dev.alnoer.audiosaas.feature.recordings

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.alnoer.audiosaas.core.designsystem.component.AudioBadge
import dev.alnoer.audiosaas.core.designsystem.component.AudioBadgeStyle
import dev.alnoer.audiosaas.core.designsystem.component.AudioButton
import dev.alnoer.audiosaas.core.designsystem.component.AudioButtonStyle
import dev.alnoer.audiosaas.core.designsystem.component.AudioCard
import dev.alnoer.audiosaas.core.designsystem.component.AudioIcon
import dev.alnoer.audiosaas.core.designsystem.component.AudioIconAsset
import dev.alnoer.audiosaas.core.designsystem.component.AudioLibraryMessage
import dev.alnoer.audiosaas.core.designsystem.component.AudioSectionHeading
import dev.alnoer.audiosaas.core.designsystem.component.AudioTopBar
import dev.alnoer.audiosaas.core.designsystem.theme.audioColors
import dev.alnoer.audiosaas.library.Folder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun folderPath(id: String, folders: List<Folder>): String {
    val names = mutableListOf<String>()
    val visited = mutableSetOf<String>()
    var current = folders.find { it.id == id }
    while (current != null && visited.add(current.id)) {
        names.add(0, current.name)
        val parent = current.parentId
        current = folders.find { it.id == parent }
    }
    return names.joinToString(" / ")
}

internal fun statusLabel(status: String): String = when (status) {
    "RECEIVED" -> "ПОЛУЧЕНО"
    "FORWARDED" -> "В ОЧЕРЕДИ"
    "PROCESSING" -> "ОБРАБОТКА"
    "COMPLETED" -> "ГОТОВО"
    "FAILED" -> "ОШИБКА"
    else -> status
}

internal fun recordingDate(value: String): String = try {
    DateTimeFormatter.ofPattern("d MMM yyyy · HH:mm", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
        .format(Instant.parse(value))
} catch (_: java.time.DateTimeException) {
    value
}

@Composable
fun RecordingOrganizationScreen(
    onBack: () -> Unit,
    onResult: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LibraryViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var renaming by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    var moving by rememberSaveable { mutableStateOf(false) }
    var tagging by rememberSaveable { mutableStateOf(false) }
    var seenRevision by rememberSaveable { mutableIntStateOf(state.revision) }
    val audio = state.audio.singleOrNull()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refresh() }
    LaunchedEffect(state.revision) {
        if (seenRevision != state.revision) {
            if (deleting) onBack()
            deleting = false
            renaming = false
            moving = false
            tagging = false
            seenRevision = state.revision
        }
    }
    Column(
        modifier = modifier.fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
    ) {
        AudioTopBar(
            title = "К записям",
            showBrand = false,
            navigationIcon = {
                IconButton(onClick = onBack) {
                    AudioIcon(
                        AudioIconAsset.ArrowLeft, "Назад к записям",
                        Modifier.size(20.dp), MaterialTheme.colorScheme.onBackground,
                    )
                }
            },
        )
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (state.loading) {
                AudioLibraryMessage("Загружаем запись", "Информация об аудиофайле.", loading = true)
            } else if (state.error != null) {
                AudioLibraryMessage(
                    "Запись недоступна", state.error.orEmpty(),
                    error = true, onRetry = viewModel::refresh,
                )
            } else if (audio != null) {
                RecordingDetailsContent(
                    state, onResult,
                    onRename = { viewModel.clearEditError(); renaming = true },
                    onDelete = { deleting = true },
                    onMove = { viewModel.clearEditError(); moving = true },
                    onTags = { viewModel.clearEditError(); tagging = true },
                )
            }
        }
    }
    if (renaming && audio != null) {
        var title by rememberSaveable(audio.id) { mutableStateOf(audio.name) }
        Dialog(onDismissRequest = { if (!state.busy) renaming = false }) {
            AudioCard {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text("Название записи", style = MaterialTheme.typography.headlineMedium)
                    dev.alnoer.audiosaas.core.designsystem.component.AudioTextField(
                        title, { title = it.take(255) }, "Название", enabled = !state.busy)
                    state.editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    AudioButton("Сохранить", { viewModel.rename(audio.id, title) },
                        enabled = !state.busy && title.isNotBlank(), modifier = Modifier.fillMaxWidth())
                    AudioButton("Отмена", { renaming = false }, enabled = !state.busy, style = AudioButtonStyle.Outline)
                }
            }
        }
    }
    if (deleting && audio != null) {
        dev.alnoer.audiosaas.core.designsystem.component.AudioConfirmationDialog(
            "Переместить в корзину?", "Запись можно восстановить в течение 30 дней.", "В корзину",
            onConfirm = { if (!state.busy) viewModel.delete(setOf(audio.id)) },
            onDismiss = { if (!state.busy) deleting = false }, destructive = true,
            busy = state.busy, errorMessage = state.editError,
        )
    }
    OrganizationDialogs(
        state = state,
        moveIds = if (moving) state.audio.map { it.id }.toSet() else null,
        tagAudioId = if (tagging) audio?.id else null,
        viewModel = viewModel,
        onDismiss = { moving = false; tagging = false },
    )
}

@Composable
internal fun RecordingDetailsContent(
    state: LibraryState,
    onResult: (String) -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onTags: () -> Unit,
) {
    val audio = state.audio.singleOrNull() ?: return
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        AudioSectionHeading("АУДИОЗАПИСЬ") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AudioBadge(
                    text = statusLabel(audio.status),
                    style = if (audio.status == "FAILED") AudioBadgeStyle.Destructive else AudioBadgeStyle.Secondary,
                )
                dev.alnoer.audiosaas.core.designsystem.component.AudioOverflowMenu(
                    audio.name,
                    listOf(
                        dev.alnoer.audiosaas.core.designsystem.component.AudioMenuAction("Переименовать", onRename),
                        dev.alnoer.audiosaas.core.designsystem.component.AudioMenuAction("В корзину", onDelete, destructive = true),
                    ),
                    enabled = !state.busy,
                )
            }
        }
        Text(
            text = audio.name,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        AudioButton("Результаты", { onResult(audio.id) }, modifier = Modifier.fillMaxWidth())
        state.editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Text(audio.originalFilename, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.audioColors.mutedForeground)
        audio.errorMessage?.let { message ->
            AudioLibraryMessage("Ошибка обработки", message, error = true)
        }
        AudioCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AudioSectionHeading("О ФАЙЛЕ")
                Text(
                    text = Formatter.formatShortFileSize(
                        LocalContext.current, audio.sizeBytes,
                    ),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = "Загружено " + recordingDate(audio.createdAt),
                    color = MaterialTheme.audioColors.mutedForeground,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        AudioCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AudioSectionHeading("РАСПОЛОЖЕНИЕ")
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AudioIcon(
                        AudioIconAsset.Folder, null, Modifier.size(24.dp),
                        MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = audio.folder?.let { folderPath(it.id, state.folders) }
                            ?: "Без папки",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                AudioButton(
                    text = "Переместить в папку",
                    onClick = onMove,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy,
                    style = AudioButtonStyle.Outline,
                )
            }
        }
        AudioCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AudioSectionHeading("ТЕГИ")
                if (audio.tags.isEmpty()) {
                    Text(
                        "Добавьте теги, чтобы проще находить эту запись.",
                        color = MaterialTheme.audioColors.mutedForeground,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        audio.tags.forEach { tag ->
                            Text(
                                text = "# " + tag.name,
                                modifier = Modifier
                                    .border(1.dp, MaterialTheme.audioColors.border)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                AudioButton(
                    text = "Изменить теги",
                    onClick = onTags,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy,
                    style = AudioButtonStyle.Outline,
                )
            }
        }
    }
}

@Composable
internal fun OrganizationDialogs(
    state: LibraryState,
    moveIds: Set<String>?,
    tagAudioId: String?,
    viewModel: LibraryViewModel,
    onDismiss: () -> Unit,
) {
    if (moveIds == null && tagAudioId == null) return
    var destination by rememberSaveable(moveIds) { mutableStateOf<String?>(null) }
    var selectedTags by rememberSaveable(tagAudioId) {
        mutableStateOf(state.audio.find { it.id == tagAudioId }?.tags?.map { it.id }.orEmpty())
    }
    Dialog(onDismissRequest = { if (!state.busy) onDismiss() }) {
        AudioCard {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AudioSectionHeading(if (moveIds != null) "РАСПОЛОЖЕНИЕ" else "ОРГАНИЗАЦИЯ")
                Text(
                    text = if (moveIds != null) "Переместить в папку" else "Теги записи",
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = if (moveIds != null) "Выберите новое место для записей."
                    else "Отметьте подходящие теги. Пустой выбор снимет все теги.",
                    color = MaterialTheme.audioColors.mutedForeground,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (moveIds != null) {
                    LibraryDropdown(
                        label = destination?.let { folderPath(it, state.folders) } ?: "Без папки",
                        choices = listOf(null to "Без папки (корень)") +
                            state.folders.map { it.id to folderPath(it.id, state.folders) },
                        enabled = !state.busy,
                        onSelect = { destination = it },
                    )
                } else {
                    if (state.tags.isEmpty()) {
                        Text(
                            "Создайте первый тег в разделе «Библиотека → Теги».",
                            color = MaterialTheme.audioColors.mutedForeground,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    state.tags.forEach { tag ->
                        val checked = tag.id in selectedTags
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .border(
                                    1.dp,
                                    if (checked) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.audioColors.border,
                                )
                                .toggleable(
                                    value = checked,
                                    enabled = !state.busy,
                                    role = Role.Checkbox,
                                    onValueChange = {
                                        selectedTags = if (it) selectedTags + tag.id
                                        else selectedTags - tag.id
                                    },
                                )
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text(
                                "# " + tag.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
                state.editError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                }
                AudioButton(
                    text = if (state.busy) "Сохранение…" else "Сохранить",
                    onClick = {
                        if (moveIds != null) viewModel.move(moveIds, destination)
                        else viewModel.assignTags(requireNotNull(tagAudioId), selectedTags.toSet())
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                    enabled = !state.busy,
                )
                AudioButton(
                    "Отмена", onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy,
                    style = AudioButtonStyle.Outline,
                    height = 48.dp,
                )
            }
        }
    }
}
