package dev.alnoer.audiosaas.feature.recordings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.alnoer.audiosaas.core.designsystem.component.*
import dev.alnoer.audiosaas.core.designsystem.theme.AudioSaaSTheme

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun ResultComponentsPreview() {
    AudioSaaSTheme {
        Surface {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AudioPageTitle("Интервью с пользователем")
                AudioCompactTabs(listOf("Текст", "Сводка", "Задачи"), 0, {})
                AudioCard {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("00:05 · СПИКЕР 1", style = MaterialTheme.typography.labelSmall)
                        Text("Добрый день, это тестовая расшифровка.", style = MaterialTheme.typography.bodyMedium)
                        AudioTextAction("РЕДАКТИРОВАТЬ", onClick = {})
                    }
                }
                AudioTextField("Исправленный текст сегмента.\nВторая строка.", {}, "Текст", singleLine = false)
                AudioLibraryRow("Встреча по запуску", "Удалено: 29 нояб. 2026\nВосстановить до: 29 дек. 2026",
                    onClick = {}, selected = true, subtitleMaxLines = 4)
                AudioButton("Экспорт", {}, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
