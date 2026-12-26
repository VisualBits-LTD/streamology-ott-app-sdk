package com.streamology.ott.client

import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.File

/**
 * A mock SDK proxy that serves fixtures/mock-proxy exactly as proxy/CONTRACT.md describes:
 * POST /auth/login is open, every other route needs `Authorization: Bearer <token>` (401 otherwise),
 * non-GET on a read route is 405, unknown paths 404. Copy this file as the starting point when
 * adding integration tests for your own app.
 */
class MockProxy : AutoCloseable {
    companion object {
        const val VALID_TOKEN = "PLACEHOLDER-viewer-token" // same placeholder as fixtures/mock-proxy/auth-login.json
        val fixturesDir = File(System.getProperty("fixtures.dir") ?: error("fixtures.dir not set"))
        fun fixture(name: String): String = File(fixturesDir, name).readText()
    }

    val server = MockWebServer()
    val baseUrl: String get() = server.url("/").toString().trimEnd('/')

    /** Test hooks: set to force a response for the next matching request. */
    @Volatile var override: ((RecordedRequest) -> MockResponse?)? = null

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                override?.invoke(request) ?: route(request)
        }
        server.start()
    }

    private fun json(code: Int, name: String, type: String = "application/json") =
        MockResponse().setResponseCode(code).setHeader("Content-Type", type).setBody(fixture(name))

    private fun problem(code: Int, name: String) = json(code, name, "application/problem+json")

    private fun route(r: RecordedRequest): MockResponse {
        val url = r.requestUrl!!
        val path = url.encodedPath
        if (path == "/auth/login") {
            if (r.method != "POST") return problem(405, "error-405.json").setHeader("Allow", "POST")
            val body = r.body.clone().readUtf8()
            return if (body.contains("\"password\":\"correct-horse\"")) json(200, "auth-login.json")
            else problem(401, "error-401.json")
        }
        if (r.getHeader("Authorization") != "Bearer $VALID_TOKEN") {
            return problem(401, "error-401.json").setHeader("WWW-Authenticate", "Bearer")
        }
        if (r.method != "GET") return problem(405, "error-405.json").setHeader("Allow", "GET")
        return when {
            path == "/streams" -> json(200, "streams-list.json")
            path == "/streams/status" -> json(200, "streams-status.json")
            path == "/streams/demo-fountain/status" -> json(200, "stream-status.json")
            path == "/player-config" -> json(200, "player-config.json")
            path.startsWith("/streams/") -> if (path == "/streams/demo-fountain") json(200, "stream-detail.json") else problem(404, "error-404.json")
            path == "/clips" -> if (url.queryParameter("tag") == "news") json(200, "clips-list-tag-news.json") else json(200, "clips-list.json")
            path == "/clips/812" -> json(200, "clip-detail.json")
            path == "/clips/812/media" -> json(200, "clip-media.json").setHeader("Cache-Control", "no-store")
            path.startsWith("/clips/") -> problem(404, "error-404.json")
            else -> problem(404, "error-404.json")
        }
    }

    override fun close() = server.shutdown()
}
