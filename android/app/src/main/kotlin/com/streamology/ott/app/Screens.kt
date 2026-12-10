package com.streamology.ott.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import coil.compose.AsyncImage
import com.streamology.ott.client.ApiError
import com.streamology.ott.client.Rail
import com.streamology.ott.client.SdkException
import com.streamology.ott.client.StreamPlayback
import com.streamology.ott.client.playback
import com.streamology.ott.config.BrandConfig
import com.streamology.ott.generated.model.Clip
import com.streamology.ott.generated.model.Stream
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Screen(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}, content: @Composable () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { actions() },
            )
        },
    ) { pad -> Box(Modifier.padding(pad).fillMaxSize()) { content() } }
}

@Composable
fun LoginScreen() {
    val app = LocalContext.current.ott
    val scope = rememberCoroutineScope()
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    CenterBox {
        Text(BrandConfig.APP_NAME, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        OutlinedTextField(user, { user = it }, label = { Text("Username") }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 24.dp))
        OutlinedTextField(
            pass, { pass = it }, label = { Text("Password") }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp)) }
        Button(
            enabled = !busy && user.isNotBlank() && pass.isNotEmpty(),
            onClick = {
                busy = true; error = null
                scope.launch {
                    try {
                        val r = app.client.login(user.trim(), pass)
                        app.session.save(r.token, r.expiresIn)
                    } catch (e: SdkException) {
                        error = if (e is ApiError && e.isUnauthenticated) "Wrong username or password." else describe(e)
                    }
                    busy = false
                }
            },
            modifier = Modifier.padding(top = 16.dp),
        ) { if (busy) CircularProgressIndicator(Modifier.height(20.dp)) else Text("Sign in") }
    }
}

private fun describe(e: SdkException) = when (e) {
    is com.streamology.ott.client.NetworkError -> "Can't reach the server. Check your connection."
    is ApiError -> if (e.code == "rate_limited") "Too many attempts. Try again shortly." else e.detail ?: e.title
    else -> "Unexpected response from the server."
}

@Composable
fun HomeScreen(onClip: (Int) -> Unit, onStream: (String) -> Unit, onTag: (Int) -> Unit, onSearch: () -> Unit, onSettings: () -> Unit) {
    val home = LocalContext.current.ott.home
    val (state, retry) = rememberLoad("home") { home.loadRails() }
    Screen(
        BrandConfig.APP_NAME,
        actions = {
            if (BrandConfig.SEARCH) IconButton(onSearch) { Icon(Icons.Filled.Search, "Search") }
            IconButton(onSettings) { Icon(Icons.Filled.Settings, "Settings") }
        },
    ) {
        LoadContent(state, retry) { rails ->
            if (rails.isEmpty()) CenterBox { Text("Nothing to watch yet.") }
            else LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(rails, key = { it.id }) { rail ->
                    Column {
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(rail.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (rail is Rail.Tag) TextButton({ onTag(rail.tagId) }) { Text("See all") }
                        }
                        LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            when (rail) {
                                is Rail.Live -> items(rail.streams, key = { it.id }) { s -> StreamCard(s) { onStream(s.name) } }
                                is Rail.Tag -> items(rail.clips, key = { it.id }) { c -> ClipCard(c) { onClip(c.id) } }
                                is Rail.Latest -> items(rail.clips, key = { it.id }) { c -> ClipCard(c) { onClip(c.id) } }
                                is Rail.Media -> items(rail.clips, key = { it.id }) { c -> ClipCard(c) { onClip(c.id) } }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClipCard(clip: Clip, onClick: () -> Unit) {
    Card(Modifier.width(200.dp).clickable(onClick = onClick)) {
        Box(Modifier.fillMaxWidth().height(112.dp)) {
            AsyncImage(clip.media?.thumbnail?.toString(), clip.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Column(Modifier.padding(8.dp)) {
            Text(clip.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
            Text(formatDuration(clip.duration), style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
fun StreamCard(stream: Stream, onClick: () -> Unit) {
    Card(Modifier.width(200.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text("LIVE", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelSmall)
            Text(stream.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

fun formatDuration(seconds: Int): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(seconds / 3600, seconds % 3600 / 60, seconds % 60)
    else "%d:%02d".format(seconds / 60, seconds % 60)

@Composable
fun ClipListScreen(title: String, key: Any, onBack: () -> Unit, onClip: (Int) -> Unit, loader: suspend () -> List<Clip>) {
    val (state, retry) = rememberLoad(key, loader)
    Screen(title, onBack) {
        LoadContent(state, retry) { clips ->
            if (clips.isEmpty()) CenterBox { Text("No clips.") }
            else LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(clips, key = { it.id }) { c -> ClipCard(c) { onClip(c.id) } }
            }
        }
    }
}

@Composable
fun SearchScreen(onBack: () -> Unit, onClip: (Int) -> Unit) {
    val home = LocalContext.current.ott.home
    var text by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    Screen("Search", onBack) {
        Column {
            OutlinedTextField(
                text, { text = it }, label = { Text("Search clips") }, singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { submitted = text.trim() }),
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            if (submitted.isNotEmpty()) {
                val (state, retry) = rememberLoad(submitted) { home.search(submitted) }
                LoadContent(state, retry) { clips ->
                    if (clips.isEmpty()) CenterBox { Text("No results for \"$submitted\".") }
                    else LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(clips, key = { it.id }) { c -> ClipCard(c) { onClip(c.id) } }
                    }
                }
            }
        }
    }
}

@Composable
fun ClipDetailScreen(id: Int, onBack: () -> Unit, onPlay: (Int) -> Unit) {
    val client = LocalContext.current.ott.client
    val (state, retry) = rememberLoad(id) { client.getClip(id) }
    Screen("Clip", onBack) {
        LoadContent(state, retry) { clip ->
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text(clip.name, style = MaterialTheme.typography.headlineSmall)
                clip.stream?.let { Text(it.title, style = MaterialTheme.typography.labelMedium) }
                Text(formatDuration(clip.duration), style = MaterialTheme.typography.labelMedium)
                clip.description?.let { Text(it, modifier = Modifier.padding(top = 12.dp)) }
                if (clip.tags.isNotEmpty()) Text("Tags: " + clip.tags.joinToString { "#$it" }, modifier = Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelMedium)
                if (clip.status == Clip.Status.COMPLETED) {
                    Button({ onPlay(clip.id) }, Modifier.padding(top = 16.dp)) { Icon(Icons.Filled.PlayArrow, null); Text("Play") }
                } else Text("Not ready to play yet (${clip.status.value}).", modifier = Modifier.padding(top = 16.dp))
            }
        }
    }
}

@Composable
fun StreamDetailScreen(name: String, onBack: () -> Unit, onPlay: (String) -> Unit) {
    val client = LocalContext.current.ott.client
    val (state, retry) = rememberLoad(name) { client.getStream(name) }
    Screen("Live", onBack) {
        LoadContent(state, retry) { stream ->
            Column(Modifier.padding(16.dp)) {
                Text(stream.title, style = MaterialTheme.typography.headlineSmall)
                stream.region?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                when (stream.playback()) {
                    is StreamPlayback.Playable -> Button({ onPlay(stream.name) }, Modifier.padding(top = 16.dp)) { Icon(Icons.Filled.PlayArrow, null); Text("Watch live") }
                    // Offline is a normal content state, distinct from a network failure.
                    StreamPlayback.Offline -> {
                        Text("This stream is offline right now.", modifier = Modifier.padding(top = 16.dp))
                        TextButton(retry) { Text("Check again") }
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val session = ctx.ott.session
    var diagnostics by remember { mutableStateOf(BrandConfig.DIAGNOSTICS) }
    Screen("Settings", onBack) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("App version: ${BrandConfig.VERSION}")
            Text("API contract version: ${BrandConfig.CONTRACT_VERSION}")
            BrandConfig.SUPPORT_URL?.let { url ->
                TextButton({ ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) { Text("Support") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Diagnostics", Modifier.weight(1f))
                Switch(diagnostics, { diagnostics = it })
            }
            if (diagnostics) Text("Server: ${BrandConfig.BASE_URL}\nSigned in: ${session.signedIn}", style = MaterialTheme.typography.labelSmall)
            Button({ session.clear() }) { Text("Sign out") }
        }
    }
}
