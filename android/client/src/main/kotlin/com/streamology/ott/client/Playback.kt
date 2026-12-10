package com.streamology.ott.client

import com.streamology.ott.generated.model.ClipMedia
import com.streamology.ott.generated.model.Stream

/** What the player screen can do with a stream; "offline" is a content state, not a failure. */
sealed interface StreamPlayback {
    data class Playable(val hlsUrl: String, val lowLatencyUrl: String?) : StreamPlayback
    data object Offline : StreamPlayback
}

/** Streams carry live status only indirectly: disabled or without a public HLS URL means offline. */
fun Stream.playback(): StreamPlayback {
    val hls = urls?.hls
    return if (enabled && hls != null) StreamPlayback.Playable(hls.toString(), urls?.hlsLowLatency?.toString())
    else StreamPlayback.Offline
}

/** HLS clip URL, or null if the clip has no playable rendition yet. */
fun ClipMedia.playbackUrl(): String? = video?.toString()
