package dev.alnoer.audiosaas.feature.recordings

import dev.alnoer.audiosaas.library.AudioFile
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ResultPollingTest {
    private val audio = AudioFile("audio", "Meeting", "PROCESSING", null, emptyList(), 42, "today", null)
    private val processing = ResultState(
        audio = audio,
        loading = false,
    )

    @Test
    fun pollingRequiresProcessingWithoutErrorLoadingOrEditing() {
        assertTrue(processing.shouldPoll)
        assertFalse(ResultState().shouldPoll)
        assertFalse(processing.copy(error = "Offline").shouldPoll)
        assertFalse(processing.copy(loading = true).shouldPoll)
        assertFalse(processing.copy(busy = true).shouldPoll)
        assertFalse(processing.copy(editIndex = 0).shouldPoll)
        assertFalse(processing.copy(audio = audio.copy(resultAvailable = true)).shouldPoll)
        assertFalse(processing.copy(audio = audio.copy(status = "FAILED")).shouldPoll)
    }

    @Test
    fun completionOrRequestFailureStopsPollingAfterOneCheck() = runBlocking {
        for (next in listOf(
            processing.copy(audio = audio.copy(status = "COMPLETED", resultAvailable = true)),
            processing.copy(error = "Offline"),
            processing.copy(audio = audio.copy(status = "FAILED")),
        )) {
            var state = processing
            var requests = 0
            withTimeout(7000) {
                pollProcessingResult({ state.shouldPoll }) {
                    requests++
                    state = next
                }
            }
            assertEquals(1, requests)
        }
    }

    @Test
    fun leavingScreenCancelsPendingCheckAndReadyStateDoesNotCheck() = runBlocking {
        var requests = 0
        val job = launch { pollProcessingResult({ true }) { requests++ } }
        delay(50)
        job.cancelAndJoin()
        pollProcessingResult({ false }) { requests++ }
        assertEquals(0, requests)
    }
}
