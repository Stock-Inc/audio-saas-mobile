package dev.alnoer.audiosaas.navigation

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

internal fun uploadResultRoute(audioId: String, warning: String?): String {
    val id = URLEncoder.encode(audioId, StandardCharsets.UTF_8.name()).replace("+", "%20")
    val route = "result/$id"
    return if (warning == null) route
    else route + "?uploadWarning=" + URLEncoder.encode(warning, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
