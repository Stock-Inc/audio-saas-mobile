package dev.alnoer.audiosaas.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.alnoer.audiosaas.library.*
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class OverviewState(
    val audio: List<AudioFile> = emptyList(),
    val user: LibraryUser? = null,
    val loading: Boolean = true,
    val error: String? = null,
)

@HiltViewModel
internal class OverviewViewModel @Inject constructor(private val repository: LibraryRepository) : ViewModel() {
    private val mutable = MutableStateFlow(OverviewState())
    val state = mutable.asStateFlow()
    private var load: Job? = null
    fun refresh() {
        load?.cancel()
        load = viewModelScope.launch {
            mutable.value = state.value.copy(loading = true, error = null)
            try {
                val user = repository.currentUser()
                val audio = repository.audio()
                mutable.value = OverviewState(audio, user, loading = false)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { mutable.value = state.value.copy(loading = false, error = e.message) }
        }
    }
}
