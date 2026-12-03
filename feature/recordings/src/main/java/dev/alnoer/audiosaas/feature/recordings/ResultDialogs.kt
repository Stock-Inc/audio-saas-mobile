package dev.alnoer.audiosaas.feature.recordings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.alnoer.audiosaas.core.designsystem.component.*
import dev.alnoer.audiosaas.core.designsystem.theme.audioColors
import dev.alnoer.audiosaas.library.ExportFormat

@Composable
internal fun ResultExportContent(onFormat: (ExportFormat) -> Unit, onDismiss: () -> Unit) {
    AudioCard {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AudioSectionHeading("ЭКСПОРТ")
            Text("Формат файла", style = MaterialTheme.typography.headlineMedium)
            Text("Выберите формат для сохранения или отправки.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.audioColors.mutedForeground)
            ExportFormat.entries.forEach { format ->
                AudioButton(format.extension.uppercase(), { onFormat(format) },
                    modifier = Modifier.fillMaxWidth(), style = AudioButtonStyle.Outline)
            }
            AudioButton("Отмена", onDismiss, modifier = Modifier.fillMaxWidth(), style = AudioButtonStyle.Ghost)
        }
    }
}

@Composable
internal fun ResultEditorContent(
    state: ResultState,
    onSpeaker: (String) -> Unit,
    onText: (String) -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    AudioCard {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            AudioSectionHeading("ТРАНСКРИПТ")
            Text("Редактировать сегмент", style = MaterialTheme.typography.headlineMedium)
            AudioTextField(state.editSpeaker, onSpeaker, "Имя спикера",
                enabled = !state.busy, label = "СПИКЕР")
            AudioTextField(state.editText, onText, "Текст сегмента",
                enabled = !state.busy, label = "ТЕКСТ", singleLine = false)
            state.editError?.let { Text(it, color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall) }
            AudioButton(if (state.busy) "Сохранение…" else "Сохранить", onSave,
                enabled = !state.busy, modifier = Modifier.fillMaxWidth())
            AudioButton("Отмена", onClose, enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(), style = AudioButtonStyle.Outline)
        }
    }
}
