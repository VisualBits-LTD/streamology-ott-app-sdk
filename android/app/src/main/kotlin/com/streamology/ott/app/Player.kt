package com.streamology.ott.app

import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.streamology.ott.client.ApiError
import com.streamology.ott.client.NetworkError
import com.streamology.ott.client.SdkException
import com.streamology.ott.client.StreamPlayback
import com.streamology.ott.client.playback
import com.streamology.ott.client.playbackUrl

sealed interface PlayTarget {
    data class Clip(val id: Int) : PlayTarget
    data class Stream(val name: String) : PlayTarget
}

/**
 * HLS playback with Media3/ExoPlayer. The URL is resolved on entry (clip media URLs are signed and
 * expire, so retry resolves a fresh one) and the player is released with the screen.
 */
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(target: PlayTarget, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val client = ctx.ott.client
    val (state, retry) = rememberLoad(target) {
        when (target) {
            is PlayTarget.Clip -> client.getClipMedia(target.id).playbackUrl()
                ?: throw ApiError(404, "not_found", "No playable video for this clip")
            is PlayTarget.Stream -> when (val p = client.getStream(target.name).playback()) {
                is StreamPlayback.Playable -> p.hlsUrl
                StreamPlayback.Offline -> throw ApiError(404, "not_found", "This stream is offline")
            }
        }
    }

    DisposableEffect(Unit) {
        PlayerState.active = true
        onDispose { PlayerState.active = false }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        LoadContent(state, retry) { url ->
            var playbackError by remember(url) { mutableStateOf<SdkException?>(null) }
            var attempt by remember(url) { mutableIntStateOf(0) }
            val player = remember(url, attempt) {
                ExoPlayer.Builder(ctx).build().apply {
                    setMediaItem(MediaItem.fromUri(url))
                    addListener(object : Player.Listener {
                        override fun onPlayerError(error: PlaybackException) {
                            playbackError = when (error.errorCode) {
                                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> NetworkError(error)
                                else -> ApiError(0, "playback_error", "Playback failed (${error.errorCodeName}).")
                            }
                        }
                    })
                    playWhenReady = true
                    prepare()
                }
            }
            DisposableEffect(player) { onDispose { player.release() } }

            val err = playbackError
            if (err == null) {
                AndroidView(
                    factory = { PlayerView(it).apply { this.player = player; layoutParams = ViewGroup.LayoutParams(-1, -1) } },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                ErrorState(err) {
                    playbackError = null; attempt++; retry()
                }
            }
        }
    }
}
