package live.streamology.ott.sdk

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Sample integration test: the client talks to a MockWebServer that replays the shared
 * `fixtures/mock-proxy/` JSON, so it exercises the real HTTP stack, generated client and error
 * mapping without a device. Copy this pattern when you add calls for your own app.
 */
class ContractIntegrationTest {
    private lateinit var server: MockWebServer
    private var token: String? = null

    private fun fixture(name: String): String =
        File(System.getProperty("fixtures.dir"), name).readText()

    private fun json(body: String, status: Int = 200, type: String = "application/json") =
        MockResponse().setResponseCode(status).setHeader("Content-Type", type).setBody(body)

    private fun client(maxRetries: Int = 0) = StreamologyClient(
        baseUrl = server.url("/").toString(),
        tokenProvider = TokenProvider { token },
        maxRetries = maxRetries,
        allowInsecureHttp = true,
    )

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stop() { runCatching { server.shutdown() } }

    @Test fun configExampleLoadsWithHttpsProxyAndNoSecrets() {
        val cfg = Json.parseToJsonElement(File(System.getProperty("config.example")).readText()).jsonObject
        assertTrue(cfg["proxy"]!!.jsonObject["baseUrl"]!!.jsonPrimitive.content.startsWith("https://"))
        assertTrue(cfg.keys.none { it.contains("token", true) || it.contains("secret", true) || it.contains("password", true) })
    }

    @Test fun loginReturnsViewerTokenThenItIsSentAsBearer() {
        server.enqueue(json(fixture("auth-login.json")))
        server.enqueue(json(fixture("streams-list.json")))
        val c = client()

        val login = c.login("viewer", "pw")
        assertEquals("Bearer", login.tokenType)
        assertEquals(3600, login.expiresInSeconds)
        val loginRequest = server.takeRequest()
        assertEquals("POST", loginRequest.method)
        assertEquals("/auth/login", loginRequest.path)
        assertNull(loginRequest.getHeader("Authorization"))
        assertTrue(loginRequest.body.readUtf8().contains("\"username\":\"viewer\""))

        token = login.token
        c.listStreams()
        assertEquals("Bearer ${login.token}", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun clipListSendsTagFilterAndParsesPage() {
        server.enqueue(json(fixture("clips-list-tag-news.json")))
        val page = client().listClips(tag = "news")

        val request = server.takeRequest()
        assertEquals("GET", request.method)
        assertEquals("/clips", request.requestUrl!!.encodedPath)
        assertEquals("news", request.requestUrl!!.queryParameter("tag"))
        assertTrue(page.data.isNotEmpty())
        assertEquals(812, page.data.first().id)
        assertTrue(page.data.first().tags.contains(3))
    }

    @Test fun multiTagFilterUsesBracketedArrayParameter() {
        server.enqueue(json(fixture("clips-list-tag-news.json")))
        client().listClips(tags = listOf("news", "sport"), tagMatch = TagMatch.ANY)

        val url = server.takeRequest().requestUrl!!
        assertEquals(listOf("news", "sport"), url.queryParameterValues("tags[]"))
        assertEquals("any", url.queryParameter("tag_match"))
    }

    @Test fun includeMediaIsSentWhenRequested() {
        server.enqueue(json(fixture("clips-list.json")))
        client().listClips(includeMedia = true)

        assertEquals("media", server.takeRequest().requestUrl!!.queryParameter("include"))
    }

    @Test fun streamDetailExposesPlaybackUrl() {
        server.enqueue(json(fixture("stream-detail.json")))
        val stream = client().getStream("demo-fountain")

        assertEquals("/streams/demo-fountain", server.takeRequest().path)
        assertEquals("https://media.example.com/demo-fountain/index.m3u8", stream.playbackUrl())
    }

    @Test fun streamStatusSendsBracketedNamesAndParses() {
        server.enqueue(json(fixture("streams-status.json")))
        val status = client().getStreamsStatus(setOf("demo-fountain", "demo-harbor"))

        val url = server.takeRequest().requestUrl!!
        assertEquals("/streams/status", url.encodedPath)
        assertEquals(listOf("demo-fountain", "demo-harbor"), url.queryParameterValues("names[]"))
        assertEquals(2, status.size)
    }

    @Test fun clipSearchUsesSearchParameter() {
        server.enqueue(json(fixture("clips-list.json")))
        client().listClips(search = "goal")

        assertEquals("goal", server.takeRequest().requestUrl!!.queryParameter("search"))
    }

    @Test fun playerConfigParses() {
        server.enqueue(json(fixture("player-config.json")))
        val doc = client().getPlayerConfig()

        assertEquals("/player-config", server.takeRequest().path)
        assertEquals("Lobby display", doc.player.name)
    }

    @Test fun clipMediaYieldsSignedVideoUrl() {
        server.enqueue(json(fixture("clip-media.json")))
        val media = client().getClipMedia(812)

        assertEquals("/clips/812/media", server.takeRequest().path)
        assertNotNull(media.playbackUrl())
        assertTrue(media.playbackUrl()!!.endsWith(".m3u8?sig=PLACEHOLDER"))
    }

    @Test fun problemResponsesMapToStableApiErrorCodes() {
        listOf(401 to "error-401.json", 404 to "error-404.json", 405 to "error-405.json").forEach { (status, file) ->
            server.enqueue(json(fixture(file), status, "application/problem+json"))
            try {
                client().getClip(1)
                fail("expected ApiError for $status")
            } catch (e: ApiError) {
                assertEquals(status, e.status)
                assertEquals(ErrorCodes.forStatus(status), e.code)
            }
        }
    }

    @Test fun badCredentialsOnLoginAreUnauthenticated() {
        server.enqueue(json(fixture("error-401.json"), 401, "application/problem+json"))
        try {
            client().login("viewer", "wrong")
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(ErrorCodes.UNAUTHENTICATED, e.code)
        }
    }

    @Test fun serviceUnavailableIsRetriedOnceThenSucceeds() {
        server.enqueue(json("""{"type":"x","title":"Service Unavailable","status":503,"code":"service_unavailable"}""", 503, "application/problem+json"))
        server.enqueue(json(fixture("stream-detail.json")))

        assertEquals("demo-fountain", client(maxRetries = 1).getStream("demo-fountain").name)
        assertEquals(2, server.requestCount)
    }

    @Test fun persistentServiceUnavailableSurfacesStableCodeAndRetryAfter() {
        server.enqueue(json("""{"type":"x","title":"Service Unavailable","status":503,"code":"service_unavailable"}""", 503, "application/problem+json").setHeader("Retry-After", "7"))
        try {
            client().listStreams()
            fail("expected ApiError")
        } catch (e: ApiError) {
            assertEquals(ErrorCodes.SERVICE_UNAVAILABLE, e.code)
            assertEquals(7, e.retryAfter)
        }
    }

    @Test fun unreachableServerIsNetworkErrorNotApiError() {
        val c = client()
        server.shutdown()
        try {
            c.listStreams()
            fail("expected NetworkError")
        } catch (e: NetworkError) {
            assertEquals(ErrorCodes.NETWORK_ERROR, e.code)
        }
    }

    @Test fun bodyThatBreaksTheContractIsResponseValidationError() {
        server.enqueue(json("""{"unexpected":true}"""))
        try {
            client().getStream("demo-fountain")
            fail("expected ResponseValidationError")
        } catch (e: ResponseValidationError) {
            assertEquals(ErrorCodes.INVALID_RESPONSE, e.code)
        }
    }

    @Test fun plainHttpBaseUrlIsRejectedByDefault() {
        try {
            StreamologyClient(baseUrl = "http://proxy.example.com")
            fail("expected IllegalArgumentException")
        } catch (_: IllegalArgumentException) {
        }
    }
}
