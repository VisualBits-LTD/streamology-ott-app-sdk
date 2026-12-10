package live.streamology.ott.tv

import android.view.ViewGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text

private enum class PlayFailure { Offline, Network, Other }

/**
 * Native HLS playback through Media3. PlayerView's transport controls respond to the D-pad
 * (centre toggles, left/right seek, up/down show the controls). A live manifest that returns an
 * HTTP error is reported as "offline", distinct from a connectivity failure.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerScreen(request: PlayRequest, diagnostics: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    var attempt by remember { mutableStateOf(0) }
    var failure by remember { mutableStateOf<PlayFailure?>(null) }
    var detail by remember { mutableStateOf("") }
    val player = remember(request, attempt) { ExoPlayer.Builder(context).build() }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                detail = "playback_error=${error.errorCodeName}"
                failure = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> PlayFailure.Network
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                        if (request.live) PlayFailure.Offline else PlayFailure.Other
                    else -> PlayFailure.Other
                }
            }
        }
        failure = null
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(request.url))
        player.playWhenReady = true
        player.prepare()
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    useController = true
                    isFocusable = true
                    isFocusableInTouchMode = true
                    requestFocus()
                }
            },
            update = { it.player = player },
        )
        if (failure != null) {
            val retry = remember { FocusRequester() }
            LaunchedEffect(failure) { runCatching { retry.requestFocus() } }
            val (title, hint) = when (failure) {
                PlayFailure.Offline -> "This stream is offline" to "It is not broadcasting right now. Try again later."
                PlayFailure.Network -> "You appear to be offline" to "Check your network connection and try again."
                else -> "Playback failed" to "This video could not be played."
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(title, style = androidx.tv.material3.MaterialTheme.typography.headlineMedium)
                    Text(hint, style = androidx.tv.material3.MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
                    if (diagnostics) Text(detail, style = androidx.tv.material3.MaterialTheme.typography.bodySmall)
                    Button(onClick = { attempt++ }, modifier = Modifier.padding(top = 24.dp).focusRequester(retry)) { Text("Retry") }
                    Button(onClick = onBack, modifier = Modifier.padding(top = 8.dp)) { Text("Back") }
                }
            }
        }
    }
}
