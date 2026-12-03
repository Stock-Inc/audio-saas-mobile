package dev.alnoer.audiosaas.feature.recordings

import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.media.AudioManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.*
import dev.alnoer.audiosaas.core.designsystem.component.*
import dev.alnoer.audiosaas.library.*

@Composable
fun ResultScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val model: ResultViewModel = hiltViewModel()
    val state by model.state.collectAsStateWithLifecycle()
    val playback by model.player.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var exportMenu by rememberSaveable { mutableStateOf(false) }
    var share by rememberSaveable { mutableStateOf(false) }
    var formatName by rememberSaveable { mutableStateOf(ExportFormat.TXT.name) }
    var discard by rememberSaveable { mutableStateOf(false) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            model.export(ExportFormat.valueOf(formatName), result.data?.data, false) {}
        }
    }
    fun closeEditor() {
        if (model.dirty) discard = true else model.closeEditor()
    }
    LifecycleResumeEffect(model) {
        model.resume()
        onPauseOrDispose { model.pause() }
    }
    DisposableEffect(model.player, context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { model.player.pause() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { model.player.pause(); context.unregisterReceiver(receiver) }
    }
    BackHandler(state.editIndex != null) { if (!state.busy) closeEditor() }
    ResultContent(
        state = state,
        playback = playback,
        tab = tab,
        onTab = { tab = it },
        onBack = onBack,
        onRefresh = model::refresh,
        onPlay = model.player::toggle,
        onSpeed = model.player::speed,
        onSeek = model.player::seek,
        onEdit = model::edit,
        onExport = { share = it; exportMenu = true },
        modifier = modifier,
    )

    if (exportMenu) Dialog(onDismissRequest = { exportMenu = false }) {
        ResultExportContent(
            onFormat = { format ->
                exportMenu = false
                formatName = format.name
                if (share) model.export(format, null, true) { context.startActivity(it) }
                else saveFile.launch(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType(format.mimeType).putExtra(Intent.EXTRA_TITLE, "transcript.${format.extension}"))
            },
            onDismiss = { exportMenu = false },
        )
    }
    if (state.editIndex != null) Dialog(onDismissRequest = { if (!state.busy) closeEditor() }) {
        Box(Modifier.imePadding()) {
            ResultEditorContent(state, model::speaker, model::text, model::save, ::closeEditor)
        }
    }
    if (discard) AudioConfirmationDialog("Сбросить правки?", "Несохранённые изменения текста и имени спикера будут потеряны.",
        "Сбросить", { discard = false; model.closeEditor() }, { discard = false }, destructive = true)
}
