package dev.alnoer.audiosaas.feature.upload

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UploadUiState {
    data object Idle : UploadUiState
    data object Uploading : UploadUiState
    data class Success(val audioId: String, val warning: String? = null) : UploadUiState
    data class Failure(val message: String) : UploadUiState
}

@HiltViewModel
class UploadViewModel internal constructor(
    private val uploadFile: UploadFileUseCase,
    private val scope: kotlinx.coroutines.CoroutineScope? = null,
) : ViewModel() {
    @Inject
    constructor(uploadFile: UploadFileUseCase) : this(uploadFile, null)
    private val _uiState = MutableStateFlow<UploadUiState>(UploadUiState.Idle)
    val uiState: StateFlow<UploadUiState> = _uiState.asStateFlow()

    fun upload(uri: String) {
        if (_uiState.value == UploadUiState.Uploading) return

        _uiState.value = UploadUiState.Uploading
        (scope ?: viewModelScope).launch {
            try {
                val receipt = uploadFile(uri)
                _uiState.value = UploadUiState.Success(receipt.id, receipt.localWarning)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                _uiState.value = UploadUiState.Failure(
                    exception.message ?: "Не удалось загрузить файл.",
                )
            }
        }
    }
}
