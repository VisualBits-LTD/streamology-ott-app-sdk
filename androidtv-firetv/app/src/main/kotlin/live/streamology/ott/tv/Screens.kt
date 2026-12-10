@file:OptIn(ExperimentalTvMaterial3Api::class)

package live.streamology.ott.tv

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import live.streamology.ott.generated.models.Clip
import live.streamology.ott.sdk.ApiError
import live.streamology.ott.sdk.StreamologyError
import live.streamology.ott.sdk.isPlayable
import live.streamology.ott.sdk.playbackUrl

@Composable
fun LoginScreen(app: OttApplication, onSignedIn: () -> Unit) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<StreamologyError?>(null) }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    fun submit() {
        if (busy || username.isBlank() || password.isEmpty()) return
        busy = true
        error = null
        scope.launch {
            when (val result = app.client.load { login(username.trim(), password) }) {
                is Load.Ok -> {
                    app.session.save(result.value.token, result.value.expiresInSeconds)
                    onSignedIn()
                }
                is Load.Failed -> error = result.error
                Load.Loading -> Unit
            }
            busy = false
        }
    }

    ScreenColumn {
        Column(Modifier.width(520.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Image(painterResource(R.drawable.brand_logo), contentDescription = null, modifier = Modifier.size(72.dp))
            Text(BrandConfig.APP_NAME, style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(
                value = username, onValueChange = { username = it }, label = { Text("Username") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth().focusRequester(first),
            )
            OutlinedTextField(
                value = password, onValueChange = { password = it }, label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            error?.let { e ->
                val (title, hint) = if (e is ApiError && e.code == "unauthenticated") "Sign-in failed" to "Check your username and password."
                else e.userMessage()
                Text("$title. $hint", style = MaterialTheme.typography.bodyMedium)
            }
            Button(onClick = { submit() }) { Text(if (busy) "Signing in…" else "Sign in") }
        }
    }
}

@Composable
fun HomeScreen(
    app: OttApplication,
    onOpen: (Tile) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val loader = rememberLoader<List<Rail>>(Unit) { app.client.load { homeRails() } }
    ScreenColumn {
        ButtonRow {
            Image(painterResource(R.drawable.brand_logo), contentDescription = null, modifier = Modifier.size(40.dp))
            Text(BrandConfig.APP_NAME, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(32.dp))
            if (BrandConfig.FEATURE_SEARCH) Button(onClick = onSearch) { Text("Search") }
            Button(onClick = onSettings) { Text("Settings") }
        }
        Spacer(Modifier.height(16.dp))
        when (val state = loader.state.value) {
            Load.Loading -> LoadingPanel()
            is Load.Failed -> ErrorPanel(state.error, app.session.diagnostics, loader.reload, onSignedOut)
            is Load.Ok -> if (state.value.isEmpty()) {
                Text("Nothing to watch yet.", style = MaterialTheme.typography.titleMedium)
            } else {
                RailList(state.value, onOpen)
            }
        }
    }
}

@Composable
private fun RailList(rails: List<Rail>, onOpen: (Tile) -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(rails) { runCatching { first.requestFocus() } }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(24.dp)) {
        items(rails, key = { it.id }) { rail ->
            Column {
                Text(rail.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(rail.items) { tile ->
                        // Only the very first tile takes initial focus; D-pad traversal handles the rest.
                        val isFirst = rail === rails.first() && tile === rail.items.first()
                        TileCard(tile, onClick = { onOpen(tile) }, modifier = if (isFirst) Modifier.focusRequester(first) else Modifier)
                    }
                }
            }
        }
    }
}

@Composable
fun SearchScreen(app: OttApplication, onOpen: (Tile) -> Unit, onSignedOut: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf<String?>(null) }
    val loader = rememberLoader<List<Tile>>(submitted) {
        val q = submitted
        if (q == null) Load.Ok(emptyList()) else app.client.load { search(q) }
    }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { field.requestFocus() } }

    ScreenColumn {
        ButtonRow {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, label = { Text("Search titles and tags") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitted = query.trim().ifEmpty { null } }),
                modifier = Modifier.width(520.dp).focusRequester(field),
            )
            Button(onClick = { submitted = query.trim().ifEmpty { null } }) { Text("Search") }
        }
        Spacer(Modifier.height(16.dp))
        when (val state = loader.state.value) {
            Load.Loading -> if (submitted != null) LoadingPanel()
            is Load.Failed -> ErrorPanel(state.error, app.session.diagnostics, loader.reload, onSignedOut)
            is Load.Ok -> when {
                submitted == null -> Text("Type a title or tag, then press Search.", style = MaterialTheme.typography.bodyLarge)
                state.value.isEmpty() -> Text("No results.", style = MaterialTheme.typography.titleMedium)
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(240.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) { items(state.value) { tile -> TileCard(tile, onClick = { onOpen(tile) }) } }
            }
        }
    }
}

@Composable
fun StreamDetailScreen(app: OttApplication, name: String, onPlay: (PlayRequest) -> Unit, onSignedOut: () -> Unit) {
    val loader = rememberLoader<live.streamology.ott.generated.models.Stream>(name) { app.client.load { getStream(name) } }
    ScreenColumn {
        when (val state = loader.state.value) {
            Load.Loading -> LoadingPanel()
            is Load.Failed -> ErrorPanel(state.error, app.session.diagnostics, loader.reload, onSignedOut)
            is Load.Ok -> {
                val stream = state.value
                val url = stream.playbackUrl()
                val play = remember { FocusRequester() }
                LaunchedEffect(url) { runCatching { play.requestFocus() } }
                Text(stream.title, style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(8.dp))
                Text(if (url != null) "Live stream" else "This stream is not available right now.", style = MaterialTheme.typography.titleMedium)
                if (stream.tags.isNotEmpty()) Text("Tags: ${stream.tags.joinToString()}", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(24.dp))
                if (url != null) {
                    Button(onClick = { onPlay(PlayRequest(stream.title, url, live = true)) }, modifier = Modifier.focusRequester(play)) {
                        Text("Watch live")
                    }
                }
            }
        }
    }
}

@Composable
fun ClipDetailScreen(app: OttApplication, id: Int, onPlay: (PlayRequest) -> Unit, onSignedOut: () -> Unit) {
    val loader = rememberLoader<Clip>(id) { app.client.load { getClip(id) } }
    var opening by remember { mutableStateOf(false) }
    var playError by remember { mutableStateOf<StreamologyError?>(null) }
    val scope = rememberCoroutineScope()

    ScreenColumn {
        when (val state = loader.state.value) {
            Load.Loading -> LoadingPanel()
            is Load.Failed -> ErrorPanel(state.error, app.session.diagnostics, loader.reload, onSignedOut)
            is Load.Ok -> {
                val clip = state.value
                val play = remember { FocusRequester() }
                LaunchedEffect(clip.id) { runCatching { play.requestFocus() } }
                Text(clip.name, style = MaterialTheme.typography.headlineLarge)
                Spacer(Modifier.height(8.dp))
                Text("${clipSubtitle(clip)} · ${clip.status.value}", style = MaterialTheme.typography.titleMedium)
                clip.description?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp).fillMaxWidth(0.7f))
                }
                if (clip.tags.isNotEmpty()) Text("Tags: ${clip.tags.joinToString()}", style = MaterialTheme.typography.bodyMedium)
                playError?.let {
                    val (title, hint) = it.userMessage()
                    Text("$title. $hint", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(24.dp))
                if (clip.isPlayable) {
                    Button(
                        onClick = {
                            if (opening) return@Button
                            opening = true
                            playError = null
                            scope.launch {
                                // Signed media URLs expire, so they are requested at play time.
                                when (val media = app.client.load { getClipMedia(clip.id) }) {
                                    is Load.Ok -> {
                                        val url = media.value.playbackUrl()
                                        if (url != null) onPlay(PlayRequest(clip.name, url, live = false))
                                        else playError = live.streamology.ott.sdk.ResponseValidationError("media url is missing")
                                    }
                                    is Load.Failed -> {
                                        playError = media.error
                                        if (media.error is ApiError && media.error.code == "unauthenticated") onSignedOut()
                                    }
                                    Load.Loading -> Unit
                                }
                                opening = false
                            }
                        },
                        modifier = Modifier.focusRequester(play),
                    ) { Text(if (opening) "Opening…" else "Play") }
                } else {
                    Text("This clip is not ready to play yet.", style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(app: OttApplication, diagnostics: Boolean, onDiagnostics: (Boolean) -> Unit, onSignOut: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    ScreenColumn {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("App version: ${BrandConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
            Text("Contract version: ${BrandConfig.CONTRACT_VERSION}", style = MaterialTheme.typography.bodyLarge)
            if (BrandConfig.SUPPORT_URL.isNotEmpty()) Text("Support: ${BrandConfig.SUPPORT_URL}", style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(24.dp))
        ButtonRow {
            Button(onClick = { onDiagnostics(!diagnostics) }, modifier = Modifier.focusRequester(first)) {
                Text("Diagnostics: ${if (diagnostics) "On" else "Off"}")
            }
            Button(onClick = onSignOut) { Text("Sign out") }
        }
    }
}
