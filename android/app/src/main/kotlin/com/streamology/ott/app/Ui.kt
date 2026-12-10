package com.streamology.ott.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.streamology.ott.client.ApiError
import com.streamology.ott.client.NetworkError
import com.streamology.ott.client.ResponseValidationError
import com.streamology.ott.client.SdkException
import kotlinx.coroutines.CancellationException

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val error: SdkException) : Load<Nothing>
}

/** Runs [loader] when [key] changes or retry is invoked; a 401 signs the viewer out. */
@Composable
fun <T> rememberLoad(key: Any?, loader: suspend () -> T): Pair<Load<T>, () -> Unit> {
    val session = LocalContext.current.ott.session
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember(key) { mutableStateOf<Load<T>>(Load.Loading) }
    LaunchedEffect(key, attempt) {
        state = Load.Loading
        state = try {
            Load.Ready(loader())
        } catch (e: CancellationException) {
            throw e
        } catch (e: SdkException) {
            if (e is ApiError && e.isUnauthenticated) session.clear()
            Load.Failed(e)
        }
    }
    return state to { attempt++ }
}

/** Shared loading / error / offline handling for every data screen. */
@Composable
fun <T> LoadContent(state: Load<T>, onRetry: () -> Unit, content: @Composable (T) -> Unit) {
    when (state) {
        Load.Loading -> CenterBox { CircularProgressIndicator() }
        is Load.Failed -> ErrorState(state.error, onRetry)
        is Load.Ready -> content(state.value)
    }
}

@Composable
fun CenterBox(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

/** Maps the stable SDK error types to user-facing states, each with retry. */
@Composable
fun ErrorState(error: SdkException, onRetry: () -> Unit) {
    val (offline, message) = when (error) {
        is NetworkError -> true to "You appear to be offline, or the server can't be reached."
        is ApiError -> false to when (error.code) {
            "unauthenticated" -> "Your session has expired. Please sign in again."
            "not_found" -> "We couldn't find that."
            "rate_limited" -> "Too many requests. Please wait a moment."
            "service_unavailable" -> "The service is temporarily unavailable."
            else -> error.detail ?: error.title
        }
        is ResponseValidationError -> false to "The server sent an unexpected response."
    }
    CenterBox {
        Icon(if (offline) Icons.Filled.CloudOff else Icons.Filled.ErrorOutline, null, Modifier.padding(bottom = 12.dp))
        Text(message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
        Text(error.code, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
        Button(onClick = onRetry, modifier = Modifier.padding(top = 16.dp)) { Text("Retry") }
    }
}
