package dev.alnoer.audiosaas.feature.recordings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import dev.alnoer.audiosaas.core.designsystem.theme.audioColors
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.alnoer.audiosaas.core.designsystem.component.*
import dev.alnoer.audiosaas.library.*
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class TrashState(
    val items: List<TrashedAudio> = emptyList(),
    val selected: Set<String> = emptySet(),
    val loading: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
internal class TrashViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val local: LocalAudioSources,
) : ViewModel() {
    private val mutable = MutableStateFlow(TrashState())
    val state = mutable.asStateFlow()
    private var load: Job? = null

    fun refresh() {
        if (mutable.value.busy) return
        load?.cancel()
        load = viewModelScope.launch {
            mutable.value = mutable.value.copy(loading = true, error = null)
            try {
                val items = repository.trash()
                local.expire(items)
                val available = items.filter { Instant.parse(it.expiresAt) > Instant.now() }
                mutable.value = mutable.value.copy(items = available, loading = false,
                    selected = mutable.value.selected.intersect(available.map { it.audio.id }.toSet()))
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(loading = false, error = e.message)
            }
        }
    }

    fun toggle(id: String) {
        if (mutable.value.busy) return
        val selected = mutable.value.selected
        if (id !in selected && selected.size == 100) {
            mutable.value = mutable.value.copy(error = "Можно выбрать не больше 100 записей.")
        } else mutable.value = mutable.value.copy(selected = if (id in selected) selected - id else selected + id)
    }

    fun restore(ids: Set<String>) {
        if (mutable.value.busy || ids.isEmpty()) return
        load?.cancel()
        viewModelScope.launch {
            mutable.value = mutable.value.copy(busy = true, error = null)
            try {
                if (ids.size == 1) repository.restore(ids.single()) else repository.restoreMany(ids)
                mutable.value = mutable.value.copy(busy = false, selected = emptySet())
                refresh()
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                mutable.value = mutable.value.copy(busy = false, error = e.message)
            }
        }
    }
}

@Composable
fun TrashScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val model: TrashViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { model.refresh() }
    TrashContent(state, onBack, model::refresh, model::toggle, { model.restore(state.selected) }, modifier)
}

@Composable
internal fun TrashContent(
    state: TrashState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onToggle: (String) -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        AudioTopBar(title = "Корзина", showBrand = false,
            navigationIcon = {
                IconButton(onClick = onBack) {
                    AudioIcon(AudioIconAsset.ArrowLeft, "Назад", Modifier.size(20.dp), MaterialTheme.colorScheme.onBackground)
                }
            },
            action = {
                IconButton(onClick = onRefresh, enabled = !state.busy && !state.loading) {
                    AudioIcon(AudioIconAsset.Refresh, "Обновить корзину", Modifier.size(20.dp), MaterialTheme.audioColors.mutedForeground)
                }
            })
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { AudioPageTitle("Корзина") }
            item { Text("Записи хранятся 30 дней после удаления. Затем сервер удалит их окончательно.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.audioColors.mutedForeground) }
            item { AudioSectionHeading("УДАЛЁННЫЕ ЗАПИСИ") }
            if (state.loading) item { AudioLibraryMessage("Загрузка", "Получаем корзину.", loading = true) }
            state.error?.let { item { AudioLibraryMessage("Не удалось выполнить запрос", it, error = true, onRetry = onRefresh) } }
            if (!state.loading && state.items.isEmpty() && state.error == null) item {
                AudioLibraryMessage("Корзина пуста", "Удалённые записи появятся здесь.")
            }
            items(state.items, key = { it.audio.id }) { entry ->
                AudioLibraryRow(
                    title = entry.audio.name,
                    subtitle = "Удалено: " + recordingDate(entry.deletedAt) + "\nВосстановить до: " + recordingDate(entry.expiresAt),
                    subtitleMaxLines = 4,
                    selected = entry.audio.id in state.selected,
                    enabled = !state.busy,
                    onClick = { onToggle(entry.audio.id) },
                )
            }
        }
        if (state.selected.isNotEmpty()) AudioCard {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AudioSectionHeading("ВЫБРАНО: ${state.selected.size} / 100")
                AudioButton(if (state.busy) "Восстановление…" else "Восстановить выбранные",
                    onRestore, enabled = !state.busy && !state.loading, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
