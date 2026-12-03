package dev.alnoer.audiosaas.navigation

import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class UploadResultRouteTest {
    @Test
    fun successOpensExactBackendIdWithoutWarningArgument() {
        assertEquals("result/backend-id", uploadResultRoute("backend-id", null))
    }

    @Test
    fun idAndWarningCannotChangeRouteStructure() {
        val warning = "Файл загружен, но оригинал недоступен. ? & / +"
        val route = uploadResultRoute("audio/id?#", warning)
        assertTrue(route.startsWith("result/audio%2Fid%3F%23?uploadWarning="))
        assertEquals(warning, URLDecoder.decode(route.substringAfter("?uploadWarning="), "UTF-8"))
        assertFalse(route.contains(" "))
    }
}
