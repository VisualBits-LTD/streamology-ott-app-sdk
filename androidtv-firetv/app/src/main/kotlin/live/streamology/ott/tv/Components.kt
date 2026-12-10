@file:OptIn(ExperimentalTvMaterial3Api::class)

package live.streamology.ott.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.Card
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import live.streamology.ott.sdk.ApiError
import live.streamology.ott.sdk.ErrorCodes
import live.streamology.ott.sdk.NetworkError
import live.streamology.ott.sdk.ResponseValidationError
import live.streamology.ott.sdk.StreamologyError

/** A load with a manual reload. Changing [keys] restarts the load. */
class Loader<T>(val state: State<Load<T>>, val reload: () -> Unit)

@Composable
fun <T> rememberLoader(vararg keys: Any?, fetch: suspend () -> Load<T>): Loader<T> {
    var nonce by remember { mutableIntStateOf(0) }
    val state = produceState<Load<T>>(Load.Loading, *keys, nonce) {
        value = Load.Loading
        value = fetch()
    }
    return Loader(state) { nonce++ }
}

@Composable
fun LoadingPanel() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text("Loading…", style = MaterialTheme.typography.titleMedium)
    }
}

/** Title and hint for each stable error code. An expired session routes back to login. */
fun StreamologyError.userMessage(): Pair<String, String> = when (this) {
    is NetworkError -> "You appear to be offline" to "Check your network connection and try again."
    is ApiError -> when (code) {
        ErrorCodes.UNAUTHENTICATED -> "Please sign in again" to "Your session has expired."
        ErrorCodes.FORBIDDEN -> "Not available" to "Your account cannot view this."
        ErrorCodes.NOT_FOUND -> "Not found" to "This item is no longer available."
        ErrorCodes.RATE_LIMITED -> "Too many requests" to
            if (retryAfter > 0) "Try again in $retryAfter seconds." else "Please wait a moment and retry."
        ErrorCodes.SERVICE_UNAVAILABLE -> "Service unavailable" to "The service is temporarily unavailable. Try again shortly."
        else -> "Something went wrong" to "Please try again."
    }
    is ResponseValidationError -> "Unexpected response" to "The service returned data this app cannot read."
}

@Composable
fun ErrorPanel(error: StreamologyError, diagnostics: Boolean, onRetry: () -> Unit, onSignedOut: () -> Unit) {
    val unauthenticated = error is ApiError && error.code == ErrorCodes.UNAUTHENTICATED
    if (unauthenticated) LaunchedEffect(error) { onSignedOut() }
    val (title, hint) = error.userMessage()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(hint, style = MaterialTheme.typography.bodyLarge)
        if (diagnostics) {
            Spacer(Modifier.height(8.dp))
            val status = (error as? ApiError)?.let { " status=${it.status}" }.orEmpty()
            Text("code=${error.code}$status", style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onRetry, modifier = Modifier.focusRequester(focus)) { Text("Retry") }
    }
}

@Composable
fun TileCard(tile: Tile, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(onClick = onClick, modifier = modifier.width(240.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            if (tile.imageUrl != null) {
                AsyncImage(
                    model = tile.imageUrl, contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text(tile.subtitle.uppercase(), style = MaterialTheme.typography.titleMedium)
            }
        }
        Column(Modifier.padding(12.dp)) {
            Text(tile.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
            Text(tile.subtitle, maxLines = 1, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
fun ScreenColumn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 24.dp)) { content() }
}

@Composable
fun ButtonRow(content: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

