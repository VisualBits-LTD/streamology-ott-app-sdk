package com.streamology.ott.client

import com.streamology.ott.generated.api.ClipsApi
import com.streamology.ott.generated.api.PlayersApi
import com.streamology.ott.generated.api.StreamsApi
import com.streamology.ott.generated.infrastructure.ClientException
import com.streamology.ott.generated.infrastructure.ClientError
import com.streamology.ott.generated.infrastructure.ServerError
import com.streamology.ott.generated.infrastructure.ServerException
import com.streamology.ott.generated.model.Clip
import com.streamology.ott.generated.model.ClipList
import com.streamology.ott.generated.model.ClipMedia
import com.streamology.ott.generated.model.PlayerConfigDocument
import com.streamology.ott.generated.model.Stream
import com.streamology.ott.generated.model.StreamList
import com.streamology.ott.generated.model.StreamStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerialName
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Supplies the *viewer's* proxy credential (never the app token). Called per request. */
fun interface TokenProvider {
    fun token(): String?
}

data class ClientConfig(
    /** Proxy origin in production (Streamology API `/api/v2` root for development only). */
    val baseUrl: String,
    val tokenProvider: TokenProvider = TokenProvider { null },
    val timeoutSeconds: Long = 15,
    /** Extra attempts for network failures and 429/502/503/504. */
    val maxRetries: Int = 1,
    val retryDelayMillis: Long = 250,
)

@Serializable
data class LoginResponse(
    val token: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Long = 3600,
)

@Serializable
private data class LoginRequest(val username: String, val password: String)

/** Tag filters use the v2 `tag` / `tags[]` / `tag_match` parameters. */
data class ClipQuery(
    val page: Int? = null,
    val results: Int? = null,
    val stream: String? = null,
    val tag: String? = null,
    val tags: List<String>? = null,
    val matchAnyTag: Boolean = false,
    val search: String? = null,
    val sort: ClipsApi.SortListClips? = null,
    val from: String? = null,
    val to: String? = null,
    val status: ClipsApi.StatusListClips? = null,
    val includeDrafts: Boolean = false,
    val includeMedia: Boolean = false,
)

/** Optional `GET /streams` filters, passed through unchanged. */
data class StreamQuery(
    val page: Int? = null,
    val results: Int? = null,
    val tag: String? = null,
    val search: String? = null,
    val sort: StreamsApi.SortListStreams? = null,
    val enabled: Boolean? = null,
    val location: Int? = null,
    val region: String? = null,
    val bbox: String? = null,
)

/**
 * Thin hand-written layer over the generated client: base URL + token provider, timeouts, retry
 * for idempotent reads, the stable error model, and `POST /auth/login` (a proxy route that is not
 * part of the Streamology API contract).
 */
class StreamologyClient(private val config: ClientConfig, httpClient: OkHttpClient? = null) {
    private val baseUrl = config.baseUrl.trimEnd('/')
    private val json = Json { ignoreUnknownKeys = true }

    private val http: OkHttpClient = (httpClient ?: OkHttpClient()).newBuilder()
        .connectTimeout(config.timeoutSeconds, TimeUnit.SECONDS)
        .readTimeout(config.timeoutSeconds, TimeUnit.SECONDS)
        .callTimeout(config.timeoutSeconds * 2, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val req = chain.request()
            // Login is the one unauthenticated call; never send a stale token with it.
            val token = if (req.tag(NoAuth::class.java) != null) null else config.tokenProvider.token()
            chain.proceed(
                if (token != null && req.header("Authorization") == null)
                    req.newBuilder().header("Authorization", "Bearer $token").build()
                else req
            )
        }
        .build()

    private object NoAuth

    private val streams = StreamsApi(baseUrl, http)
    private val clips = ClipsApi(baseUrl, http)
    private val players = PlayersApi(baseUrl, http)

    suspend fun login(username: String, password: String): LoginResponse = withContext(Dispatchers.IO) {
        val body = json.encodeToString(LoginRequest.serializer(), LoginRequest(username, password))
            .toRequestBody("application/json".toMediaType())
        val request = Request.Builder().url("$baseUrl/auth/login").post(body)
            .header("Accept", "application/json")
            .tag(NoAuth::class.java, NoAuth)
            .build()
        // Not retried: credentials attempts are rate limited by the proxy.
        try {
            http.newCall(request).execute().use { response ->
                val text = response.body?.string().orEmpty()
                if (!response.isSuccessful) throw problemToApiError(response.code, text)
                try {
                    json.decodeFromString(LoginResponse.serializer(), text)
                } catch (e: SerializationException) {
                    throw ResponseValidationError(e, text.take(200))
                }
            }
        } catch (e: IOException) {
            throw NetworkError(e)
        }
    }

    suspend fun listStreams(
        page: Int? = null, results: Int? = null, tag: String? = null, search: String? = null,
    ): StreamList = call { streams.listStreams(page = page, results = results, tag = tag, tags = null, tagMatch = null, search = search) }

    suspend fun listStreams(query: StreamQuery): StreamList = call {
        streams.listStreams(
            page = query.page, results = query.results, tag = query.tag, tags = null, tagMatch = null,
            search = query.search, sort = query.sort, enabled = query.enabled, location = query.location,
            region = query.region, bbox = query.bbox,
        )
    }

    suspend fun getStream(name: String): Stream = call { streams.getStream(name).data }

    /** Live status of up to 100 distinct stream names; names that are not project streams are omitted. */
    suspend fun getStreamsStatus(names: Set<String>): List<StreamStatus> = call { streams.getStreamsStatus(names).data }

    suspend fun getStreamStatus(name: String): StreamStatus = call { streams.getStreamStatus(name).data }

    /** Remote configuration of the player the viewer's proxy app token is bound to. */
    suspend fun getPlayerConfig(): PlayerConfigDocument = call { players.getPlayerConfig().data }

    suspend fun listClips(query: ClipQuery = ClipQuery()): ClipList = call {
        clips.listClips(
            page = query.page, results = query.results, stream = query.stream, tag = query.tag,
            tags = query.tags,
            tagMatch = if (query.tags != null && query.matchAnyTag) ClipsApi.TagMatchListClips.ANY else null,
            search = query.search, sort = query.sort, from = query.from, to = query.to, status = query.status,
            include = listOfNotNull("drafts".takeIf { query.includeDrafts }, "media".takeIf { query.includeMedia })
                .takeIf { it.isNotEmpty() }?.joinToString(","),
        )
    }

    suspend fun getClip(id: Int): Clip = call { clips.getClip(id).data }

    /** Signed, expiring URLs: fetch again after `expiresAt`. */
    suspend fun getClipMedia(id: Int): ClipMedia = call { clips.getClipMedia(id).data }

    private suspend fun <T> call(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: SdkException) {
                throw e
            } catch (e: Exception) {
                val mapped = map(e) ?: throw e
                val retryable = mapped is NetworkError || (mapped is ApiError && mapped.isRetryable)
                if (!retryable || attempt >= config.maxRetries) throw mapped
                attempt++
                delay(config.retryDelayMillis * attempt)
            }
        }
    }

    // Returns null for exceptions that are not SDK failures (e.g. cancellation) so they propagate.
    private fun map(e: Exception): SdkException? = when (e) {
        is ClientException -> problemToApiError(e.statusCode, (e.response as? ClientError<*>)?.body as? String)
        is ServerException -> problemToApiError(e.statusCode, (e.response as? ServerError<*>)?.body as? String)
        is IOException -> NetworkError(e)
        is SerializationException, is ClassCastException, is NullPointerException -> ResponseValidationError(e)
        else -> null
    }

    private fun problemToApiError(status: Int, body: String?): ApiError {
        val problem = try {
            body?.takeIf { it.isNotBlank() }?.let { json.decodeFromString(ProblemDoc.serializer(), it) }
        } catch (_: SerializationException) {
            null
        }
        return ApiError(
            status = status,
            code = problem?.code ?: stableCodeForStatus(status),
            title = problem?.title ?: "HTTP $status",
            detail = problem?.detail,
            errors = problem?.errors ?: emptyMap(),
        )
    }

    // Parsed leniently (code kept as a string) so a code the contract later adds is still surfaced.
    @Serializable
    private data class ProblemDoc(
        val title: String? = null,
        val code: String? = null,
        val detail: String? = null,
        val errors: Map<String, List<String>>? = null,
    )
}
