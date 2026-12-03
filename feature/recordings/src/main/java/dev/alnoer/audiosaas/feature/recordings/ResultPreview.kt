package dev.alnoer.audiosaas.feature.recordings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.alnoer.audiosaas.core.designsystem.theme.AudioSaaSTheme
import dev.alnoer.audiosaas.library.*

private val previewAudio = AudioFile(
    "preview", "Интервью с пользователем о новом продукте", "COMPLETED", null, emptyList(),
    4_800_000, "2026-12-03T10:30:00Z", null, "interview.webm", resultAvailable = true,
)
private val previewResult = ResultState(
    audio = previewAudio,
    segments = listOf(
        TranscriptSegment(0, "Расскажите, как вы обычно готовитесь к встречам и сохраняете важные решения.",
            "Анна · Исследователь", 5.0, 14.0),
        TranscriptSegment(1, "Я записываю разговор, а потом переслушиваю его. Было бы удобно сразу видеть краткую сводку и список задач.",
            "Александр · Участник интервью", 14.0, 28.0),
    ),
    analysis = AudioResult(
        "Участник хочет быстрее находить решения и задачи после встреч.",
        listOf("Подготовка к встречам", "Поиск по записям"),
        listOf("Ручной разбор занимает много времени.", "Важные решения теряются в длинных записях."),
        listOf("Проверить сценарий автоматической сводки."),
        listOf(AudioTask("Подготовить прототип сводки и обсудить его на следующей встрече.", "Анна")),
    ),
    loading = false,
)

@Composable
private fun ResultPreviewContent(state: ResultState = previewResult, tab: Int = 0, local: Boolean = true) {
    AudioSaaSTheme {
        Surface {
            ResultContent(state, if (local) PlaybackState(ready = true, position = 14_000, duration = 180_000)
                else PlaybackState(error = "Оригинал недоступен на устройстве"),
                tab, {}, {}, {}, {}, {}, {}, {}, {})
        }
    }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ResultTranscriptPreview() { ResultPreviewContent() }

@Preview(widthDp = 320, heightDp = 800, fontScale = 1.5f)
@Composable
private fun ResultLargeTextPreview() { ResultPreviewContent() }

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ResultSummaryPreview() { ResultPreviewContent(tab = 1) }

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ResultTasksPreview() { ResultPreviewContent(tab = 2) }

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ResultProcessingPreview() {
    ResultPreviewContent(previewResult.copy(audio = previewAudio.copy(status = "PROCESSING", resultAvailable = false),
        segments = emptyList(), analysis = null))
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ResultFailurePreview() {
    ResultPreviewContent(previewResult.copy(audio = previewAudio.copy(status = "FAILED", resultAvailable = false,
        errorMessage = "Не удалось распознать речь. Попробуйте загрузить другой файл.")), local = false)
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ResultMissingAudioPreview() { ResultPreviewContent(local = false) }

@Preview(widthDp = 320)
@Composable
private fun ResultEditorPreview() {
    AudioSaaSTheme {
        Surface {
            ResultEditorContent(previewResult.copy(editIndex = 0, editSpeaker = "Анна",
                editText = previewResult.segments.first().text), {}, {}, {}, {})
        }
    }
}

@Preview(widthDp = 320)
@Composable
private fun ResultExportPreview() {
    AudioSaaSTheme { Surface { ResultExportContent({}, {}) } }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun TrashPreview() {
    AudioSaaSTheme {
        Surface {
            TrashContent(TrashState(
                items = listOf(TrashedAudio(previewAudio, "2026-12-01T10:30:00Z", "2026-12-31T10:30:00Z")),
                selected = setOf("preview"), loading = false,
            ), {}, {}, {}, {})
        }
    }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun RecordingDetailsPreview() {
    AudioSaaSTheme {
        Surface {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                RecordingDetailsContent(LibraryState(audio = listOf(previewAudio), loading = false),
                    {}, {}, {}, {}, {})
            }
        }
    }
}
