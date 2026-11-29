package dev.alnoer.audiosaas.library

import dev.alnoer.audiosaas.auth.model.AuthTokens
import dev.alnoer.audiosaas.auth.repository.AccessTokenProvider
import dev.alnoer.audiosaas.auth.repository.AuthSessionRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.*
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.*
import io.ktor.http.content.TextContent
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class KtorLibraryRepositoryTest {
    private val audio = """{"id":"audio-1","originalFilename":"Meeting.webm","status":"COMPLETED","folder":null,"tags":[],"sizeBytes":42,"createdAt":"2026-11-18T08:00:00Z","errorMessage":null}"""

    @Test
    fun rootAllCombinedFiltersAndSortAreDistinct() = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        withRepository { request ->
            requests.add(request)
            respond("[$audio]", HttpStatusCode.OK)
        }.use { fixture ->
            fixture.repository.audio()
            fixture.repository.audio("null", "tag-1", AudioSort.NAME_ASC)
            fixture.repository.audio("folder-1", "tag-1", AudioSort.SIZE_DESC)
            assertNull(requests[0].url.parameters["folderId"])
            assertEquals("null", requests[1].url.parameters["folderId"])
            assertEquals("tag-1", requests[1].url.parameters["tagId"])
            assertEquals("NAME_ASC", requests[1].url.parameters["sort"])
            assertEquals("folder-1", requests[2].url.parameters["folderId"])
            assertEquals("SIZE_DESC", requests[2].url.parameters["sort"])
            assertEquals("Bearer access", requests[0].headers[HttpHeaders.Authorization])
        }
    }

    @Test
    fun movesAndTagClearingSendExactBodies() = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        withRepository { request ->
            requests.add(request)
            respond(if (request.url.encodedPath == "/api/v1/audio/folder") "[$audio]" else audio)
        }.use { fixture ->
            fixture.repository.move("audio-1", null)
            fixture.repository.moveMany(setOf("audio-1", "audio-2"), "folder-1")
            fixture.repository.assignTags("audio-1", emptySet())
            assertEquals(HttpMethod.Put, requests[0].method)
            assertEquals("/api/v1/audio/audio-1/folder", requests[0].url.encodedPath)
            assertEquals(JsonNull, body(requests[0])["folderId"])
            assertEquals(2, body(requests[1]).getValue("audioIds").jsonArray.size)
            assertEquals("folder-1", body(requests[1]).getValue("folderId").jsonPrimitive.content)
            assertEquals(JsonArray(emptyList()), body(requests[2])["tagIds"])
        }
    }

    @Test
    fun creationRenameChildrenAndNoContentDelete() = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        withRepository { request ->
            requests.add(request)
            when (request.method) {
                HttpMethod.Delete -> respond("", HttpStatusCode.NoContent)
                HttpMethod.Post -> respond("""{"id":"folder-1","name":"Child","parentId":"parent"}""", HttpStatusCode.Created)
                HttpMethod.Patch -> respond("""{"id":"folder-1","name":"Renamed","parentId":"parent"}""")
                else -> respond("[]")
            }
        }.use { fixture ->
            assertEquals("parent", fixture.repository.saveFolder(null, " Child ", "parent").parentId)
            fixture.repository.saveFolder("folder-1", "Renamed", null)
            fixture.repository.children(null)
            fixture.repository.deleteFolder("folder-1")
            assertEquals("Child", body(requests[0]).getValue("name").jsonPrimitive.content)
            assertEquals("parent", body(requests[0]).getValue("parentId").jsonPrimitive.content)
            assertFalse(body(requests[1]).containsKey("parentId"))
            assertEquals("/api/v1/folders/null/children", requests[2].url.encodedPath)
        }
    }

    @Test
    fun statusesDoNotParseErrorBodiesOrRetryMutations() = runBlocking {
        for (status in listOf(400, 401, 404, 409, 302, 500)) {
            var calls = 0
            withRepository {
                calls++
                respond("not JSON", HttpStatusCode.fromValue(status))
            }.use { fixture ->
                try {
                    fixture.repository.deleteFolder("folder-1")
                    fail("Expected failure")
                } catch (e: LibraryException) { assertEquals(status, e.status) }
                assertEquals(1, calls)
                assertEquals(status == 401, fixture.session.cleared)
            }
        }
    }

    @Test
    fun nameValidationTrimsAndRejectsInvalidLength() {
        assertEquals("Встречи", validatedName("  Встречи  "))
        for (name in listOf("", "   ", "a".repeat(101))) {
            assertThrows(IllegalArgumentException::class.java) { validatedName(name) }
        }
        assertEquals(100, validatedName("a".repeat(100)).length)
    }

    @Test
    fun renameSearchAndAtomicTrashUseBackendContract(): Unit = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        withRepository { request ->
            requests.add(request)
            when {
                request.method == HttpMethod.Delete || request.url.encodedPath == "/api/v1/audio/trash" -> respond("", HttpStatusCode.NoContent)
                request.url.encodedPath.endsWith("/trash/restore") || request.url.encodedPath.endsWith("/search") -> respond("[$audio]")
                else -> respond(audio.replace("\"originalFilename\"", "\"title\":\"New title\",\"originalFilename\""))
            }
        }.use { fixture ->
            assertEquals("New title", fixture.repository.rename("audio-1", " New title ").name)
            assertEquals("New title", body(requests[0]).getValue("title").jsonPrimitive.content)
            fixture.repository.search(" meeting ", 50)
            assertEquals("meeting", requests[1].url.parameters["q"])
            assertEquals("50", requests[1].url.parameters["offset"])
            fixture.repository.delete("audio-1")
            fixture.repository.deleteMany((1..100).map { "audio-$it" }.toSet())
            fixture.repository.restore("audio-1")
            fixture.repository.restoreMany(setOf("audio-1", "audio-2"))
            assertEquals(HttpMethod.Patch, requests[0].method)
            assertEquals(HttpMethod.Delete, requests[2].method)
            assertEquals(100, body(requests[3]).getValue("audioIds").jsonArray.size)
            assertEquals("/api/v1/audio/audio-1/restore", requests[4].url.encodedPath)
            assertEquals(HttpMethod.Post, requests[5].method)
        }
        assertThrows(IllegalArgumentException::class.java) { validateAudioIds(emptySet()) }
        assertThrows(IllegalArgumentException::class.java) { validateAudioIds((1..101).map(Int::toString).toSet()) }
        assertEquals("Title", validatedTitle(" Title "))
        assertThrows(IllegalArgumentException::class.java) { validatedTitle(" ".repeat(3)) }
        assertThrows(IllegalArgumentException::class.java) { validatedTitle("x".repeat(256)) }
    }

    @Test
    fun transcriptUsesIndexAndExportPreservesUtf8() = runBlocking {
        val transcript = """{"segments":[{"index":0,"id":99,"text":"Привет","speaker":null,"start":0.5,"end":5.8}]}"""
        val requests = mutableListOf<HttpRequestData>()
        withRepository { request ->
            requests.add(request)
            if (request.url.encodedPath.endsWith("/export")) respond("Привет".toByteArray(Charsets.UTF_8)) else respond(transcript)
        }.use { fixture ->
            val segment = fixture.repository.transcript("audio-1").single()
            assertEquals(0, segment.index)
            assertEquals(0.5, segment.start!!, 0.001)
            fixture.repository.editTranscript("audio-1", listOf(SegmentEdit(segment.index, "Правка", "")))
            val edit = body(requests[1]).getValue("segments").jsonArray.single().jsonObject
            assertEquals(setOf("index", "text", "speaker"), edit.keys)
            assertEquals(JsonNull, edit["speaker"])
            assertEquals("Правка", edit.getValue("text").jsonPrimitive.content)
            for (format in listOf(ExportFormat.TXT, ExportFormat.SRT, ExportFormat.VTT)) {
                assertEquals("Привет", fixture.repository.export("audio-1", format).decodeToString())
                assertEquals(format.extension, requests.last().url.parameters["format"])
            }
        }
    }

    @Test
    fun resultReadsAnalysisAndAllowsMissingSections() {
        val result = parseAudioResult(Json.parseToJsonElement("""
            {"analysis":{"summary":"Сводка","topics":["API"],"keyPoints":["Готово"],"decisions":["Начать"],
            "tasks":[{"text":"Настроить БД","assignee":"бекендер2"}]},"unknown":42}
        """))
        assertEquals("Сводка", result.summary)
        assertEquals(listOf("API"), result.topics)
        assertEquals("бекендер2", result.tasks.single().assignee)
        val empty = parseAudioResult(Json.parseToJsonElement("""{"analysis":null}"""))
        assertNull(empty.summary)
        assertTrue(empty.tasks.isEmpty())
    }

    private fun body(request: HttpRequestData) = Json.parseToJsonElement((request.body as TextContent).text).jsonObject

    private fun withRepository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): Fixture {
        val client = HttpClient(MockEngine(handler))
        val session = Session()
        val repository = KtorLibraryRepository(client, object : AccessTokenProvider {
            override suspend fun validAccessToken() = "access"
        }, session)
        repository.baseUrl = "https://example.test/"
        return Fixture(repository, session, client)
    }

    private class Session : AuthSessionRepository {
        var cleared = false
        override val tokens = flowOf<AuthTokens?>(null)
        override suspend fun saveTokens(tokens: AuthTokens) = Unit
        override suspend fun clearTokens() { cleared = true }
    }

    private class Fixture(val repository: KtorLibraryRepository, val session: Session, val client: HttpClient) : AutoCloseable {
        override fun close() = client.close()
    }
}
