package live.streamology.ott.tv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import live.streamology.ott.generated.models.Clip
import live.streamology.ott.generated.models.Stream
import live.streamology.ott.sdk.NetworkError
import live.streamology.ott.sdk.StreamologyClient
import live.streamology.ott.sdk.StreamologyError
import live.streamology.ott.sdk.isMediaFile

/** A horizontal row on the home screen. */
data class Rail(val id: String, val title: String, val items: List<Tile>)

/** One tile: either a live stream or a clip. */
sealed class Tile(val key: String, val title: String, val subtitle: String, val imageUrl: String?) {
    class LiveStream(val stream: Stream) : Tile("s:${stream.name}", stream.title, "Live", null)
    class ClipCard(val clip: Clip, subtitle: String, imageUrl: String?) : Tile("c:${clip.id}", clip.name, subtitle, imageUrl)
}

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ok<T>(val value: T) : Load<T>
    data class Failed(val error: StreamologyError) : Load<Nothing>
}

/** Runs a blocking SDK call off the main thread and folds every failure into a [Load]. */
suspend fun <T> StreamologyClient.load(block: StreamologyClient.() -> T): Load<T> = withContext(Dispatchers.IO) {
    try {
        Load.Ok(block())
    } catch (e: StreamologyError) {
        Load.Failed(e)
    } catch (e: java.io.IOException) {
        Load.Failed(NetworkError(e))
    }
}

fun clipSubtitle(clip: Clip): String {
    val minutes = clip.duration / 60
    val seconds = clip.duration % 60
    return "%d:%02d".format(minutes, seconds)
}

fun clipCard(clip: Clip) = Tile.ClipCard(clip, clipSubtitle(clip), clip.media?.thumbnail?.toString())

/**
 * Builds the home rails: live streams, latest clips, imported media files, then one rail per clip tag.
 * The v2 contract exposes tag ids but no tag-name endpoint, so tag rails are titled by id until
 * Streamology publishes one; rails filter server-side via `tag=<id>` when opened.
 */
fun StreamologyClient.homeRails(): List<Rail> {
    val rails = mutableListOf<Rail>()
    if (BrandConfig.FEATURE_LIVE_STREAMS) {
        val streams = listStreams(results = 50).data.filter { it.enabled }
        if (streams.isNotEmpty()) rails += Rail("live", "Live now", streams.map { Tile.LiveStream(it) })
    }
    if (BrandConfig.FEATURE_CLIPS || BrandConfig.FEATURE_MEDIA_FILES) {
        val clips = listClips(results = 100, includeMedia = true).data.filter { !it.draft }
        if (BrandConfig.FEATURE_CLIPS && clips.isNotEmpty()) {
            rails += Rail("latest", "Latest clips", clips.filter { !it.isMediaFile }.map(::clipCard))
        }
        if (BrandConfig.FEATURE_MEDIA_FILES) {
            val files = clips.filter { it.isMediaFile }
            if (files.isNotEmpty()) rails += Rail("media", "Media files", files.map(::clipCard))
        }
        if (BrandConfig.FEATURE_TAG_RAILS) {
            clips.flatMap { clip -> clip.tags.map { it to clip } }
                .groupBy({ it.first }, { it.second })
                .entries.sortedByDescending { it.value.size }
                .forEach { (tagId, tagged) -> rails += Rail("tag:$tagId", "Tag $tagId", tagged.map(::clipCard)) }
        }
    }
    return rails.filter { it.items.isNotEmpty() }
}

/** Search across stream titles, clip names/descriptions and clip tags (a typed tag name or slug). */
fun StreamologyClient.search(query: String): List<Tile> {
    val cards = linkedMapOf<String, Tile>()
    if (BrandConfig.FEATURE_LIVE_STREAMS) {
        listStreams(search = query, results = 25).data.forEach { cards.putIfAbsent("s:${it.name}", Tile.LiveStream(it)) }
    }
    if (BrandConfig.FEATURE_CLIPS || BrandConfig.FEATURE_MEDIA_FILES) {
        listClips(search = query, results = 50, includeMedia = true).data.forEach { cards.putIfAbsent("c:${it.id}", clipCard(it)) }
        if (BrandConfig.FEATURE_TAG_RAILS) {
            listClips(tag = query, results = 50, includeMedia = true).data.forEach { cards.putIfAbsent("c:${it.id}", clipCard(it)) }
        }
    }
    return cards.values.toList()
}
