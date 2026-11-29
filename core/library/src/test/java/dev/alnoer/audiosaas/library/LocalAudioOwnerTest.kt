package dev.alnoer.audiosaas.library

import java.util.Base64
import org.junit.Assert.*
import org.junit.Test

class LocalAudioOwnerTest {
    private fun token(issuer: String, subject: String): String =
        "header." + Base64.getUrlEncoder().withoutPadding().encodeToString(
            """{"iss":"$issuer","sub":"$subject","exp":42}""".toByteArray(),
        ) + ".signature"

    @Test
    fun sourcesAreSeparatedByIssuerAndSubjectAndSurviveTokenChanges() {
        assertEquals("realm|user", localAudioOwner(token("realm", "user")))
        assertNotEquals(localAudioOwner(token("realm", "user")), localAudioOwner(token("realm", "other")))
        assertNotEquals(localAudioOwner(token("realm", "user")), localAudioOwner(token("other-realm", "user")))
        assertThrows(Exception::class.java) { localAudioOwner("invalid") }
    }
}
