package dev.alnoer.audiosaas.feature.recordings

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import dev.alnoer.audiosaas.core.designsystem.component.*
import dev.alnoer.audiosaas.library.*

@Composable
fun ResultScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val model: ResultViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val playback by model.player.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var exportMenu by rememberSaveable { mutableStateOf(false) }
    var share by rememberSaveable { mutableStateOf(false) }
    var formatName by rememberSaveable { mutableStateOf(ExportFormat.TXT.name) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            model.export(ExportFormat.valueOf(formatName), result.data?.data, false) {}
        }
    }

    fun closeEditor() {
        if (model.dirty) discard = true else model.closeEditor()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { model.player.pause() }
    DisposableEffect(model.player, context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { model.player.pause() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { model.player.pause(); context.unregisterReceiver(receiver) }
    }
    BackHandler(state.editIndex != null) { if (!state.busy) closeEditor() }

    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        AudioTopBar(title = "Результаты", showBrand = false,
            navigationIcon = { AudioTextAction("НАЗАД", onClick = onBack) },
            action = { AudioTextAction("ОБНОВИТЬ", onClick = model::refresh) })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.loading) item { AudioLibraryMessage("Загрузка", "Получаем результаты.", loading = true) }
            state.audio?.let { audio ->
                item { AudioPageTitle(audio.name) }
                item { AudioBadge(statusLabel(audio.status)) }
                audio.errorMessage?.let { item { AudioLibraryMessage("Ошибка обработки", it, error = true) } }
            }
            state.error?.let { item { AudioLibraryMessage("Не удалось выполнить запрос", it, error = true, onRetry = model::refresh) } }
            item {
                AudioCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (playback.ready) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                AudioButton(if (playback.playing) "Пауза" else "Слушать", model.player::toggle)
                                AudioButton("${playback.speed}×", model.player::speed, style = AudioButtonStyle.Outline)
                            }
                            Slider(value = playback.position.toFloat().coerceIn(0f, playback.duration.toFloat().coerceAtLeast(1f)),
                                onValueChange = { model.player.seek(it.toInt()) },
                                valueRange = 0f..playback.duration.toFloat().coerceAtLeast(1f))
                            Text(playbackTime(playback.position) + " / " + playbackTime(playback.duration),
                                style = MaterialTheme.typography.bodySmall)
                        } else Text(playback.error ?: "Подготовка оригинала…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            item { AudioCompactTabs(listOf("Текст", "Сводка", "Задачи"), tab, { tab = it }) }
            when (tab) {
                0 -> {
                    state.transcriptError?.let { item { AudioLibraryMessage("Транскрипт недоступен", it, onRetry = model::refresh) } }
                    if (state.segments.isEmpty() && state.transcriptError == null && !state.loading)
                        item { AudioLibraryMessage("Текст отсутствует", "В результате нет сегментов транскрипта.") }
                    items(state.segments, key = { it.index }) { segment ->
                        AudioCard {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    segment.start?.takeIf { it.isFinite() && it >= 0 }?.let { seconds ->
                                        val position = (seconds * 1000).coerceAtMost(Int.MAX_VALUE.toDouble()).toInt()
                                        if (playback.ready) AudioTextAction(playbackTime(position), onClick = { model.player.seek(position) })
                                        else Text(playbackTime(position), style = MaterialTheme.typography.labelSmall)
                                    }
                                    Text(segment.speaker ?: "Без спикера", style = MaterialTheme.typography.labelSmall)
                                }
                                Text(segment.text, style = MaterialTheme.typography.bodyMedium)
                                AudioTextAction("РЕДАКТИРОВАТЬ", onClick = { model.edit(segment) })
                            }
                        }
                    }
                }
                1 -> {
                    state.analysisError?.let { item { AudioLibraryMessage("Анализ недоступен", it, onRetry = model::refresh) } }
                    state.analysis?.let { analysis ->
                        item { ResultSection("СВОДКА", listOfNotNull(analysis.summary)) }
                        item { ResultSection("ТЕМЫ", analysis.topics) }
                        item { ResultSection("КЛЮЧЕВЫЕ ПУНКТЫ", analysis.keyPoints) }
                        item { ResultSection("РЕШЕНИЯ", analysis.decisions) }
                    }
                }
                2 -> {
                    state.analysisError?.let { item { AudioLibraryMessage("Задачи недоступны", it, onRetry = model::refresh) } }
                    state.analysis?.let { analysis ->
                        if (analysis.tasks.isEmpty()) item { AudioLibraryMessage("Задач нет", "В результате нет выделенных задач.") }
                        items(analysis.tasks) { task ->
                            ResultSection(task.assignee?.takeIf(String::isNotBlank) ?: "БЕЗ ИСПОЛНИТЕЛЯ", listOf(task.text))
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AudioButton("Экспорт", { share = false; exportMenu = true }, enabled = !state.busy && state.audio?.resultAvailable == true, modifier = Modifier.weight(1f))
            AudioButton("Поделиться", { share = true; exportMenu = true }, enabled = !state.busy && state.audio?.resultAvailable == true,
                style = AudioButtonStyle.Outline, modifier = Modifier.weight(1f))
        }
    }

    if (exportMenu) Dialog(onDismissRequest = { exportMenu = false }) {
        AudioCard {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Формат экспорта", style = MaterialTheme.typography.headlineMedium)
                ExportFormat.entries.forEach { format ->
                    AudioButton(format.extension.uppercase(), {
                        exportMenu = false
                        formatName = format.name
                        if (share) model.export(format, null, true) { context.startActivity(it) }
                        else saveFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(format.mimeType).putExtra(Intent.EXTRA_TITLE, "transcript.${format.extension}"))
                    }, modifier = Modifier.fillMaxWidth(), style = AudioButtonStyle.Outline)
                }
            }
        }
    }
    if (state.editIndex != null) Dialog(onDismissRequest = { if (!state.busy) closeEditor() }) {
        AudioCard {
            Column(Modifier.imePadding().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("Редактор транскрипта", style = MaterialTheme.typography.headlineMedium)
                AudioTextField(state.editSpeaker, model::speaker, "Имя спикера", enabled = !state.busy, label = "СПИКЕР")
                AudioTextField(state.editText, model::text, "Текст сегмента", enabled = !state.busy, label = "ТЕКСТ", singleLine = false)
                state.editError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                AudioButton(if (state.busy) "Сохранение…" else "Сохранить", model::save, enabled = !state.busy, modifier = Modifier.fillMaxWidth())
                AudioButton("Закрыть", { closeEditor() }, enabled = !state.busy, style = AudioButtonStyle.Outline)
            }
        }
    }
    if (discard) AudioConfirmationDialog("Сбросить правки?", "Несохранённые изменения текста и имени спикера будут потеряны.",
        "Сбросить", { discard = false; model.closeEditor() }, { discard = false }, destructive = true)
}

@Composable
private fun ResultSection(title: String, values: List<String>) {
    AudioCard {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AudioSectionHeading(title)
            if (values.isEmpty()) Text("Нет данных", style = MaterialTheme.typography.bodyMedium)
            values.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
