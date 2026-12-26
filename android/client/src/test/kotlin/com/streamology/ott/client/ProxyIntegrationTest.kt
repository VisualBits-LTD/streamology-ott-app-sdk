package com.streamology.ott.client

import com.streamology.ott.config.AppConfig
import com.streamology.ott.config.BrandConfig
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File

/**
 * Sample integration test: the client talks to a mock proxy serving fixtures/mock-proxy.
 * Extend by adding a fixture route to [MockProxy] and a test here (see android/AGENTS.md, Testing).
 * No UI, no emulator.
 */
class ProxyIntegrationTest {
    private val proxy = MockProxy()
    private var token: String? = null

    @After fun tearDown() = proxy.close()

    private fun client(maxRetries: Int = 0) = StreamologyClient(
        ClientConfig(proxy.baseUrl, { token }, timeoutSeconds = 5, maxRetries = maxRetries, retryDelayMillis = 1),
    )

    private fun signedIn() = client().also { token = MockProxy.VALID_TOKEN }

    private inline fun <reified E : SdkException> expectError(block: () -> Unit): E {
        try {
            block()
        } catch (e: SdkException) {
            assertTrue("expected ${E::class.simpleName} but got $e", e is E)
            return e as E
        }
        fail("expected ${E::class.simpleName}")
        error("unreachable")
    }

    @Test fun configLoad_generatedBrandConfigMatchesSourceConfig() {
        // The generated BrandConfig must reflect the config it was generated from (drift guard).
        val dir = File(System.getProperty("examples.dir"))
        val root = File(dir, "../../app.config.json").takeIf { it.exists() } ?: File(dir, "android.app.config.json")
        val cfg = AppConfig.parse(root.readText())
        assertEquals(cfg.appName, BrandConfig.APP_NAME)
        assertEquals(cfg.appId, BrandConfig.APP_ID)
        assertEquals(cfg.proxy.baseUrl, BrandConfig.BASE_URL)
        assertEquals(cfg.features.tagRails, BrandConfig.TAG_RAILS)
        assertTrue("config must be https", BrandConfig.BASE_URL.startsWith("https://"))
    }

    @Test fun login_exchangesCredentialsForViewerToken_andTokenIsSentOnLaterCalls() = runBlocking {
        val c = client()
        val login = c.login("viewer", "correct-horse")
        assertEquals("Bearer", login.tokenType)
        assertEquals(3600, login.expiresIn)
        token = login.token

        val request0 = proxy.server.takeRequest()
        assertEquals("POST", request0.method)
        assertEquals("/auth/login", request0.path)
        assertNull("login must not carry a stale token", request0.getHeader("Authorization"))

        c.listStreams()
        assertEquals("Bearer ${login.token}", proxy.server.takeRequest().getHeader("Authorization"))
    }

    @Test fun login_badCredentials_isUnauthenticatedApiError() = runBlocking {
        val e = expectError<ApiError> { runBlocking { client().login("viewer", "wrong") } }
        assertEquals(401, e.status)
        assertEquals("unauthenticated", e.code)
        assertTrue(e.isUnauthenticated)
    }

    @Test fun clipList_tagFilter_sendsTagParamAndParsesPage() = runBlocking {
        val result = signedIn().listClips(ClipQuery(tag = "news"))
        assertEquals("/clips?tag=news", proxy.server.takeRequest().path)
        assertEquals(1, result.data.size)
        assertEquals(812, result.data.single().id)
        assertEquals(listOf(3, 9), result.data.single().tags)
        assertEquals(1, result.meta.total)
    }

    @Test fun clipList_tagsArrayAndMatchAny_useV2ParameterNames() = runBlocking {
        signedIn().listClips(ClipQuery(tags = listOf("3", "9"), matchAnyTag = true))
        val path = java.net.URLDecoder.decode(proxy.server.takeRequest().path!!, "UTF-8")
        assertTrue(path, path.contains("tags[]=3") && path.contains("tags[]=9") && path.contains("tag_match=any"))
    }

    @Test fun clipList_withoutFilter_returnsAllClips() = runBlocking {
        assertTrue(signedIn().listClips().data.size > 1)
    }

    @Test fun streamDetail_parsesPlaybackUrl() = runBlocking {
        val stream = signedIn().getStream("demo-fountain")
        assertEquals("/streams/demo-fountain", proxy.server.takeRequest().path)
        val playback = stream.playback()
        assertTrue(playback is StreamPlayback.Playable)
        assertEquals("https://media.example.com/demo-fountain/index.m3u8", (playback as StreamPlayback.Playable).hlsUrl)
        assertNull(stream.urls.dvr)
    }

    @Test fun streamStatus_bulkAndSingle_passNamesThrough() = runBlocking {
        val c = signedIn()
        val bulk = c.getStreamsStatus(setOf("demo-fountain", "demo-harbor"))
        val path = java.net.URLDecoder.decode(proxy.server.takeRequest().path!!, "UTF-8")
        assertTrue(path, path.startsWith("/streams/status?") && path.contains("names[]=demo-fountain") && path.contains("names[]=demo-harbor"))
        assertEquals(2, bulk.size)
        assertEquals("demo-fountain", c.getStreamStatus("demo-fountain").name)
    }

    @Test fun clipSearch_usesSearchParameter() = runBlocking {
        signedIn().listClips(ClipQuery(search = "goal"))
        assertEquals("/clips?search=goal", proxy.server.takeRequest().path)
    }

    @Test fun playerConfig_returnsDocument() = runBlocking {
        val doc = signedIn().getPlayerConfig()
        assertEquals("/player-config", proxy.server.takeRequest().path)
        assertEquals("Lobby display", doc.player.name)
    }

    @Test fun clipDetailAndMedia_giveSignedPlaybackUrl() = runBlocking {
        val c = signedIn()
        assertEquals("Goal replay", c.getClip(812).name)
        val media = c.getClipMedia(812)
        assertNotNull(media.playbackUrl())
        assertTrue(media.playbackUrl()!!.endsWith(".m3u8?sig=PLACEHOLDER"))
    }

    @Test fun streamWithoutHls_isOfflineNotAnError() = runBlocking {
        proxy.override = {
            MockResponse().setHeader("Content-Type", "application/json").setBody(
                MockProxy.fixture("stream-detail.json").replace("\"hls\": \"https://media.example.com/demo-fountain/index.m3u8\"", "\"hls\": null"),
            )
        }
        assertEquals(StreamPlayback.Offline, signedIn().getStream("demo-fountain").playback())
    }

    @Test fun homeRails_groupClipsByTag_andListLiveStreams() = runBlocking {
        val rails = HomeRepository(signedIn()).loadRails()
        assertTrue(rails.any { it is Rail.Live })
        val tag3 = rails.filterIsInstance<Rail.Tag>().first { it.tagId == 3 }
        assertTrue(tag3.clips.all { 3 in it.tags })
    }

    @Test fun missingOrExpiredToken_isUnauthenticated() = runBlocking {
        token = null
        val e = expectError<ApiError> { runBlocking { client().listClips() } }
        assertEquals("unauthenticated", e.code)
    }

    @Test fun notFound_mapsProblemDocumentToStableCode() = runBlocking {
        val e = expectError<ApiError> { runBlocking { signedIn().getStream("nope") } }
        assertEquals(404, e.status)
        assertEquals("not_found", e.code)
        assertTrue(e.isNotFound)
    }

    @Test fun nonJsonServerError_stillGetsStableCode() = runBlocking {
        proxy.override = { MockResponse().setResponseCode(500).setBody("<html>boom</html>") }
        val e = expectError<ApiError> { runBlocking { signedIn().listStreams() } }
        assertEquals("server_error", e.code)
    }

    @Test fun serviceUnavailable_isRetriedOnce_thenSucceeds() = runBlocking {
        var calls = 0
        proxy.override = { if (calls++ == 0) MockResponse().setResponseCode(503).setBody(MockProxy.fixture("error-404.json")) else null }
        token = MockProxy.VALID_TOKEN
        assertEquals(2, client(maxRetries = 1).listStreams().data.size)
        assertEquals(2, calls)
    }

    @Test fun networkFailure_isNetworkError() = runBlocking {
        val dead = MockProxy()
        val url = dead.baseUrl
        dead.close() // nothing listens any more: connection refused
        val e = expectError<NetworkError> {
            runBlocking { StreamologyClient(ClientConfig(url, { MockProxy.VALID_TOKEN }, timeoutSeconds = 2, maxRetries = 0)).listStreams() }
        }
        assertEquals("network_error", e.code)
    }

    @Test fun malformedSuccessBody_isResponseValidationError() = runBlocking {
        proxy.override = { MockResponse().setHeader("Content-Type", "application/json").setBody("{\"unexpected\":true}") }
        val e = expectError<ResponseValidationError> { runBlocking { signedIn().listClips() } }
        assertEquals("response_validation_error", e.code)
        assertFalse(e.message.isNullOrBlank())
    }
}
