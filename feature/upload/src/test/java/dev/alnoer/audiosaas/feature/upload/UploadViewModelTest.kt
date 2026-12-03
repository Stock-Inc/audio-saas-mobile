package dev.alnoer.audiosaas.feature.upload

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class UploadViewModelTest {
    @Test
    fun successfulUploadExposesBackendIdAndFailuresStayRetryable() = runBlocking {
        var fail = true
        val repository = object : FileUploadRepository {
            override suspend fun upload(file: UploadFile): String {
                if (fail) error("Offline")
                return "backend-id"
            }
        }
        val reader = object : UploadFileReader {
            override fun read(uri: String) = UploadFile("test.webm", "audio/webm", 1,
                openStream = { byteArrayOf(1).inputStream() })
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val model = UploadViewModel(UploadFileUseCase(reader, repository), scope)
            model.upload("content://audio")
            withTimeout(5000.milliseconds) { model.uiState.first { it is UploadUiState.Failure } }
            assertEquals("Offline", (model.uiState.value as UploadUiState.Failure).message)
            fail = false
            model.upload("content://audio")
            val success = withTimeout(5000.milliseconds) { model.uiState.first { it is UploadUiState.Success } }
            assertEquals("backend-id", (success as UploadUiState.Success).audioId)
            assertNull(success.warning)
        } finally { scope.cancel() }
    }

    @Test
    fun duplicateUploadDoesNotSendAnotherRequest() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        var attempts = 0
        val repository = object : FileUploadRepository {
            override suspend fun upload(file: UploadFile): String {
                attempts++
                gate.await()
                return "backend-id"
            }
        }
        val reader = object : UploadFileReader {
            override fun read(uri: String) = UploadFile("test.webm", "audio/webm", 1,
                openStream = { byteArrayOf(1).inputStream() })
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val model = UploadViewModel(UploadFileUseCase(reader, repository), scope)
            model.upload("content://audio")
            model.upload("content://audio")
            gate.complete(Unit)
            withTimeout(5000.milliseconds) { model.uiState.first { it is UploadUiState.Success } }
            assertEquals(1, attempts)
        } finally { scope.cancel() }
    }
}
