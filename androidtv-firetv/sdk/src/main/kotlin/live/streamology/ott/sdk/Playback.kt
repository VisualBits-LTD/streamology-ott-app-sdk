package live.streamology.ott.sdk

import live.streamology.ott.generated.models.Clip
import live.streamology.ott.generated.models.ClipMedia
import live.streamology.ott.generated.models.Stream

/**
 * Playback URL of a live stream, or null when it cannot be played (disabled or no HLS URL).
 * API v2 has no live status; a playable stream whose manifest 404s is treated as offline by the player.
 */
fun Stream.playbackUrl(preferLowLatency: Boolean = false): String? {
    if (!enabled) return null
    val urls = urls ?: return null
    val url = if (preferLowLatency) urls.hlsLowLatency ?: urls.hls else urls.hls ?: urls.hlsLowLatency
    return url?.toString()
}

/** Clips become playable once processing completes; signed URLs come from `getClipMedia`. */
val Clip.isPlayable: Boolean get() = status == Clip.Status.COMPLETED && !draft

/** Imported clips (no source stream) are presented as the "media files" rail. */
val Clip.isMediaFile: Boolean get() = stream == null

fun ClipMedia.playbackUrl(): String? = video?.toString()
