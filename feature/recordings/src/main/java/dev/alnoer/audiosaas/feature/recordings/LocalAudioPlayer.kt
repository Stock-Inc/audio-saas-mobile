package dev.alnoer.audiosaas.feature.recordings

import android.content.Context
import android.media.*
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class PlaybackState(
    val ready: Boolean = false,
    val playing: Boolean = false,
    val position: Int = 0,
    val duration: Int = 0,
    val speed: Float = 1f,
    val error: String? = null,
)

internal class LocalAudioPlayer @Inject constructor(@ApplicationContext private val context: Context) {
    private val mutable = MutableStateFlow(PlaybackState())
    val state = mutable.asStateFlow()
    private var player: MediaPlayer? = null
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(attributes).setOnAudioFocusChangeListener { change ->
            if (change != AudioManager.AUDIOFOCUS_GAIN) pause()
        }.build()

    fun prepare(uri: Uri?) {
        if (player != null) return
        if (uri == null) {
            mutable.value = PlaybackState(error = "Оригинал недоступен на устройстве")
            return
        }
        val active = MediaPlayer()
        player = active
        try {
            active.setAudioAttributes(attributes)
            active.setOnPreparedListener {
                mutable.value = PlaybackState(ready = true, duration = it.duration.coerceAtLeast(0))
            }
            active.setOnCompletionListener { pause(); tick() }
            active.setOnErrorListener { _, _, _ ->
                unavailable()
                true
            }
            active.setDataSource(context, uri)
            active.prepareAsync()
        } catch (_: Exception) { unavailable() }
    }

    fun toggle() {
        val active = player ?: return
        if (!state.value.ready) return
        if (state.value.playing) pause() else {
            if (manager.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
            try {
                if (state.value.position >= state.value.duration) active.seekTo(0)
                active.start()
                mutable.value = state.value.copy(playing = true)
            } catch (_: Exception) { unavailable() }
        }
    }

    fun seek(milliseconds: Int) {
        if (!state.value.ready) return
        try {
            val position = milliseconds.coerceIn(0, state.value.duration)
            player?.seekTo(position.toLong(), MediaPlayer.SEEK_CLOSEST)
            mutable.value = state.value.copy(position = position)
        } catch (_: Exception) { unavailable() }
    }

    fun speed() {
        if (!state.value.ready) return
        val speed = when (state.value.speed) { 1f -> 1.5f; 1.5f -> 2f; else -> 1f }
        try {
            player?.playbackParams = PlaybackParams().setSpeed(speed)
            if (!state.value.playing) player?.pause()
            mutable.value = state.value.copy(speed = speed)
        } catch (_: Exception) { unavailable() }
    }

    fun tick() {
        if (!state.value.ready) return
        try { mutable.value = state.value.copy(position = player?.currentPosition ?: 0) }
        catch (_: Exception) { unavailable() }
    }

    fun pause() {
        if (state.value.ready) {
            try { player?.pause() } catch (_: IllegalStateException) { }
        }
        mutable.value = state.value.copy(playing = false)
        manager.abandonAudioFocusRequest(focus)
    }

    private fun unavailable() {
        release()
        mutable.value = PlaybackState(error = "Оригинал недоступен или формат не поддерживается")
    }

    fun release() {
        player?.release()
        player = null
        manager.abandonAudioFocusRequest(focus)
    }
}

internal fun playbackTime(milliseconds: Int): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}
