package live.streamology.ott.sdk

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import live.streamology.ott.generated.apis.ClipsApi
import live.streamology.ott.generated.apis.PlayersApi
import live.streamology.ott.generated.apis.StreamsApi
import live.streamology.ott.generated.infrastructure.ApiResponse
import live.streamology.ott.generated.infrastructure.ClientError
import live.streamology.ott.generated.infrastructure.ClientException
import live.streamology.ott.generated.infrastructure.ServerError
import live.streamology.ott.generated.infrastructure.ServerException
import live.streamology.ott.generated.models.Clip
import live.streamology.ott.generated.models.ClipList
import live.streamology.ott.generated.models.ClipMedia
import live.streamology.ott.generated.models.PlayerConfigDocument
import live.streamology.ott.generated.models.Stream
import live.streamology.ott.generated.models.StreamList
import live.streamology.ott.generated.models.StreamStatus
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Supplies the viewer's proxy credential (never the app token). Return null when signed out. */
fun interface TokenProvider {
    fun token(): String?
}

data class LoginResult(val token: String, val tokenType: String, val expiresInSeconds: Int)

enum class TagMatch { ALL, ANY }

/**
 * Thin hand-written layer over the generated v2 client: `baseUrl` + token provider, timeouts,
 * retry of idempotent GETs, and the stable error model. Every method throws [StreamologyError]
 * subclasses only. Calls are blocking; run them off the main thread.
 */
class StreamologyClient(
    baseUrl: String,
    private val tokenProvider: TokenProvider = TokenProvider { null },
    timeoutSeconds: Long = 15,
    /** Extra attempts for GETs that fail with a network error or 502/503/504. */
    private val maxRetries: Int = 1,
    /** Tests only: MockWebServer speaks plain HTTP. Shipped apps keep this false (HTTPS only). */
    allowInsecureHttp: Boolean = false,
    httpClient: OkHttpClient = OkHttpClient(),
) {
    private val baseUrl = baseUrl.trimEnd('/')
    private val http: OkHttpClient
    private val streams: StreamsApi
    private val clips: ClipsApi
    private val players: PlayersApi

    init {
        require(allowInsecureHttp || this.baseUrl.startsWith("https://")) { "baseUrl must be HTTPS" }
        http = httpClient.newBuilder()
            .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
            .callTimeout(timeoutSeconds * 2, TimeUnit.SECONDS)
            // The token is resolved per request so a refreshed login takes effect immediately.
            .addInterceptor(Interceptor { chain ->
                val token = tokenProvider.token()
                val request = if (token.isNullOrEmpty()) chain.request()
                else chain.request().newBuilder().header("Authorization", "Bearer $token").build()
                chain.proceed(request)
            })
            .build()
        streams = StreamsApi(this.baseUrl, http)
        clips = ClipsApi(this.baseUrl, http)
        players = PlayersApi(this.baseUrl, http)
    }

    /** Proxy `POST /auth/login`. The caller stores the returned token (Android Keystore on device). */
    fun login(username: String, password: String): LoginResult {
        val body = buildJsonBody(username, password).toRequestBody(JSON)
        val request = Request.Builder().url("$baseUrl/auth/login").post(body)
            .header("Accept", "application/json, application/problem+json").build()
        try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    throw problemToError(response.code, text, response.header("Retry-After"))
                }
                val obj = parseObject(text)
                val token = obj["token"]?.jsonPrimitive?.contentOrNull
                    ?: throw ResponseValidationError("token is missing")
                return LoginResult(
                    token = token,
                    tokenType = obj["token_type"]?.jsonPrimitive?.contentOrNull ?: "Bearer",
                    expiresInSeconds = obj["expires_in"]?.jsonPrimitive?.intOrNull ?: 0,
                )
            }
        } catch (e: IOException) {
            throw NetworkError(e)
        }
    }

    fun listStreams(
        page: Int = 1, results: Int? = null, tag: String? = null, tags: List<String>? = null,
        tagMatch: TagMatch = TagMatch.ALL, search: String? = null,
        sort: StreamsApi.SortListStreams? = null, enabled: Boolean? = null, location: Int? = null,
        region: String? = null, bbox: String? = null,
    ): StreamList = call {
        streams.listStreams(
            page = page, results = results, tag = tag, tags = tags,
            tagMatch = if (tagMatch == TagMatch.ANY) StreamsApi.TagMatchListStreams.ANY else StreamsApi.TagMatchListStreams.ALL,
            search = search, sort = sort, enabled = enabled, location = location, region = region, bbox = bbox,
        )
    }

    fun getStream(name: String): Stream = call { streams.getStream(name).data }

    /** Live status of up to 100 distinct stream names; names that are not project streams are omitted. */
    fun getStreamsStatus(names: Set<String>): List<StreamStatus> = call { streams.getStreamsStatus(names).data }

    fun getStreamStatus(name: String): StreamStatus = call { streams.getStreamStatus(name).data }

    /** Remote configuration of the player the proxy's app token is bound to. */
    fun getPlayerConfig(): PlayerConfigDocument = call { players.getPlayerConfig().data }

    fun listClips(
        page: Int = 1, results: Int? = null, stream: String? = null, tag: String? = null,
        tags: List<String>? = null, tagMatch: TagMatch = TagMatch.ALL, search: String? = null,
        sort: ClipsApi.SortListClips? = null, from: String? = null, to: String? = null,
        status: ClipsApi.StatusListClips? = null, includeDrafts: Boolean = false,
        /** Embeds signed media URLs (thumbnail, video) in each clip; such responses are never cached. */
        includeMedia: Boolean = false,
    ): ClipList = call {
        clips.listClips(
            page = page, results = results, stream = stream, tag = tag, tags = tags,
            tagMatch = if (tagMatch == TagMatch.ANY) ClipsApi.TagMatchListClips.ANY else ClipsApi.TagMatchListClips.ALL,
            search = search, sort = sort, from = from, to = to, status = status,
            include = listOfNotNull("drafts".takeIf { includeDrafts }, "media".takeIf { includeMedia })
                .takeIf { it.isNotEmpty() }?.joinToString(","),
        )
    }

    fun getClip(id: Int): Clip = call { clips.getClip(id).data }

    /** Signed, expiring media URLs; fetch again after `expiresAt`. Never cached. */
    fun getClipMedia(id: Int): ClipMedia = call { clips.getClipMedia(id).data }

    /** Runs one generated call with retry and maps every failure to the stable error model. */
    private fun <T> call(block: () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: StreamologyError) {
                throw e
            } catch (e: ClientException) {
                throw httpError(e.statusCode, e.response)
            } catch (e: ServerException) {
                val retriable = e.statusCode in RETRIABLE
                if (retriable && attempt < maxRetries) { attempt++; continue }
                throw httpError(e.statusCode, e.response)
            } catch (e: IOException) {
                if (attempt < maxRetries) { attempt++; continue }
                throw NetworkError(e)
            } catch (e: SerializationException) {
                throw ResponseValidationError("body does not match the contract", e)
            } catch (e: IllegalArgumentException) {
                throw ResponseValidationError("body does not match the contract", e)
            } catch (e: NullPointerException) {
                throw ResponseValidationError("body is empty", e)
            } catch (e: ClassCastException) {
                throw ResponseValidationError("body is empty", e)
            } catch (e: UnsupportedOperationException) {
                throw ResponseValidationError("unexpected response status", e)
            }
        }
    }

    private fun httpError(status: Int, response: Any?): ApiError {
        val (body, retryAfter) = when (response) {
            is ClientError<*> -> response.body as? String to response.headerValue("retry-after")
            is ServerError<*> -> response.body as? String to response.headerValue("retry-after")
            else -> null to null
        }
        return problemToError(status, body.orEmpty(), retryAfter)
    }

    private fun ApiResponse<*>.headerValue(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value?.firstOrNull()

    /** Builds an [ApiError] from an RFC 9457 problem body; tolerant of non-JSON bodies and unknown codes. */
    internal fun problemToError(status: Int, body: String, retryAfter: String?): ApiError {
        val obj = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        val code = obj?.get("code")?.jsonPrimitive?.contentOrNull
        val message = obj?.get("detail")?.jsonPrimitive?.contentOrNull
            ?: obj?.get("title")?.jsonPrimitive?.contentOrNull
            ?: "HTTP $status"
        val fields = (obj?.get("errors") as? JsonObject)?.mapValues { (_, v) ->
            (v as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
        } ?: emptyMap()
        return ApiError(
            status = status, message = message, code = code ?: ErrorCodes.forStatus(status),
            retryAfter = retryAfter?.trim()?.toIntOrNull() ?: 0, fields = fields,
        )
    }

    private fun parseObject(text: String): JsonObject = try {
        json.parseToJsonElement(text).jsonObject
    } catch (e: Exception) {
        throw ResponseValidationError("body is not a JSON object", e)
    }

    private fun buildJsonBody(username: String, password: String): String =
        JsonObject(
            mapOf(
                "username" to JsonPrimitive(username),
                "password" to JsonPrimitive(password),
            ),
        ).toString()

    private companion object {
        val JSON = "application/json".toMediaType()
        val json = Json { ignoreUnknownKeys = true }
        val RETRIABLE = setOf(502, 503, 504)
    }
}
