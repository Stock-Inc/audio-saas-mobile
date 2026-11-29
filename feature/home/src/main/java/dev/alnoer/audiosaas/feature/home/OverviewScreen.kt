package dev.alnoer.audiosaas.feature.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.*
import dev.alnoer.audiosaas.core.designsystem.component.*
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

@Composable
fun OverviewScreen(
    onDestinationSelected: (AudioDestination) -> Unit,
    onRecordingSelected: (String) -> Unit,
    onNewRecording: () -> Unit,
    onRecordVoice: () -> Unit,
    onViewAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val model: OverviewViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }
    AudioMainScaffold(AudioDestination.Overview, onDestinationSelected, modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { AudioPageTitle("Обзор") }
            state.user?.let { user -> item {
                Text(listOfNotNull(user.username, user.email).distinct().joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall)
            } }
            item { AudioRecordingSourceButton(onChooseFile = onNewRecording, onRecordVoice = onRecordVoice, modifier = Modifier.fillMaxWidth()) }
            if (state.loading) item { AudioLibraryMessage("Загрузка", "Получаем аудиотеку.", loading = true) }
            state.error?.let { item { AudioLibraryMessage("Не удалось загрузить", it, error = true, onRetry = model::refresh) } }
            if (!state.loading && state.error == null) {
                item {
                    AudioCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AudioSectionHeading("ЗАПИСЕЙ ЗА ЭТОТ МЕСЯЦ")
                            val month = YearMonth.now()
                            val count = state.audio.count {
                                try { YearMonth.from(Instant.parse(it.createdAt).atZone(ZoneId.systemDefault())) == month }
                                catch (_: java.time.DateTimeException) { false }
                            }
                            Text(count.toString(), style = MaterialTheme.typography.headlineLarge)
                        }
                    }
                }
                item { AudioSectionHeading("НЕДАВНИЕ ЗАПИСИ") { AudioTextAction("ВСЕ", onClick = onViewAll) } }
                if (state.audio.isEmpty()) item { AudioLibraryMessage("Записей пока нет", "Выберите файл или запишите голос.") }
                items(state.audio.take(5), key = { it.id }) { audio ->
                    AudioLibraryRow(title = audio.name, subtitle = audio.folder?.name ?: "Без папки",
                        status = when (audio.status) {
                            "COMPLETED" -> "ГОТОВО"
                            "FAILED" -> "ОШИБКА"
                            else -> "ОБРАБОТКА"
                        }, failed = audio.status == "FAILED", onClick = { onRecordingSelected(audio.id) })
                }
            }
        }
    }
}
