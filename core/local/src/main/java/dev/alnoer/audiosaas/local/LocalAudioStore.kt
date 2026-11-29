package dev.alnoer.audiosaas.local

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.alnoer.audiosaas.local.keyvalue.KeyValueStore
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class LocalAudioStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val values: KeyValueStore,
) {
    private fun key(owner: String, id: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(owner.toByteArray()).joinToString("") { "%02x".format(it) }
        require(id.matches(Regex("[a-zA-Z0-9-]+")))
        return "audio-source-$digest-$id"
    }

    suspend fun save(owner: String, id: String, source: Uri) {
        val key = key(owner, id)
        val uri = if (source.scheme == "file") {
            val input = File(requireNotNull(source.path))
            val directory = File(context.filesDir, "audio-originals").apply { check(isDirectory || mkdirs()) }
            val destination = File(directory, key + "." + input.extension)
            try {
                input.copyTo(destination, overwrite = true)
                Uri.fromFile(destination)
            } catch (exception: Exception) {
                destination.delete()
                throw exception
            }
        } else {
            require(source.scheme == "content")
            source
        }
        values.putStrings(mapOf(key to uri.toString()))
    }

    suspend fun uri(owner: String, id: String): Uri? =
        values.observeStrings(setOf(key(owner, id))).first()[key(owner, id)]?.let(Uri::parse)

    suspend fun trashDeadlines(owner: String): Map<String, String> {
        val key = key(owner, "trash-deadlines")
        val json = org.json.JSONObject(values.observeStrings(setOf(key)).first()[key] ?: "{}")
        return json.keys().asSequence().associateWith { json.getString(it) }
    }

    suspend fun rememberTrash(owner: String, deadlines: Map<String, String>) {
        val key = key(owner, "trash-deadlines")
        values.putStrings(mapOf(key to org.json.JSONObject(deadlines).toString()))
    }

    suspend fun remove(owner: String, id: String) {
        val uri = uri(owner, id)
        if (uri?.scheme == "file") {
            val file = File(requireNotNull(uri.path))
            if (file.canonicalFile.parentFile == File(context.filesDir, "audio-originals").canonicalFile) file.delete()
        }
        values.remove(setOf(key(owner, id)))
    }
}
