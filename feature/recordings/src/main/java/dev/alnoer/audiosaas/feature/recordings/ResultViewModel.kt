package dev.alnoer.audiosaas.feature.recordings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.alnoer.audiosaas.library.*
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class ResultState(
    val audio: AudioFile? = null,
    val segments: List<TranscriptSegment> = emptyList(),
    val analysis: AudioResult? = null,
    val loading: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
    val transcriptError: String? = null,
    val analysisError: String? = null,
    val editIndex: Int? = null,
    val editText: String = "",
    val editSpeaker: String = "",
    val editError: String? = null,
    val uploadWarning: String? = null,
) {
    val processing: Boolean get() = audio?.let { !it.resultAvailable && it.status != "FAILED" } == true
    val shouldPoll: Boolean get() = processing && !loading && !busy && editIndex == null && error == null
}

@HiltViewModel
internal class ResultViewModel @Inject constructor(
    private val repository: LibraryRepository,
    private val local: LocalAudioSources,
    private val saved: SavedStateHandle,
    @ApplicationContext private val context: Context,
    val player: LocalAudioPlayer,
) : ViewModel() {
    private val id: String = checkNotNull(saved["audioId"])
    private val mutable = MutableStateFlow(ResultState(uploadWarning = saved["uploadWarning"]))
    val state = mutable.asStateFlow()
    private var load: Job? = null
    private var resumed = false
    val dirty: Boolean get() = state.value.segments.find { it.index == state.value.editIndex }?.let {
        it.text != state.value.editText || it.speaker.orEmpty() != state.value.editSpeaker
    } ?: false

    init {
        viewModelScope.launch {
            while (isActive) { delay(250); player.tick() }
        }
    }

    fun resume() {
        resumed = true
        refresh()
    }

    fun pause() {
        resumed = false
        load?.cancel()
        player.pause()
    }

    fun refresh() {
        if (state.value.busy || state.value.editIndex != null) return
        load?.cancel()
        load = viewModelScope.launch {
            loadResult(silent = false)
            pollProcessingResult({ resumed && state.value.shouldPoll }) {
                loadResult(silent = true)
            }
        }
    }

    private suspend fun loadResult(silent: Boolean) {
        if (!silent) mutable.value = state.value.copy(loading = true, error = null)
        try {
            val audio = repository.audioFile(id)
            mutable.value = state.value.copy(audio = audio, loading = !silent || audio.resultAvailable)
            if (!silent) {
                try { player.prepare(local.uri(id)) }
                catch (e: CancellationException) { throw e
                } catch (_: Exception) { player.prepare(null) }
            }
            if (!audio.resultAvailable) {
                mutable.value = state.value.copy(segments = emptyList(), analysis = null,
                    transcriptError = null, analysisError = null)
                return
            }
            try {
                mutable.value = state.value.copy(segments = repository.transcript(id), transcriptError = null)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                mutable.value = state.value.copy(transcriptError = e.message ?: "Не удалось получить транскрипт.")
            }
            try {
                mutable.value = state.value.copy(analysis = repository.result(id), analysisError = null)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                mutable.value = state.value.copy(analysisError = e.message ?: "Не удалось получить анализ.")
            }
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            mutable.value = state.value.copy(error = e.message ?: "Не удалось получить запись.")
        } finally {
            if (currentCoroutineContext().isActive) mutable.value = state.value.copy(loading = false)
        }
    }

    fun edit(segment: TranscriptSegment) {
        mutable.value = state.value.copy(editIndex = segment.index, editText = segment.text,
            editSpeaker = segment.speaker.orEmpty(), editError = null)
    }
    fun text(value: String) { mutable.value = state.value.copy(editText = value.take(10000)) }
    fun speaker(value: String) { mutable.value = state.value.copy(editSpeaker = value.take(255)) }
    fun closeEditor() { if (!state.value.busy) mutable.value = state.value.copy(editIndex = null, editError = null) }
    fun save() {
        val current = state.value
        val index = current.editIndex ?: return
        if (current.busy) return
        viewModelScope.launch {
            mutable.value = state.value.copy(busy = true, editError = null)
            try {
                val updated = repository.editTranscript(id, listOf(SegmentEdit(index, current.editText, current.editSpeaker)))
                mutable.value = state.value.copy(segments = updated, busy = false, editIndex = null)
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { mutable.value = state.value.copy(busy = false, editError = e.message) }
        }
    }

    fun export(format: ExportFormat, destination: Uri?, share: Boolean, onShare: (Intent) -> Unit) {
        if (state.value.busy || state.value.editIndex != null || (!share && destination == null)) return
        viewModelScope.launch {
            mutable.value = state.value.copy(busy = true, error = null)
            try {
                val bytes = repository.export(id, format)
                val intent = withContext(Dispatchers.IO) {
                    if (share) {
                        val directory = File(context.cacheDir, "result-exports").apply { check(isDirectory || mkdirs()) }
                        directory.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000 }?.forEach { it.delete() }
                        val file = File.createTempFile("result-", "." + format.extension, directory)
                        file.writeBytes(bytes)
                        val uri = FileProvider.getUriForFile(context, context.packageName + ".results", file)
                        Intent(Intent.ACTION_SEND).setType(format.mimeType).putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .apply { clipData = android.content.ClipData.newRawUri("Результат", uri) }
                    } else {
                        checkNotNull(context.contentResolver.openOutputStream(checkNotNull(destination), "wt")) {
                            "Не удалось открыть файл для сохранения."
                        }.use { it.write(bytes) }
                        null
                    }
                }
                mutable.value = state.value.copy(busy = false)
                if (intent != null) onShare(Intent.createChooser(intent, "Поделиться результатом"))
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { mutable.value = state.value.copy(busy = false, error = e.message ?: "Не удалось экспортировать.") }
        }
    }

    override fun onCleared() { player.release() }
}
