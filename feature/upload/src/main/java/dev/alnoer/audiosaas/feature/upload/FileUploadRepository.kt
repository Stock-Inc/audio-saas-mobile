package dev.alnoer.audiosaas.feature.upload

import java.io.InputStream
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class UploadFile(
    val name: String,
    val contentType: String,
    val size: Long?,
    val localUri: String? = null,
    val openStream: () -> InputStream,
)

interface UploadFileReader {
    fun read(uri: String): UploadFile
}

interface FileUploadRepository {
    suspend fun upload(file: UploadFile): String
}

class UploadFileUseCase @Inject constructor(
    private val fileReader: UploadFileReader,
    private val repository: FileUploadRepository,
    private val localSources: dev.alnoer.audiosaas.library.LocalAudioSources? = null,
) {
    suspend operator fun invoke(uri: String) = withContext(Dispatchers.IO) {
        upload(fileReader.read(uri).copy(localUri = uri))
    }

    suspend operator fun invoke(file: UploadFile) = withContext(Dispatchers.IO) {
        upload(file)
    }

    private suspend fun upload(file: UploadFile): UploadReceipt {
        val owner = localSources?.owner()
        val id = repository.upload(file)
        var warning: String? = null
        if (owner != null && file.localUri != null) {
            try {
                localSources.save(owner, id, android.net.Uri.parse(file.localUri))
            } catch (exception: kotlinx.coroutines.CancellationException) { throw exception
            } catch (_: Exception) {
                warning = "Файл загружен, но сохранить локальный оригинал не удалось."
            }
        }
        return UploadReceipt(id, warning)
    }
}

data class UploadReceipt(val id: String, val localWarning: String?)
