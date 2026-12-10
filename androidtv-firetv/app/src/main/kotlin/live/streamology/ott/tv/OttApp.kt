package live.streamology.ott.tv

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Destinations. The stack is a plain list so Back always pops one level and D-pad focus restarts per screen. */
sealed interface Screen {
    data object Login : Screen
    data object Home : Screen
    data object Search : Screen
    data object Settings : Screen
    data class StreamDetail(val name: String) : Screen
    data class ClipDetail(val id: Int) : Screen
    data class Player(val request: PlayRequest) : Screen
}

/** What to play. `live` selects the offline-stream wording on playback failure. */
data class PlayRequest(val title: String, val url: String, val live: Boolean)

@Composable
fun OttApp(app: OttApplication) {
    val stack = remember {
        mutableStateListOf<Screen>(if (app.session.token() != null) Screen.Home else Screen.Login)
    }
    var diagnostics by remember { mutableStateOf(app.session.diagnostics) }

    fun push(screen: Screen) { stack.add(screen) }
    fun signOut() {
        app.session.clear()
        stack.clear()
        stack.add(Screen.Login)
    }

    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }

    when (val screen = stack.last()) {
        Screen.Login -> LoginScreen(app) {
            stack.clear()
            stack.add(Screen.Home)
        }
        Screen.Home -> HomeScreen(app, onOpen = { push(it.destination()) }, onSearch = { push(Screen.Search) },
            onSettings = { push(Screen.Settings) }, onSignedOut = ::signOut)
        Screen.Search -> SearchScreen(app, onOpen = { push(it.destination()) }, onSignedOut = ::signOut)
        Screen.Settings -> SettingsScreen(app, diagnostics, onDiagnostics = {
            diagnostics = it
            app.session.diagnostics = it
        }, onSignOut = ::signOut)
        is Screen.StreamDetail -> StreamDetailScreen(app, screen.name, onPlay = { push(Screen.Player(it)) }, onSignedOut = ::signOut)
        is Screen.ClipDetail -> ClipDetailScreen(app, screen.id, onPlay = { push(Screen.Player(it)) }, onSignedOut = ::signOut)
        is Screen.Player -> PlayerScreen(screen.request, diagnostics, onBack = { stack.removeAt(stack.lastIndex) })
    }
}

fun Tile.destination(): Screen = when (this) {
    is Tile.LiveStream -> Screen.StreamDetail(stream.name)
    is Tile.ClipCard -> Screen.ClipDetail(clip.id)
}
