package com.streamology.ott.client

import com.streamology.ott.generated.model.Clip
import com.streamology.ott.generated.model.Stream

data class Features(
    val liveStreams: Boolean = true,
    val clips: Boolean = true,
    val mediaFiles: Boolean = true,
    val tagRails: Boolean = true,
)

sealed interface Rail {
    val id: String
    val title: String

    data class Live(val streams: List<Stream>) : Rail {
        override val id = "live"
        override val title = "Live now"
    }

    /** Clips sharing one tag; [tagId] drives the server-side `tags[]` filter for "see all". */
    data class Tag(val tagId: Int, val clips: List<Clip>) : Rail {
        override val id = "tag-$tagId"
        override val title = "Tag $tagId"
    }

    data class Latest(val clips: List<Clip>) : Rail {
        override val id = "latest"
        override val title = "Latest clips"
    }

    /** Imported media files (clips without a source stream). */
    data class Media(val clips: List<Clip>) : Rail {
        override val id = "media"
        override val title = "Media files"
    }
}

/**
 * Builds the home screen. The v2 contract exposes tag ids on clips but no tag lookup, so rails are
 * grouped client-side from one page of recent clips; titles are the tag id until Streamology publishes
 * tag names.
 */
class HomeRepository(private val client: StreamologyClient, private val features: Features = Features()) {
    suspend fun loadRails(pageSize: Int = 50): List<Rail> {
        val rails = mutableListOf<Rail>()
        if (features.liveStreams) {
            val live = client.listStreams(results = pageSize).data.filter { it.enabled }
            if (live.isNotEmpty()) rails += Rail.Live(live)
        }
        if (features.clips || features.mediaFiles || features.tagRails) {
            // include=media embeds thumbnails; the proxy never caches it.
            val clips = client.listClips(ClipQuery(results = pageSize, includeMedia = true)).data
                .filter { !it.draft }
            if (features.clips && clips.isNotEmpty()) rails += Rail.Latest(clips.take(20))
            if (features.tagRails) {
                clips.flatMap { clip -> clip.tags.map { it to clip } }
                    .groupBy({ it.first }, { it.second })
                    .toSortedMap()
                    .forEach { (tag, items) -> rails += Rail.Tag(tag, items) }
            }
            if (features.mediaFiles) {
                val media = clips.filter { it.stream == null }
                if (media.isNotEmpty()) rails += Rail.Media(media)
            }
        }
        return rails
    }

    suspend fun clipsForTag(tagId: Int, page: Int = 1): List<Clip> =
        client.listClips(ClipQuery(page = page, tags = listOf(tagId.toString()), includeMedia = true)).data

    suspend fun search(text: String): List<Clip> =
        client.listClips(ClipQuery(search = text, includeMedia = true)).data
}
