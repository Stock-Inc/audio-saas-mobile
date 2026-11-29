package dev.alnoer.audiosaas.library

import android.net.Uri
import java.util.Base64
import kotlinx.serialization.json.*
import dev.alnoer.audiosaas.auth.repository.AccessTokenProvider
import dev.alnoer.audiosaas.local.LocalAudioStore
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun localAudioOwner(token: String): String {
    val claims = Json.parseToJsonElement(String(Base64.getUrlDecoder().decode(token.split('.')[1]), Charsets.UTF_8)).jsonObject
    return claims.getValue("iss").jsonPrimitive.content + "|" + claims.getValue("sub").jsonPrimitive.content
}

class LocalAudioSources @Inject constructor(
    private val tokens: AccessTokenProvider,
    private val store: LocalAudioStore,
    private val repository: LibraryRepository,
) {
    // The claim only namespaces local data; the server still validates authentication.
    suspend fun owner(): String {
        val token = checkNotNull(tokens.validAccessToken()) { "Сессия истекла. Войдите снова." }
        return localAudioOwner(token)
    }

    suspend fun save(owner: String, id: String, uri: Uri) = withContext(Dispatchers.IO) { store.save(owner, id, uri) }
    suspend fun uri(id: String): Uri? = withContext(Dispatchers.IO) { store.uri(owner(), id) }
    suspend fun expire(items: List<TrashedAudio>) = withContext(Dispatchers.IO) {
        val owner = owner()
        val deadlines = (store.trashDeadlines(owner) + items.associate { it.audio.id to it.expiresAt }).toMutableMap()
        store.rememberTrash(owner, deadlines)
        for ((id, expiresAt) in deadlines.toMap()) {
            if (java.time.Instant.parse(expiresAt) > java.time.Instant.now()) continue
            try {
                repository.audioFile(id)
                // A recording restored on another device must keep its local original.
                deadlines.remove(id)
            } catch (exception: LibraryException) {
                if (exception.status != 404) throw exception
                store.remove(owner, id)
                deadlines.remove(id)
            }
        }
        store.rememberTrash(owner, deadlines)
    }
}
