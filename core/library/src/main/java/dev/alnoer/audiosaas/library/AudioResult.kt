package dev.alnoer.audiosaas.library

data class TrashedAudio(val audio: AudioFile, val deletedAt: String, val expiresAt: String)
data class TranscriptSegment(val index: Int, val text: String, val speaker: String?, val start: Double?, val end: Double?)
data class SegmentEdit(val index: Int, val text: String, val speaker: String?)
data class AudioTask(val text: String, val assignee: String?)
data class AudioResult(
    val summary: String?,
    val topics: List<String>,
    val keyPoints: List<String>,
    val decisions: List<String>,
    val tasks: List<AudioTask>,
)
data class LibraryUser(val id: String, val username: String?, val email: String?)
enum class ExportFormat(val extension: String, val mimeType: String) {
    TXT("txt", "text/plain"), SRT("srt", "application/x-subrip"),
    VTT("vtt", "text/vtt"), JSON("json", "application/json"),
}

fun validatedTitle(value: String): String = value.trim().also {
    require(it.length in 1..255) { "Название должно содержать от 1 до 255 символов." }
}

fun validateAudioIds(ids: Set<String>) {
    require(ids.size in 1..100) { "Выберите от 1 до 100 записей." }
}
