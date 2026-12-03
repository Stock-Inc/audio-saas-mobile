package dev.alnoer.audiosaas.feature.recordings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.alnoer.audiosaas.core.designsystem.component.*
import dev.alnoer.audiosaas.core.designsystem.theme.audioColors
import dev.alnoer.audiosaas.library.*

@Composable
internal fun ResultContent(
    state: ResultState,
    playback: PlaybackState,
    tab: Int,
    onTab: (Int) -> Unit,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPlay: () -> Unit,
    onSpeed: () -> Unit,
    onSeek: (Int) -> Unit,
    onEdit: (TranscriptSegment) -> Unit,
    onExport: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        AudioTopBar(
            title = "Результаты",
            showBrand = false,
            navigationIcon = {
                IconButton(onClick = onBack) {
                    AudioIcon(AudioIconAsset.ArrowLeft, "Назад", Modifier.size(20.dp),
                        MaterialTheme.colorScheme.onBackground)
                }
            },
            action = {
                IconButton(onClick = onRefresh, enabled = !state.loading && !state.busy && state.editIndex == null) {
                    AudioIcon(AudioIconAsset.Refresh, "Обновить результаты", Modifier.size(20.dp),
                        MaterialTheme.audioColors.mutedForeground)
                }
            },
        )
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            state.audio?.let { audio ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        AudioSectionHeading("АУДИОЗАПИСЬ") {
                            AudioBadge(statusLabel(audio.status),
                                style = if (audio.status == "FAILED") AudioBadgeStyle.Destructive else AudioBadgeStyle.Secondary)
                        }
                        Text(audio.name, style = MaterialTheme.typography.headlineMedium)
                        Text(recordingDate(audio.createdAt), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.audioColors.mutedForeground)
                    }
                }
            }
            state.uploadWarning?.let { warning ->
                item { AudioLibraryMessage("Файл загружен", warning) }
            }
            if (state.loading) item { AudioLibraryMessage("Загрузка", "Получаем результаты записи.", loading = true) }
            state.error?.let { message ->
                item { AudioLibraryMessage("Не удалось обновить", message, error = true, onRetry = onRefresh) }
            }
            if (state.audio != null) {
                item { ResultPlaybackCard(playback, onPlay, onSpeed, onSeek) }
                if (state.processing) {
                    item { AudioLibraryMessage(
                        "Запись обрабатывается",
                        if (state.error == null) "Текст, сводка и задачи появятся автоматически. Вы можете вернуться к записи позже."
                        else "Проверка приостановлена. Нажмите обновить, чтобы продолжить.",
                        loading = state.error == null,
                    ) }
                } else if (state.audio.status == "FAILED") {
                    item { AudioLibraryMessage("Ошибка обработки",
                        state.audio.errorMessage ?: "Не удалось обработать запись.", error = true) }
                }
                if (state.audio.resultAvailable) {
                    item { AudioCompactTabs(listOf("Текст", "Сводка", "Задачи"), tab, onTab) }
                    when (tab) {
                        0 -> {
                            state.transcriptError?.let { message ->
                                item { AudioLibraryMessage("Транскрипт недоступен", message, error = true, onRetry = onRefresh) }
                            }
                            if (state.segments.isEmpty() && state.transcriptError == null && !state.loading) {
                                item { AudioLibraryMessage("Текст отсутствует", "В результате нет сегментов транскрипта.") }
                            }
                            items(state.segments, key = { it.index }) { segment ->
                                ResultTranscriptCard(segment, playback.ready, !state.loading && !state.busy, onSeek, onEdit)
                            }
                        }
                        1 -> {
                            state.analysisError?.let { message ->
                                item { AudioLibraryMessage("Анализ недоступен", message, error = true, onRetry = onRefresh) }
                            }
                            state.analysis?.let { analysis ->
                                item { ResultSection("СВОДКА", listOfNotNull(analysis.summary)) }
                                item { ResultSection("ТЕМЫ", analysis.topics) }
                                item { ResultSection("КЛЮЧЕВЫЕ ПУНКТЫ", analysis.keyPoints, bulleted = true) }
                                item { ResultSection("РЕШЕНИЯ", analysis.decisions, bulleted = true) }
                            }
                        }
                        2 -> {
                            state.analysisError?.let { message ->
                                item { AudioLibraryMessage("Задачи недоступны", message, error = true, onRetry = onRefresh) }
                            }
                            state.analysis?.let { analysis ->
                                if (analysis.tasks.isEmpty()) item {
                                    AudioLibraryMessage("Задач нет", "В записи нет выделенных задач.")
                                }
                                items(analysis.tasks) { task ->
                                    ResultSection(task.assignee?.takeIf(String::isNotBlank) ?: "БЕЗ ИСПОЛНИТЕЛЯ",
                                        listOf(task.text))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (state.audio?.resultAvailable == true) {
            ResultExportActions(!state.loading && !state.busy && state.editIndex == null, onExport)
        }
    }
}

@Composable
private fun ResultPlaybackCard(
    playback: PlaybackState,
    onPlay: () -> Unit,
    onSpeed: () -> Unit,
    onSeek: (Int) -> Unit,
) {
    AudioCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioSectionHeading("ОРИГИНАЛ ЗАПИСИ")
            if (playback.ready) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AudioButton(if (playback.playing) "Пауза" else "Слушать", onPlay, modifier = Modifier.weight(1f))
                    AudioButton("${playback.speed}×", onSpeed, style = AudioButtonStyle.Outline)
                }
                Slider(
                    value = playback.position.toFloat().coerceIn(0f, playback.duration.toFloat().coerceAtLeast(1f)),
                    onValueChange = { onSeek(it.toInt()) },
                    valueRange = 0f..playback.duration.toFloat().coerceAtLeast(1f),
                    colors = SliderDefaults.colors(
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.audioColors.border,
                        inactiveTickColor = MaterialTheme.audioColors.border,
                    ),
                )
                Text(playbackTime(playback.position) + " / " + playbackTime(playback.duration),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.audioColors.mutedForeground)
            } else {
                Text(playback.error ?: "Подготовка оригинала…",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.audioColors.mutedForeground)
            }
        }
    }
}

@Composable
private fun ResultTranscriptCard(
    segment: TranscriptSegment,
    canSeek: Boolean,
    canEdit: Boolean,
    onSeek: (Int) -> Unit,
    onEdit: (TranscriptSegment) -> Unit,
) {
    AudioCard {
        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 16.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(segment.speaker?.takeIf(String::isNotBlank) ?: "Без спикера",
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
                AudioOverflowMenu("Сегмент ${segment.index + 1}",
                    listOf(AudioMenuAction("Редактировать", { onEdit(segment) })), enabled = canEdit)
            }
            Text(segment.text, modifier = Modifier.padding(end = 8.dp),
                style = MaterialTheme.typography.bodyMedium)
            segment.start?.takeIf { it.isFinite() && it >= 0 }?.let { seconds ->
                val position = (seconds * 1000).coerceAtMost(Int.MAX_VALUE.toDouble()).toInt()
                if (canSeek) {
                    AudioTextAction(playbackTime(position), { onSeek(position) }, Modifier.heightIn(min = 48.dp))
                } else {
                    Text(playbackTime(position), Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.audioColors.mutedForeground)
                }
            }
        }
    }
}

@Composable
private fun ResultSection(title: String, values: List<String>, bulleted: Boolean = false) {
    AudioCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AudioSectionHeading(title)
            if (values.isEmpty()) Text("Нет данных", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.audioColors.mutedForeground)
            values.forEach { value ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bulleted) Text("—", color = MaterialTheme.colorScheme.primary)
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ResultExportActions(enabled: Boolean, onExport: (Boolean) -> Unit) {
    HorizontalDivider(color = MaterialTheme.audioColors.border)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(16.dp)) {
        if (maxWidth < 328.dp || LocalDensity.current.fontScale > 1.2f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioButton("Экспорт", { onExport(false) }, enabled = enabled, modifier = Modifier.fillMaxWidth())
                AudioButton("Поделиться", { onExport(true) }, enabled = enabled,
                    style = AudioButtonStyle.Outline, modifier = Modifier.fillMaxWidth())
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioButton("Экспорт", { onExport(false) }, enabled = enabled, modifier = Modifier.weight(1f))
                AudioButton("Поделиться", { onExport(true) }, enabled = enabled,
                    style = AudioButtonStyle.Outline, modifier = Modifier.weight(1f))
            }
        }
    }
}
