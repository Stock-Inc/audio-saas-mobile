package dev.alnoer.audiosaas.library

import kotlinx.serialization.json.*

internal fun parseAudioResult(value: JsonElement): AudioResult {
    val analysis = value.jsonObject["analysis"] as? JsonObject ?: JsonObject(emptyMap())
    fun strings(key: String) = (analysis[key] as? JsonArray).orEmpty().mapNotNull { it.jsonPrimitive.contentOrNull }
    return AudioResult(
        analysis["summary"]?.jsonPrimitive?.contentOrNull,
        strings("topics"), strings("keyPoints"), strings("decisions"),
        (analysis["tasks"] as? JsonArray).orEmpty().map {
            val task = it.jsonObject
            AudioTask(task["text"]?.jsonPrimitive?.contentOrNull.orEmpty(), task["assignee"]?.jsonPrimitive?.contentOrNull)
        },
    )
}
