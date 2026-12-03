package dev.alnoer.audiosaas.feature.recordings

import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

internal suspend fun pollProcessingResult(shouldPoll: () -> Boolean, refresh: suspend () -> Unit) {
    while (shouldPoll()) {
        delay(5_000.milliseconds)
        if (shouldPoll()) refresh()
    }
}
